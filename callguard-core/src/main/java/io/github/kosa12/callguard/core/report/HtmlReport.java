package io.github.kosa12.callguard.core.report;

import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * The report for people: one self-contained page, without scripts. Identical findings (the same baseline line) are
 * shown once, however many tests hit them. Paths, queries and test names come from requests, so all are escaped.
 */
public final class HtmlReport {

    private static final String HEAD = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
            <meta charset="utf-8">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>CallGuard report</title>
            <style>
            :root { color-scheme: light dark; --line: #8884; }
            body { font: 15px/1.5 system-ui, sans-serif; max-width: 62rem; margin: 2rem auto; padding: 0 1rem; }
            .totals { display: flex; flex-wrap: wrap; gap: 2rem; margin: 0 0 1.5rem; }
            .totals b { display: block; font-size: 1.6rem; }
            details { border: 1px solid var(--line); border-radius: 6px; margin: .6rem 0; padding: .6rem .9rem; }
            summary { cursor: pointer; }
            code, pre { font: 13px/1.5 ui-monospace, monospace; }
            code { overflow-wrap: anywhere; }
            pre { overflow-x: auto; border-left: 3px solid var(--line); padding-left: .8rem; }
            .tag { border: 1px solid var(--line); border-radius: 1rem; padding: 0 .5rem; font-size: 12px; white-space: nowrap; }
            .HIGH { border-color: #d33; color: #d33; }
            .MEDIUM { border-color: #c70; color: #c70; }
            .warning { border: 1px solid #c70; border-radius: 6px; padding: .6rem .9rem; }
            </style>
            </head>
            <body>
            <h1>CallGuard report</h1>
            """;

    private HtmlReport() {
    }

    /** @param accepted whether the baseline accepts a finding */
    public static String render(long flows, long calls, List<Violation> violations, Predicate<Violation> accepted) {
        Map<String, List<Violation>> groups = violations.stream()
                .collect(Collectors.groupingBy(Baseline::entry, TreeMap::new, Collectors.toList()));
        // what needs attention first: not accepted, then the most certain
        List<Map.Entry<String, List<Violation>>> ordered = groups.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, List<Violation>>, Boolean>comparing(g -> accepted.test(g.getValue().getFirst()))
                        .thenComparing(g -> g.getValue().getFirst().confidence()))
                .toList();

        StringBuilder html = new StringBuilder(HEAD).append("<p class=\"totals\">");
        total(html, flows, "business flows");
        total(html, calls, "outgoing calls");
        total(html, groups.size(), "different findings");
        total(html, violations.stream().mapToInt(Violation::redundantCalls).sum(), "potentially redundant calls");
        html.append("</p>\n");
        if (flows == 0) {
            html.append("<p class=\"warning\">No incoming requests were handled in this JVM, so nothing was checked here. ")
                    .append("If your tests call an application running as a separate process or container, CallGuard must be on ")
                    .append("that application's classpath, and its report is written where that application runs.</p>\n");
        } else if (calls == 0) {
            html.append("<p class=\"warning\">No outgoing calls were seen, so nothing was checked.</p>\n");
        } else if (groups.isEmpty()) {
            html.append("<p>No redundant calls found.</p>\n");
        }
        ordered.forEach(g -> finding(html, g.getKey(), g.getValue(), accepted.test(g.getValue().getFirst())));
        return html.append("</body>\n</html>\n").toString();
    }

    private static void total(StringBuilder html, long value, String label) {
        html.append("<span><b>").append(value).append("</b>").append(label).append("</span>");
    }

    private static void finding(StringBuilder html, String entry, List<Violation> same, boolean accepted) {
        Violation example = same.getFirst();
        html.append("<details>\n<summary><span class=\"tag ").append(example.confidence()).append("\">")
                .append(example.confidence()).append("</span> ");
        if (accepted) {
            html.append("<span class=\"tag\">in baseline</span> ");
        }
        html.append("<code>").append(escape(example.request())).append("</code> in <code>")
                .append(escape(example.flow().entryPoint())).append("</code>, seen ").append(same.size())
                .append(same.size() == 1 ? " time" : " times").append("</summary>\n");
        html.append("<p>").append(escape(example.rule())).append(": ").append(escape(example.title())).append("</p>\n");

        String tests = same.stream().map(v -> v.flow().testName()).filter(Objects::nonNull).distinct().sorted()
                .map(t -> "<code>" + escape(t) + "</code>").collect(Collectors.joining(", "));
        if (!tests.isEmpty()) {
            html.append("<p>Tests: ").append(tests).append("</p>\n");
        }
        List<Invocation> calls = example.invocations();
        for (int i = 0; i < calls.size(); i++) {
            Invocation call = calls.get(i);
            html.append("<p>Call ").append(i + 1).append(" (").append(call.durationMs()).append(" ms)</p>\n<pre>");
            for (Frame frame : call.stack()) {
                html.append(escape(frame.toString())).append('\n');
            }
            html.append("</pre>\n");
        }
        if (calls.size() > 1) {
            html.append("<p>").append(escape(ConsoleReporter.divergence(calls.get(0).stack(), calls.get(1).stack())))
                    .append("</p>\n");
        }
        html.append("<p>").append(escape(example.recommendation())).append("</p>\n")
                .append("<p>Baseline line: <code>").append(escape(entry)).append("</code></p>\n</details>\n");
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
