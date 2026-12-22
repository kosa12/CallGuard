package io.github.kosa12.callguard.spring.report;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.report.Reporter;
import io.github.kosa12.callguard.core.model.Violation;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/** Keeps run-wide totals and the violations seen so far (bounded). Used by tests, FAIL mode and the JSON report. */
public final class ReportCollector implements Reporter {

    private static final int MAX_VIOLATIONS = 10_000;

    private final AtomicLong flows = new AtomicLong();
    private final AtomicLong calls = new AtomicLong();
    private final ConcurrentLinkedQueue<Violation> violations = new ConcurrentLinkedQueue<>();

    private final Set<Violation> claimed = Collections.newSetFromMap(new IdentityHashMap<>());

    @Override
    public void report(FlowSnapshot flow, List<Violation> found) {
        flows.incrementAndGet();
        calls.addAndGet(flow.invocations().size() + flow.dropped());
        found.forEach(v -> {
            if (violations.size() < MAX_VIOLATIONS) {
                violations.add(v);
            }
        });
    }

    public long flows() { return flows.get(); }
    public long calls() { return calls.get(); }
    public List<Violation> violations() { return List.copyOf(violations); }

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
