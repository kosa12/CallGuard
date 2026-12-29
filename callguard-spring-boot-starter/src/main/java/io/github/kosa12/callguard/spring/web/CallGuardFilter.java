package io.github.kosa12.callguard.spring.web;

import io.github.kosa12.callguard.core.detection.DetectionEngine;
import io.github.kosa12.callguard.core.record.FlowRecorder;
import io.github.kosa12.callguard.core.report.Reporter;
import io.github.kosa12.callguard.core.model.FlowSnapshot;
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
        try (var scope = context.bind(flowId)) {
            chain.doFilter(req, res);
        } finally {
            analyze(flowId, req);
        }
    }

    /** The route Spring MVC matched, so that reports can group by endpoint; null if it matched none in particular. */
    private static String route(HttpServletRequest req) {
        // by name, so that servlet applications without Spring MVC still work
        Object pattern = req.getAttribute("org.springframework.web.servlet.HandlerMapping.bestMatchingPattern");
        // "/**" is what static resources and catch-alls match: it names no endpoint
        return pattern == null || "/**".equals(pattern.toString()) ? null
                : req.getMethod() + " " + req.getContextPath() + pattern;
    }

    private void analyze(String flowId, HttpServletRequest req) {
        try {
            recorder.close(flowId, closed -> {
                FlowSnapshot flow = new FlowSnapshot(closed.id(), closed.entryPoint(), closed.testName(),
                        closed.invocations(), closed.dropped(), route(req));
                if (flow.dropped() > 0) {
                    log.warn("CallGuard checked only the first " + flow.invocations().size() + " calls of " + flow.entryPoint()
                            + " and ignored " + flow.dropped() + "; raise callguard.http.max-invocations-per-flow to check them all");
                }
                List<Violation> violations = engine.analyze(flow);
                reporters.forEach(r -> r.report(flow, violations));
            });
        } catch (RuntimeException e) {
            // analysis must never break the application, but it must not vanish either
            log.warn("CallGuard analysis failed; the request itself was not affected", e);
        }
    }
}
