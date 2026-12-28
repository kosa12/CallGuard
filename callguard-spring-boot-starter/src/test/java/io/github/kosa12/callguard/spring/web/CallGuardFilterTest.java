package io.github.kosa12.callguard.spring.web;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import io.github.kosa12.callguard.core.context.ThreadLocalContextProvider;
import io.github.kosa12.callguard.core.detection.DetectionEngine;
import io.github.kosa12.callguard.core.record.FlowRecorder;

class CallGuardFilterTest {

    private static String routeFor(String pattern) throws Exception {
        String[] route = new String[1];
        CallGuardFilter filter = new CallGuardFilter(new FlowRecorder(10), new ThreadLocalContextProvider(),
                new DetectionEngine(List.of()), List.of((flow, violations) -> route[0] = flow.route()), r -> null);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/shop/users/alice");
        request.setContextPath("/shop");
        request.setAttribute("org.springframework.web.servlet.HandlerMapping.bestMatchingPattern", pattern);
        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
        return route[0];
    }

    @Test
    void theFlowCarriesTheRouteSpringMatched() throws Exception {
        assertThat(routeFor("/users/{name}")).isEqualTo("GET /shop/users/{name}");
        assertThat(routeFor("/**")).isNull();
        assertThat(routeFor(null)).isNull();
    }

    @Test
    void aFailingRuleNeverAffectsTheRequest() throws Exception {
        FlowRecorder recorder = new FlowRecorder(10);
        DetectionEngine broken = new DetectionEngine(List.of(flow -> {
            throw new IllegalStateException("rule bug");
        }));
        CallGuardFilter filter = new CallGuardFilter(recorder, new ThreadLocalContextProvider(), broken, List.of(), r -> null);
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(new MockHttpServletRequest("GET", "/x"), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(recorder.openFlows()).isZero();
    }
}
