package io.github.kosa12.callguard.spring.report;

import io.github.kosa12.callguard.core.report.Baseline;
import io.github.kosa12.callguard.core.report.JsonReport;
import io.github.kosa12.callguard.core.model.Violation;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * One JSON report per JVM. Test suites create several (cached) Spring contexts, each with its own collector; this
 * merges them all at JVM exit so a later context never overwrites an earlier one.
 */
public final class RunReport {

    private static final Map<Path, List<ReportCollector>> COLLECTORS = new ConcurrentHashMap<>();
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
            return "WARNING " + line + " No incoming requests were seen, so nothing was checked.";
        }
        if (calls == 0) {
            return "WARNING " + line + " No outgoing calls were seen, so nothing was checked. If the application does make "
                    + "HTTP calls: only RestTemplate, RestClient, WebClient, Apache HttpClient 4/5 "
                    + "and the JDK HttpClient are watched, and only on the thread handling the request.";
        }
        return line;
    }

    /** Writes {@code report.json} for every registered output directory, and baselines being updated. Also callable from tests. */
    public static void writeAll() {
        BASELINES.forEach((file, collectors) -> {
            try {
                Baseline.add(file, collectors.stream().flatMap(c -> c.distinctFindings().stream()).toList());
            } catch (IOException e) {
                throw new UncheckedIOException("CallGuard could not write " + file, e);
            }
        });
        COLLECTORS.forEach((dir, collectors) -> {
            long flows = 0;
            long calls = 0;
            List<Violation> violations = new ArrayList<>();
            for (ReportCollector c : collectors) {
                flows += c.flows();
                calls += c.calls();
                violations.addAll(c.violations());
            }
            try {
                Files.createDirectories(dir);
                Path tmp = Files.createTempFile(dir, "report", ".tmp");
                Files.writeString(tmp, JsonReport.render(flows, calls, violations));
                Files.move(tmp, dir.resolve("report.json"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                throw new UncheckedIOException("CallGuard could not write " + dir.resolve("report.json"), e);
            }
        });
    }
}
