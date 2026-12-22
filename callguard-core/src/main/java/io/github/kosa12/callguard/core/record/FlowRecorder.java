package io.github.kosa12.callguard.core.record;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Invocation;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Thread-safe store of open flows. A flow exists only between {@link #open} and {@link #close}, so state cannot
 * outlive the request that created it. Each flow keeps at most {@code maxInvocations} calls (memory bound).
 */
public final class FlowRecorder {

    private final Map<String, Flow> open = new ConcurrentHashMap<>();
    private final int maxInvocations;

    public FlowRecorder(int maxInvocations) {
        this.maxInvocations = maxInvocations;
    }

    public String open(String entryPoint, String testName) {
        String id = UUID.randomUUID().toString();
        open.put(id, new Flow(id, entryPoint, testName));
        return id;
    }

    /** Silently ignores unknown/closed flows: a late call from an orphaned thread must not resurrect state. */
    public void record(Invocation invocation) {
        Flow f = open.get(invocation.flowId());
        if (f != null) {
            f.add(invocation);
        }
    }

    /**
     * Hands the finished flow to {@code analysis} and then discards it. The flow counts as open until analysis has
     * returned, so anyone waiting for {@link #openFlows} is guaranteed to see its findings.
     */
    public void close(String flowId, Consumer<FlowSnapshot> analysis) {
        Flow f = open.get(flowId);
        if (f == null) {
            return;
        }
        try {
            analysis.accept(f.snapshot());
        } finally {
            open.remove(flowId);
        }
    }

    public int openFlows() {
        return open.size();
    }

    /** Open flows that are {@code testName}'s or of unknown origin: other parallel tests' flows are not waited for. */
    public int openFlows(String testName) {
        return (int) open.values().stream().filter(f -> f.testName == null || f.testName.equals(testName)).count();
    }

    private final class Flow {
        private final String id, entryPoint, testName;
        private final List<Invocation> invocations = new ArrayList<>();
        private int dropped;

        Flow(String id, String entryPoint, String testName) {
            this.id = id;
            this.entryPoint = entryPoint;
            this.testName = testName;
        }

        synchronized void add(Invocation i) {
            if (invocations.size() < maxInvocations) {
                invocations.add(i);
            } else {
                dropped++;
            }
        }

        synchronized FlowSnapshot snapshot() {
            return new FlowSnapshot(id, entryPoint, testName, List.copyOf(invocations), dropped);
        }
    }
}
