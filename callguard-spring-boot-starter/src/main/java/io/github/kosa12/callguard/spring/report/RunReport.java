package io.github.kosa12.callguard.spring.report;

import io.github.kosa12.callguard.core.report.Baseline;
import io.github.kosa12.callguard.core.report.HtmlReport;
import io.github.kosa12.callguard.core.report.JsonReport;
import io.github.kosa12.callguard.core.model.Violation;
import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.report.SourcePages;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * One JSON and one HTML report per JVM. Test suites create several (cached) Spring contexts, each with its own collector; this
 * merges them all at JVM exit so a later context never overwrites an earlier one.
 */
public final class RunReport {

    private static final Map<Path, List<ReportCollector>> COLLECTORS = new ConcurrentHashMap<>();
    private static final Map<Path, List<ReportCollector>> PAGES = new ConcurrentHashMap<>();
    private static final Map<Path, Set<Path>> SOURCES = new ConcurrentHashMap<>();
    private static final List<ReportCollector> SUMMARIZED = new CopyOnWriteArrayList<>();
    private static final Map<Path, List<ReportCollector>> BASELINES = new ConcurrentHashMap<>();
    private static final AtomicBoolean HOOK = new AtomicBoolean();

    private RunReport() {
    }

    /** @param jsonDirectory where to write report.json, or null for none; {@code console} adds a summary line */
    public static void register(ReportCollector collector, Path jsonDirectory, boolean console) {
        if (jsonDirectory != null) {
            COLLECTORS.computeIfAbsent(jsonDirectory.toAbsolutePath(), d -> new CopyOnWriteArrayList<>()).add(collector);
        }
        if (console) {
            SUMMARIZED.add(collector);
        }
        writeAtExit();
    }

    /**
     * At JVM exit, include what this collector found in {@code report.html}. Source files found in
     * {@code sourceDirectories} are rendered next to it; none are if the list is empty.
     */
    public static void registerHtml(ReportCollector collector, Path directory, List<Path> sourceDirectories) {
        SOURCES.computeIfAbsent(directory.toAbsolutePath(), d -> new CopyOnWriteArraySet<>()).addAll(sourceDirectories);
        PAGES.computeIfAbsent(directory.toAbsolutePath(), d -> new CopyOnWriteArrayList<>()).add(collector);
        writeAtExit();
    }

    /** At JVM exit, add what this collector found to the baseline file. */
    public static void updateBaseline(ReportCollector collector, Path file) {
        BASELINES.computeIfAbsent(file.toAbsolutePath(), f -> new CopyOnWriteArrayList<>()).add(collector);
        writeAtExit();
    }

    private static void writeAtExit() {
        if (HOOK.compareAndSet(false, true)) {
            Runtime.getRuntime().addShutdownHook(new Thread(RunReport::writeAll, "callguard-report"));
        }
    }

    /** Not called from the shutdown hook: Surefire discards anything printed that late. */
    public static void printSummary() {
        if (!SUMMARIZED.isEmpty()) {
            System.out.println(summary(SUMMARIZED.stream().mapToLong(ReportCollector::flows).sum(),
                    SUMMARIZED.stream().mapToLong(ReportCollector::calls).sum(),
                    SUMMARIZED.stream().mapToInt(c -> c.violations().size()).sum()));
            long accepted = SUMMARIZED.stream().mapToLong(c -> c.violations().stream().filter(c::isAccepted).count()).sum();
            if (accepted > 0) {
                System.out.println("CallGuard: " + accepted + " of the findings are accepted by the baseline.");
            }
        }
    }

    /** A blind CallGuard looks exactly like a clean application, so say when nothing was watched. */
    static String summary(long flows, long calls, int findings) {
        String line = "CallGuard: " + flows + " business flow(s), " + calls + " outgoing HTTP call(s), " + findings + " finding(s).";
        if (flows == 0) {
            return "WARNING " + line + " No incoming requests were handled in this JVM, so nothing was checked here. "
                    + "If your tests call an application running as a separate process or container, this JVM cannot see it: "
                    + "CallGuard must be on that application's classpath, and reports there when it stops. Otherwise check "
                    + "that your tests send requests to a servlet application started in this JVM.";
        }
        if (calls == 0) {
            return "WARNING " + line + " No outgoing calls were seen, so nothing was checked. If the application does make "
                    + "HTTP calls: only RestTemplate, RestClient, WebClient, Apache HttpClient 4/5 "
                    + "and the JDK HttpClient are watched, and only on the thread handling the request.";
        }
        return line;
    }

    /**
     * Writes the reports for every registered output directory, and baselines being updated. A file that cannot be
     * written is reported on the console and does not keep the others from being written. Also callable from tests.
     */
    public static void writeAll() {
        BASELINES.forEach((file, collectors) -> attempt(file, () ->
                Baseline.add(file, collectors.stream().flatMap(c -> c.distinctFindings().stream()).toList())));
        COLLECTORS.forEach((dir, collectors) -> write(dir.resolve("report.json"),
                () -> JsonReport.render(flows(collectors), calls(collectors), violations(collectors))));
        PAGES.forEach((dir, collectors) -> write(dir.resolve("report.html"), () -> {
            List<Violation> violations = violations(collectors);
            Predicate<Violation> accepted = v -> collectors.stream().anyMatch(c -> c.isAccepted(v));
            return HtmlReport.render(flows(collectors), calls(collectors), violations, accepted,
                    sources(dir, violations, accepted));
        }));
    }

    /** The report is still worth writing when the source pages cannot be. */
    private static BiFunction<Violation, Frame, String> sources(Path dir, List<Violation> violations,
                                                                Predicate<Violation> accepted) {
        try {
            return SourcePages.write(dir, List.copyOf(SOURCES.get(dir)), violations, accepted);
        } catch (IOException e) {
            System.err.println("CallGuard could not write the source pages under " + dir + ": " + e);
            return (finding, frame) -> null;
        }
    }

    private static long flows(List<ReportCollector> collectors) {
        return collectors.stream().mapToLong(ReportCollector::flows).sum();
    }

    private static long calls(List<ReportCollector> collectors) {
        return collectors.stream().mapToLong(ReportCollector::calls).sum();
    }

    private static List<Violation> violations(List<ReportCollector> collectors) {
        return collectors.stream().flatMap(c -> c.violations().stream()).toList();
    }

    private static void write(Path file, Supplier<String> content) {
        attempt(file, () -> {
            Files.createDirectories(file.getParent());
            // not createTempFile: it makes files only their owner can read, and the report would stay that way
            Path tmp = file.resolveSibling("report" + UUID.randomUUID() + ".tmp");
            Files.writeString(tmp, content.get());
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        });
    }

    @FunctionalInterface
    private interface Writing {
        void run() throws IOException;
    }

    private static void attempt(Path file, Writing writing) {
        try {
            writing.run();
        } catch (IOException | RuntimeException e) {
            System.err.println("CallGuard could not write " + file + ": " + e);
        }
    }
}
