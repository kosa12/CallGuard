package io.github.kosa12.callguard.spring.web;

import io.github.kosa12.callguard.core.detection.DetectionEngine;
import io.github.kosa12.callguard.core.record.FlowRecorder;
import io.github.kosa12.callguard.core.report.Reporter;
import io.github.kosa12.callguard.core.context.ThreadLocalContextProvider;
import io.github.kosa12.callguard.core.model.Violation;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.function.Function;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.web.filter.OncePerRequestFilter;

/** Every incoming request is one business flow: open on entry, analyze and discard in {@code finally}. */
public final class CallGuardFilter extends OncePerRequestFilter {

    private static final Log log = LogFactory.getLog(CallGuardFilter.class);

    private final FlowRecorder recorder;
    private final ThreadLocalContextProvider context;
    private final DetectionEngine engine;
    private final List<Reporter> reporters;
    private final Function<HttpServletRequest, String> testName;

    public CallGuardFilter(FlowRecorder recorder, ThreadLocalContextProvider context, DetectionEngine engine, List<Reporter> reporters,
                           Function<HttpServletRequest, String> testName) {
        this.testName = testName;
        this.recorder = recorder;
        this.context = context;
        this.engine = engine;
        this.reporters = reporters;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        String flowId = recorder.open(req.getMethod() + " " + req.getRequestURI(), testName.apply(req));
        try (var _ = context.bind(flowId)) {
            chain.doFilter(req, res);
        } finally {
            analyze(flowId);
        }
    }

    private void analyze(String flowId) {
        try {
            recorder.close(flowId, flow -> {
                List<Violation> violations = engine.analyze(flow);
                reporters.forEach(r -> r.report(flow, violations));
            });
        } catch (RuntimeException e) {
            // analysis must never break the application, but it must not vanish either
            log.warn("CallGuard analysis failed; the request itself was not affected", e);
        }
    }
}
