package io.github.kosa12.callguard.core.report;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;
import java.util.List;
import java.util.function.Consumer;

public final class ConsoleReporter implements Reporter {

    private final Consumer<String> out;

    public ConsoleReporter(Consumer<String> out) {
        this.out = out;
    }

    @Override
    public void report(FlowSnapshot flow, List<Violation> violations) {
        violations.forEach(v -> out.accept(format(v)));
    }

    public static String format(Violation v) {
        StringBuilder sb = new StringBuilder("\n");
        sb.append("CallGuard - ").append(v.rule()).append('\n').append(v.title()).append("\n\n");
        if (v.flow().testName() != null) {
            sb.append("Test: ").append(v.flow().testName()).append('\n');
        }
        sb.append("Business flow: ").append(v.flow().entryPoint()).append("\n\n");
        sb.append("Request: ").append(v.request()).append('\n');
        sb.append("Occurrences: ").append(v.invocations().size()).append('\n');
        sb.append("Potentially redundant calls: ").append(v.redundantCalls()).append("\n\n");
        String[] ordinal = {"First", "Second", "Third"};
        for (int i = 0; i < v.invocations().size(); i++) {
            Invocation inv = v.invocations().get(i);
            sb.append(i < ordinal.length ? ordinal[i] : (i + 1) + "th").append(" invocation (").append(inv.durationMs()).append("ms):\n");
            inv.stack().forEach(f -> sb.append("  ").append(f).append('\n'));
            sb.append('\n');
        }
        if (v.invocations().size() > 1) { // a custom rule may report fewer calls, or none
            sb.append(divergence(v.invocations())).append("\n\n");
        }
        sb.append("Confidence: ").append(v.confidence()).append("\n\n");
        sb.append("Recommendation:\n  ").append(v.recommendation()).append('\n');
        return sb.toString();
    }

    /** Where the first call's path and the first different one part ways. */
    static String divergence(List<Invocation> calls) {
        List<Frame> first = calls.getFirst().stack();
        return divergence(first, calls.stream().map(Invocation::stack).filter(s -> !s.equals(first)).findFirst().orElse(first));
    }

    /** Where two call paths part ways (stacks are outermost-first). */
    static String divergence(List<Frame> a, List<Frame> b) {
        int n = Math.min(a.size(), b.size());
        for (int i = 0; i < n; i++) {
            if (!a.get(i).sameMethod(b.get(i))) {
                return "Paths diverge after " + (i == 0 ? "the entry point" : a.get(i - 1)) + ": " + a.get(i) + " vs " + b.get(i);
            }
            if (a.get(i).line() != b.get(i).line()) {
                return "Paths diverge in " + a.get(i).simpleClassName() + "." + a.get(i).method()
                        + " (line " + a.get(i).line() + " vs " + b.get(i).line() + ")";
            }
        }
        return "Both calls come from the same call path (possible loop or retry).";
    }
}
