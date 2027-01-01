package io.github.kosa12.callguard.core.report;

import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * The report for people: plain tables in the manner of Surefire and SpotBugs, without scripts. Identical findings (same
 * rule, endpoint and request) are shown once, however many tests hit them, with every distinct set of call paths. Paths, queries and test names come from
 * requests, so all are escaped.
 */
public final class HtmlReport {

    private static final String STYLE = """
            body { font: 14px/1.5 Verdana, Geneva, sans-serif; color: #222; background: #fff; margin: 1.5rem 2rem; }
            a { color: #05c; }
            h1, h2, h3 { font-weight: normal; border-bottom: 1px solid #ccc; padding-bottom: .2rem; }
            h2 { margin-top: 2rem; }
            h3 { font-size: 15px; margin-top: 2rem; }
            h4 { font-size: 14px; margin: 1.5rem 0 .5rem; }
            table { border-collapse: collapse; }
            th, td { border: 1px solid #ccc; padding: .25rem .6rem; text-align: left; vertical-align: top; }
            th { background: #dde4ee; font-weight: bold; }
            code, pre, .source { font: 13px/1.45 ui-monospace, Consolas, monospace; }
            td code { overflow-wrap: anywhere; }
            pre { background: #f7f7f7; border: 1px solid #ddd; padding: .5rem .8rem; overflow-x: auto; }
            .HIGH { color: #b00; font-weight: bold; }
            .MEDIUM { color: #a60; font-weight: bold; }
            .warning { background: #fff6d5; border: 1px solid #e0c060; padding: .5rem .8rem; }
            .source { border: 1px solid #ccc; }
            .source td { border: 0; padding: 0 .6rem; white-space: pre; }
            .source td:first-child { background: #f3f3f3; text-align: right; color: #777; }
            .source .hit td { background: #ffe9a8; }
            .source tr:target td { background: #ffc94d; }
            .source .note td { background: #eef4fb; white-space: normal; font: 12px/1.6 Verdana, Geneva, sans-serif; }
            .source .note td:last-child { border-left: 3px solid #05c; }
            .split { color: #b00; font-weight: bold; }
            """;

    private HtmlReport() {
    }

    /** @param accepted whether the baseline accepts a finding */
    public static String render(long flows, long calls, List<Violation> violations, Predicate<Violation> accepted) {
        return render(flows, calls, violations, accepted, (finding, frame) -> null);
    }

    /**
     * @param accepted whether the baseline accepts a finding
     * @param link     where the source of a frame of a finding can be seen, or null if it cannot
     */
    public static String render(long flows, long calls, List<Violation> violations, Predicate<Violation> accepted,
                                BiFunction<Violation, Frame, String> link) {
        List<List<Violation>> ordered = ordered(violations, accepted);

        StringBuilder html = new StringBuilder(head("CallGuard report")).append("<h1>CallGuard report</h1>\n");
        html.append("<h2>Summary</h2>\n<table>\n<tr><th>Business flows</th><th>Outgoing calls</th>")
                .append("<th>Different findings</th><th>Potentially redundant calls</th></tr>\n<tr><td>").append(flows)
                .append("</td><td>").append(calls).append("</td><td>").append(ordered.size()).append("</td><td>")
                .append(violations.stream().mapToInt(Violation::redundantCalls).sum()).append("</td></tr>\n</table>\n");
        if (flows == 0) {
            html.append("<p class=\"warning\">No incoming requests were handled in this JVM, so nothing was checked here. ")
                    .append("If your tests call an application running as a separate process or container, CallGuard must be on ")
                    .append("that application's classpath, and its report is written where that application runs.</p>\n");
        } else if (calls == 0) {
            html.append("<p class=\"warning\">No outgoing calls were seen, so nothing was checked.</p>\n");
        } else if (ordered.isEmpty()) {
            html.append("<p>No redundant calls found.</p>\n");
        }
        if (!ordered.isEmpty()) {
            byEndpoint(html, violations);
            overview(html, ordered, accepted);
            html.append("<h2>Details</h2>\n");
            for (int i = 0; i < ordered.size(); i++) {
                details(html, i + 1, ordered.get(i), link);
            }
        }
        return html.append("</body>\n</html>\n").toString();
    }

    /** Identical findings together, in the order they are numbered in. */
    static List<List<Violation>> ordered(Collection<Violation> violations, Predicate<Violation> accepted) {
        Map<String, List<Violation>> groups = violations.stream().collect(Collectors.groupingBy(
                v -> v.rule() + " | " + Baseline.endpoint(v.flow()) + " | " + Baseline.request(v), TreeMap::new,
                Collectors.toList()));
        // what needs attention first: not accepted, then the most certain
        return groups.values().stream()
                .sorted(Comparator.<List<Violation>, Boolean>comparing(g -> accepted.test(g.getFirst()))
                        .thenComparing(g -> g.getFirst().confidence()))
                .toList();
    }

    private static void byEndpoint(StringBuilder html, List<Violation> violations) {
        html.append("<h2>Findings by endpoint</h2>\n<table>\n<tr><th>Endpoint</th><th>Findings</th></tr>\n");
        violations.stream()
                .collect(Collectors.groupingBy(v -> Baseline.endpoint(v.flow()), TreeMap::new, Collectors.counting()))
                .forEach((endpoint, count) -> html.append("<tr><td><code>").append(escape(endpoint)).append("</code></td><td>")
                        .append(count).append("</td></tr>\n"));
        html.append("</table>\n");
    }

    private static void overview(StringBuilder html, List<List<Violation>> ordered, Predicate<Violation> accepted) {
        html.append("<h2>Findings</h2>\n<table>\n<tr><th>Confidence</th><th>Endpoint</th><th>Repeated request</th>")
                .append("<th>Seen</th><th>In baseline</th></tr>\n");
        for (int i = 0; i < ordered.size(); i++) {
            Violation example = ordered.get(i).getFirst();
            html.append("<tr><td class=\"").append(example.confidence()).append("\">").append(example.confidence())
                    .append("</td><td><code>").append(escape(Baseline.endpoint(example.flow()))).append("</code></td><td>")
                    .append("<a href=\"#f").append(i + 1).append("\"><code>").append(escape(Baseline.request(example)))
                    .append("</code></a></td><td>").append(ordered.get(i).size()).append("</td><td>")
                    .append(accepted.test(example) ? "yes" : "no").append("</td></tr>\n");
        }
        html.append("</table>\n");
    }

    private static void details(StringBuilder html, int number, List<Violation> same, BiFunction<Violation, Frame, String> link) {
        Violation example = same.getFirst();
        html.append("<h3 id=\"f").append(number).append("\">").append(number).append(". <code>")
                .append(escape(example.request())).append("</code> in <code>").append(escape(example.flow().entryPoint()))
                .append("</code></h3>\n<p>").append(escape(example.rule())).append(": ").append(escape(example.title()))
                .append("</p>\n");

        List<List<Violation>> variants = variants(same);
        for (int i = 0; i < variants.size(); i++) {
            if (variants.size() > 1) {
                html.append("<h4 id=\"").append(anchor(number, i, variants.size())).append("\">Call paths, variant ")
                        .append(i + 1).append(" of ").append(variants.size()).append("</h4>\n");
            }
            calls(html, variants.get(i), link);
        }
        html.append("<p>").append(escape(example.recommendation())).append("</p>\n");
        // one finding here may need several baseline lines, when the route groups paths the baseline cannot
        List<String> entries = new ArrayList<>(same.stream().map(Baseline::entry).distinct().sorted().toList());
        html.append("<p>Baseline:</p>\n<pre>").append(escape(String.join("\n", entries))).append("</pre>\n");
    }

    /** Findings that are the same but were reached differently: one list for every distinct set of call paths. */
    static List<List<Violation>> variants(List<Violation> same) {
        return List.copyOf(same.stream().collect(Collectors.groupingBy(v -> CallPaths.of(v).calls().keySet(),
                LinkedHashMap::new, Collectors.toList())).values());
    }

    /** Where a variant (counted from 0) of a finding is in the report; also names the directory of its source pages. */
    static String anchor(int number, int variant, int variants) {
        return "f" + number + (variants > 1 ? "-" + (variant + 1) : "");
    }

    private static void calls(StringBuilder html, List<Violation> samePaths, BiFunction<Violation, Frame, String> link) {
        Violation example = samePaths.getFirst();
        String tests = samePaths.stream().map(v -> v.flow().testName()).filter(Objects::nonNull).distinct().sorted()
                .map(t -> "<code>" + escape(t) + "</code>").collect(Collectors.joining(", "));
        if (!tests.isEmpty()) {
            html.append("<p>Tests: ").append(tests).append("</p>\n");
        }
        List<Invocation> calls = example.invocations();
        int split = CallPaths.of(example).split();
        for (int i = 0; i < calls.size(); i++) {
            Invocation call = calls.get(i);
            html.append("<p>Call ").append(i + 1).append(" (").append(call.durationMs()).append(" ms)</p>\n<pre>");
            for (int step = 0; step < call.stack().size(); step++) {
                Frame frame = call.stack().get(step);
                String href = link.apply(example, frame);
                String text = escape(frame.toString());
                html.append(href == null ? text : "<a href=\"" + escape(href) + "\">" + text + "</a>")
                        .append(step == split ? "  <span class=\"split\">&#8592; paths diverge here</span>\n" : "\n");
            }
            html.append("</pre>\n");
        }
        if (calls.size() > 1) {
            html.append("<p>").append(escape(ConsoleReporter.divergence(calls)))
                    .append("</p>\n");
        }
    }

    static String head(String title) {
        return "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n"
                + "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline'\">\n"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n<title>" + escape(title)
                + "</title>\n<style>\n" + STYLE + "</style>\n</head>\n<body>\n";
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
