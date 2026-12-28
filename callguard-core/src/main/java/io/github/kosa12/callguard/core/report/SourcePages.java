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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Renders the source files named in findings, as a coverage report does: one page per file under {@code sources/},
 * with the calling lines highlighted. A file that is in none of the source directories is simply not linked.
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
     * Writes a page for every source file that a finding names and that can be found.
     *
     * @return where to see a frame, relative to {@code reportDirectory}; null for a frame without a page
     */
    public static Function<Frame, String> write(Path reportDirectory, List<Path> sourceDirectories,
                                                Collection<Violation> violations) throws IOException {
        Map<String, Set<Integer>> called = new HashMap<>();
        violations.stream().flatMap(v -> v.invocations().stream()).flatMap(i -> i.stack().stream())
                .forEach(f -> called.computeIfAbsent(source(f), s -> new TreeSet<>()).add(f.line()));

        Map<String, String> pages = new HashMap<>();
        for (var file : called.entrySet()) {
            Path found = find(sourceDirectories, file.getKey());
            if (found != null) {
                String page = "sources/" + file.getKey() + ".html";
                Path target = reportDirectory.resolve(page);
                Files.createDirectories(target.getParent());
                // keep new String: readString and readAllLines throw on a file that is not UTF-8, which must still be shown
                Files.writeString(target, page(file.getKey(), new String(Files.readAllBytes(found), StandardCharsets.UTF_8),
                        file.getValue()));
                pages.put(file.getKey(), page);
            }
        }
        return frame -> {
            String page = pages.get(source(frame));
            return page == null ? null : page + "#L" + frame.line();
        };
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

    private static String page(String source, String text, Set<Integer> highlighted) {
        String report = "../".repeat((int) source.chars().filter(c -> c == '/').count() + 1) + "report.html";
        StringBuilder html = new StringBuilder(HtmlReport.head(source)).append("<p><a href=\"").append(report)
                .append("\">CallGuard report</a></p>\n<h1>").append(HtmlReport.escape(source))
                .append("</h1>\n<table class=\"source\">\n");
        List<String> lines = text.lines().toList();
        for (int number = 1; number <= lines.size(); number++) {
            html.append("<tr id=\"L").append(number).append(highlighted.contains(number) ? "\" class=\"hit" : "")
                    .append("\"><td>").append(number).append("</td><td>").append(HtmlReport.escape(lines.get(number - 1)))
                    .append("</td></tr>\n");
        }
        return html.append("</table>\n</body>\n</html>\n").toString();
    }
}
