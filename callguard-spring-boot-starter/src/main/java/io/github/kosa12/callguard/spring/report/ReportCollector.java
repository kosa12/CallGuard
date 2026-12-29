package io.github.kosa12.callguard.spring.report;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.report.Baseline;
import io.github.kosa12.callguard.core.report.Reporter;
import io.github.kosa12.callguard.core.model.Violation;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.Collection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

/** Keeps run-wide totals and the violations seen so far (bounded). Used by tests, FAIL mode and the JSON report. */
public final class ReportCollector implements Reporter {

    private static final Log log = LogFactory.getLog(ReportCollector.class);
    private static final int MAX_VIOLATIONS = 10_000;

    private final AtomicLong flows = new AtomicLong();
    private final AtomicLong calls = new AtomicLong();
    private final ConcurrentLinkedQueue<Violation> violations = new ConcurrentLinkedQueue<>();

    private final AtomicBoolean full = new AtomicBoolean();

    private final Set<Violation> claimed = Collections.newSetFromMap(new IdentityHashMap<>());

    private final Baseline baseline;
    // one finding per baseline line; clear() leaves these, so that an update at JVM exit misses nothing
    private final Map<String, Violation> distinct = new ConcurrentHashMap<>();

    public ReportCollector() {
        this(Baseline.of(List.of()));
    }

    public ReportCollector(Baseline baseline) {
        this.baseline = baseline;
    }

    /** Whether this finding is one the baseline accepts. */
    public boolean isAccepted(Violation violation) {
        return baseline.covers(violation);
    }

    @Override
    public void report(FlowSnapshot flow, List<Violation> found) {
        flows.incrementAndGet();
        calls.addAndGet(flow.invocations().size() + flow.dropped());
        found.forEach(v -> {
            if (distinct.size() < MAX_VIOLATIONS) {
                distinct.putIfAbsent(Baseline.entry(v), v);
            }
            if (violations.size() < MAX_VIOLATIONS) {
                violations.add(v);
            } else if (!full.getAndSet(true)) {
                log.warn("CallGuard keeps no more than " + MAX_VIOLATIONS + " findings; further ones are missing from the "
                        + "reports and fail no test");
            }
        });
    }

    public long flows() { return flows.get(); }
    public long calls() { return calls.get(); }
    public List<Violation> violations() { return List.copyOf(violations); }

    /** Every different finding of the run, including any cleared since. */
    Collection<Violation> distinctFindings() {
        return distinct.values();
    }

    /** Violations of {@code testName} (and optionally of unknown origin) not yet handed to a test; each is claimed once. */
    public synchronized List<Violation> claim(String testName, boolean includeUnknown) {
        List<Violation> mine = new ArrayList<>();
        for (Violation v : violations) {
            String t = v.flow().testName();
            if ((t == null ? includeUnknown : t.equals(testName)) && claimed.add(v)) {
                mine.add(v);
            }
        }
        return mine;
    }

    public synchronized void clear() {
        claimed.clear();
        flows.set(0);
        calls.set(0);
        violations.clear();
    }
}
