package io.github.kosa12.callguard.core.detection;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class Http001RuleTest {

    private final Http001Rule rule = new Http001Rule(Set.of("GET", "HEAD"), 1, true, List.of("/actuator/**"));
    private final Instant t0 = Instant.parse("2026-01-01T00:00:00Z");
    private int n;

    private Invocation call(String method, String path, int status, int site) {
        Instant start = t0.plusSeconds(n++);
        return new Invocation("i" + n, "f", method, "http", "customer", 80, path, "", method + path, status, 5, start,
                List.of(new Frame("a.Svc", "m", "Svc.java", site)), null);
    }

    private List<Violation> run(Invocation... calls) {
        return rule.evaluate(new FlowSnapshot("f", "POST /orders", null, List.of(calls), 0));
    }

    @Test
    void flagsRepeatedGet() {
        List<Violation> v = run(call("GET", "/c/42", 200, 1), call("GET", "/c/42", 200, 2));
        assertThat(v).singleElement().satisfies(x -> {
            assertThat(x.redundantCalls()).isEqualTo(1);
            assertThat(x.confidence()).isEqualTo(Violation.Confidence.HIGH);
        });
    }

    @Test
    void ignoresDifferentResourcesFailuresExclusionsAndWrites() {
        assertThat(run(call("GET", "/c/1", 200, 1), call("GET", "/c/2", 200, 1))).isEmpty();
        assertThat(run(call("GET", "/c/1", 503, 1), call("GET", "/c/1", 200, 1))).isEmpty();
        assertThat(run(call("GET", "/actuator/health", 200, 1), call("GET", "/actuator/health", 200, 1))).isEmpty();
        assertThat(run(call("GET", "/c/1", 200, 1), call("PUT", "/c/1", 200, 1), call("GET", "/c/1", 200, 2))).isEmpty();
    }

    @Test
    void sameCallSiteRepeatedIsLowConfidence() {
        List<Violation> v = run(call("GET", "/job", 200, 1), call("GET", "/job", 200, 1), call("GET", "/job", 200, 1));
        assertThat(v).singleElement().satisfies(x -> {
            assertThat(x.redundantCalls()).isEqualTo(2);
            assertThat(x.confidence()).isEqualTo(Violation.Confidence.LOW);
        });
    }

    @Test
    void globStarDoesNotCrossSlash() {
        assertThat(Http001Rule.glob("/a/*").matcher("/a/b/c").matches()).isFalse();
        assertThat(Http001Rule.glob("/a/**").matcher("/a/b/c").matches()).isTrue();
    }
}
