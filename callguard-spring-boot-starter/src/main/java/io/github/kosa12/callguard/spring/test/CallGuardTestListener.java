package io.github.kosa12.callguard.spring.test;

import io.github.kosa12.callguard.spring.CallGuardProperties;
import io.github.kosa12.callguard.spring.report.ReportCollector;
import io.github.kosa12.callguard.core.record.FlowRecorder;
import io.github.kosa12.callguard.core.report.Baseline;
import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Violation;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.test.context.TestContext;
import org.springframework.test.context.TestExecutionListener;

/**
 * Auto-registered through {@code META-INF/spring.factories} for every Spring test. It (1) tells server threads which
 * test is running and (2) in FAIL mode turns violations into a failure of that test, on the test thread, where JUnit
 * and Maven can see it.
 */
public final class CallGuardTestListener implements TestExecutionListener {

    private static final Log log = LogFactory.getLog(CallGuardTestListener.class);
    private static final long DRAIN_TIMEOUT_MS = 5_000;

    @Override
    public void beforeTestMethod(TestContext c) {
        CurrentTest.start(c.hasApplicationContext() ? c.getApplicationContext() : null, name(c));
    }

    @Override
    public void afterTestMethod(TestContext c) {
        ReportCollector collector = null;
        CallGuardProperties props = null;
        boolean last;
        try {
            if (c.getTestException() == null && c.hasApplicationContext()) { // never mask a real test failure
                var ctx = c.getApplicationContext();
                props = ctx.getBeanProvider(CallGuardProperties.class).getIfAvailable();
                FlowRecorder recorder = ctx.getBeanProvider(FlowRecorder.class).getIfAvailable();
                if (props != null && recorder != null && props.getMode() == CallGuardProperties.Mode.FAIL) {
                    collector = ctx.getBeanProvider(ReportCollector.class).getIfAvailable();
                    awaitFlowsClosed(recorder, name(c));
                }
            }
        } finally {
            last = CurrentTest.end();
        }
        if (collector != null) {
            // a finding of unknown origin is raised by the last of the overlapping tests, so it is raised exactly once
            List<Violation> claimed = collector.claim(name(c), last);
            if (!props.getBaseline().isUpdate()) {
                ReportCollector known = collector;
                fail(name(c), claimed.stream().filter(v -> !known.isAccepted(v)).toList(), props);
            }
        }
    }

    private static void fail(String test, List<Violation> claimed, CallGuardProperties props) {
        // Confidence is declared most certain first, so a lower ordinal means more certain.
        List<Violation> found = claimed.stream()
                .filter(v -> v.confidence().compareTo(props.getFailOnConfidence()) <= 0)
                .toList();
        if (!found.isEmpty()) {
            StringBuilder sb = new StringBuilder("CallGuard (mode FAIL): ").append(found.size())
                    .append(" violation(s) in ").append(test).append('\n');
            found.forEach(v -> describe(sb, v, props));
            throw new AssertionError(sb.toString());
        }
    }

    /** Each call's path, so the failure is actionable without scrolling back to the console report. */
    private static void describe(StringBuilder sb, Violation v, CallGuardProperties props) {
        sb.append("  ").append(v.rule()).append(' ').append(v.request()).append(" x").append(v.invocations().size())
                .append(" in ").append(v.flow().entryPoint()).append(" (confidence ").append(v.confidence()).append(')')
                .append(v.flow().testName() == null ? " [may belong to another test that ran in parallel]" : "")
                .append('\n');
        if (props.getBaseline().getFile() != null) {
            sb.append("    baseline line: ").append(Baseline.entry(v)).append('\n');
        }
        for (int i = 0; i < v.invocations().size(); i++) {
            sb.append("    call ").append(i + 1).append(": ").append(v.invocations().get(i).stack().stream()
                    .map(Frame::toString).collect(Collectors.joining(" > "))).append('\n');
        }
    }

    /** The server thread analyses after the response is sent; give it a moment so its findings are not missed. */
    private static void awaitFlowsClosed(FlowRecorder recorder, String test) {
        long deadline = System.currentTimeMillis() + DRAIN_TIMEOUT_MS;
        while (recorder.openFlows(test) > 0) {
            if (System.currentTimeMillis() >= deadline) {
                log.warn("CallGuard stopped waiting for requests still being handled after " + test
                        + "; their findings cannot fail it");
                return;
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static String name(TestContext c) {
        return c.getTestClass().getSimpleName() + "." + c.getTestMethod().getName();
    }
}
