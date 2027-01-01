package io.github.kosa12.callguard.core.report;

import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Violation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Renders the source files named in findings, as a coverage report does: pages for each finding under {@code sources/},
 * with the calling lines highlighted and explained. A file that is in none of the source directories is simply not linked.
 */
public final class SourcePages {

    private static final List<String> LAYOUTS = List.of("src/main/java", "src/main/kotlin");

    private SourcePages() {
    }

    /** The conventional source directories of the module in {@code module} and of the modules beside it. */
    public static List<Path> conventionalDirectories(Path module) {
        Path absolute = module.toAbsolutePath().normalize();
        List<Path> modules = new ArrayList<>(List.of(absolute));
        Path parent = absolute.getParent();
        // only look around when the parent is a build of its own, not just whatever directory the project is in
        if (parent != null && Stream.of("pom.xml", "settings.gradle", "settings.gradle.kts")
                .anyMatch(build -> Files.exists(parent.resolve(build)))) {
            try (Stream<Path> siblings = Files.list(parent)) {
                siblings.filter(s -> !s.equals(absolute)).sorted().forEach(modules::add);
            } catch (IOException e) {
                System.err.println("CallGuard cannot look for sources in " + parent + ": " + e);
            }
        }
        return modules.stream().flatMap(m -> LAYOUTS.stream().map(m::resolve)).filter(Files::isDirectory).toList();
    }

    /**
     * Writes the source files on the call paths of every finding, as far as they can be found. Each variant of a finding
     * gets pages of its own, so a page is only about the finding it was opened from. Under each calling line it says
     * which call passes there, where that call goes next and where the paths diverge.
     *
     * @param accepted whether the baseline accepts a finding; must be what the report is rendered with, as it decides
     *                 how findings are numbered
     * @return where to see a frame of a finding, relative to {@code reportDirectory}; null if there is no page for it
     */
    public static BiFunction<Violation, Frame, String> write(Path reportDirectory, List<Path> sourceDirectories,
                                                             Collection<Violation> violations,
                                                             Predicate<Violation> accepted) throws IOException {
        Map<Violation, Function<Frame, String>> links = new IdentityHashMap<>();
        List<List<Violation>> findings = HtmlReport.ordered(violations, accepted);
        for (int i = 0; i < findings.size(); i++) {
            List<List<Violation>> variants = HtmlReport.variants(findings.get(i));
            for (int j = 0; j < variants.size(); j++) {
                Violation finding = variants.get(j).getFirst();
                String name = "Finding " + (i + 1) + (variants.size() > 1 ? ", variant " + (j + 1) : "");
                links.put(finding, write(reportDirectory, sourceDirectories, finding, name,
                        HtmlReport.anchor(i + 1, j, variants.size())));
            }
        }
        return (finding, frame) -> links.getOrDefault(finding, f -> null).apply(frame);
    }

    private static Function<Frame, String> write(Path reportDirectory, List<Path> sourceDirectories, Violation finding,
                                                 String name, String anchor) throws IOException {
        Map<String, Path> files = new HashMap<>();
        finding.invocations().stream().flatMap(i -> i.stack().stream()).map(SourcePages::source).distinct()
                .forEach(source -> {
                    Path found = find(sourceDirectories, source);
                    if (found != null) {
                        files.put(source, found);
                    }
                });
        String directory = "sources/" + anchor + "/";
        Function<Frame, String> link = frame -> files.containsKey(source(frame))
                ? directory + source(frame) + ".html#L" + frame.line() : null;

        for (var file : files.entrySet()) {
            Path target = reportDirectory.resolve(directory + file.getKey() + ".html");
            Files.createDirectories(target.getParent());
            // keep new String: readString and readAllLines throw on a file that is not UTF-8, which must still be shown
            Files.writeString(target, page(file.getKey(), new String(Files.readAllBytes(file.getValue()),
                    StandardCharsets.UTF_8), finding, name, anchor, link));
        }
        return link;
    }

    /** Where the frame's file is, relative to a source directory: its package and its file name. */
    private static String source(Frame frame) {
        String type = frame.className();
        return type.substring(0, type.lastIndexOf('.') + 1).replace('.', '/') + frame.file();
    }

    private static Path find(List<Path> directories, String source) {
        for (Path directory : directories) {
            Path root = directory.toAbsolutePath().normalize();
            Path file = root.resolve(source).normalize();
            if (file.startsWith(root) && Files.isRegularFile(file)) {
                return file;
            }
        }
        return null;
    }

    private static String page(String source, String text, Violation finding, String name, String anchor,
                               Function<Frame, String> link) {
        String root = "../".repeat((int) source.chars().filter(c -> c == '/').count() + 2);
        Function<Frame, String> linked = frame -> {
            String href = link.apply(frame);
            String label = HtmlReport.escape(frame.toString());
            return href == null ? label : "<a href=\"" + HtmlReport.escape(root + href) + "\">" + label + "</a>";
        };
        StringBuilder html = new StringBuilder(HtmlReport.head(source)).append("<p><a href=\"").append(root)
                .append("report.html\">CallGuard report</a></p>\n<h1>").append(HtmlReport.escape(source)).append("</h1>\n");
        Map<Integer, List<String>> notes = new HashMap<>();
        CallPaths paths = CallPaths.of(finding);
        overview(html, "<a href=\"" + root + "report.html#" + anchor + "\">" + name + "</a>", finding, paths, linked);
        annotate(notes, source, finding, paths, linked);
        html.append("<table class=\"source\">\n");
        List<String> lines = text.lines().toList();
        for (int number = 1; number <= lines.size(); number++) {
            List<String> here = notes.getOrDefault(number, List.of());
            html.append("<tr id=\"L").append(number).append(here.isEmpty() ? "" : "\" class=\"hit")
                    .append("\"><td>").append(number).append("</td><td>").append(HtmlReport.escape(lines.get(number - 1)))
                    .append("</td></tr>\n");
            here.forEach(note -> html.append("<tr class=\"note\"><td></td><td>").append(note).append("</td></tr>\n"));
        }
        return html.append("</table>\n</body>\n</html>\n").toString();
    }

    /** What is called repeatedly, and every path to it from start to end. */
    private static void overview(StringBuilder html, String name, Violation finding, CallPaths paths,
                                 Function<Frame, String> anchor) {
        html.append("<p>").append(name).append(": <code>").append(HtmlReport.escape(finding.request()))
                .append("</code> in <code>").append(HtmlReport.escape(finding.flow().entryPoint())).append("</code>, ")
                .append(finding.invocations().size()).append(" calls, ").append(finding.redundantCalls())
                .append(" potentially redundant</p>\n<ul>\n");
        paths.calls().forEach((path, calls) -> {
            html.append("<li>").append(capitalized(CallPaths.name(calls))).append(": ");
            for (int step = 0; step < path.size(); step++) {
                html.append(step == 0 ? "" : " &#8594; ").append(anchor.apply(path.get(step)))
                        .append(step == paths.split() ? " <span class=\"split\">(paths diverge here)</span>" : "");
            }
            html.append("</li>\n");
        });
        html.append("</ul>\n");
    }

    private static void annotate(Map<Integer, List<String>> notes, String source, Violation finding, CallPaths paths,
                                 Function<Frame, String> anchor) {
        paths.calls().forEach((path, calls) -> {
            for (int step = 0; step < path.size(); step++) {
                Frame frame = path.get(step);
                if (!source(frame).equals(source)) {
                    continue;
                }
                StringBuilder note = new StringBuilder("<b>").append(capitalized(CallPaths.name(calls)))
                        .append("</b>, step ").append(step + 1).append(" of ").append(path.size()).append(": ");
                if (step + 1 < path.size()) {
                    note.append("next is ").append(anchor.apply(path.get(step + 1)));
                } else {
                    note.append("request sent here: <code>").append(HtmlReport.escape(finding.request())).append("</code>");
                    if (calls.size() > 1) {
                        note.append(' ').append(calls.size()).append(" times");
                    } else if (calls.getFirst() > 1) {
                        note.append(" <b>again</b>");
                    }
                }
                if (step == paths.split()) {
                    note.append("<br><span class=\"split\">Paths diverge here:</span> ").append(others(path, paths, anchor));
                }
                notes.computeIfAbsent(frame.line(), l -> new ArrayList<>()).add(note.toString());
            }
        });
    }

    /** Where the calls that did not take {@code path} went instead. */
    private static String others(List<Frame> path, CallPaths paths, Function<Frame, String> anchor) {
        return paths.calls().entrySet().stream().filter(other -> !other.getKey().equals(path))
                .map(other -> CallPaths.name(other.getValue()) + (paths.common() < other.getKey().size()
                        ? " via " + anchor.apply(other.getKey().get(paths.common())) : " straight to the request"))
                .collect(Collectors.joining("; "));
    }

    private static String capitalized(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
