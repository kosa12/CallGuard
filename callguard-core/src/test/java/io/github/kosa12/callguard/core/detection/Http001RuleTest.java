package io.github.kosa12.callguard.core.detection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
    void onlyReadsCanBeCheckedForRepetition() {
        new Http001Rule(Set.of("get", "HEAD", "OPTIONS"), 1, true, List.of());
        assertThatThrownBy(() -> new Http001Rule(Set.of("GET", "POST"), 1, true, List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("callguard.http.methods", "POST");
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
    void writesElsewhereAndUnwatchedMethodsDoNotBreakOrJoinGroups() {
        Invocation write = new Invocation("w", "f", "POST", "http", "other", 80, "/x", "", "w", 200, 1, t0.plusMillis(1500),
                List.of(), null);
        assertThat(run(call("GET", "/a", 200, 1), call("OPTIONS", "/a", 200, 1), write, call("GET", "/a", 200, 2))).hasSize(1);
        assertThat(run(call("HEAD", "/h", 200, 1), call("HEAD", "/h", 200, 2))).hasSize(1);
        assertThat(run(call("OPTIONS", "/o", 200, 1), call("OPTIONS", "/o", 200, 2))).isEmpty();
    }

    private int findings(Http001Rule.WriteScope scope, List<String> readOnly, String readPath, String writePath) {
        var configured = new Http001Rule(Set.of("GET"), 1, true, List.of(), scope, readOnly);
        return configured.evaluate(new FlowSnapshot("f", "GET /", null, List.of(call("GET", readPath, 200, 1),
                call("POST", writePath, 200, 2), call("GET", readPath, 200, 3)), 0)).size();
    }

    @ParameterizedTest
    @CsvSource({
            "/customers/42,         /customers/42,         0",
            "/customers/42/address, /customers/42,         0",
            "/customers/42,         /customers/42/address, 0",
            "/customers/42,         /customers/,           0",
            "/customers/42,         /,                     0",
            "/customers/42,         /customers/4,          1",
            "/customers/42,         /audit-log,            1",
    })
    void aResourceScopedWriteOnlyReachesItsOwnBranch(String read, String write, int expected) {
        assertThat(findings(Http001Rule.WriteScope.RESOURCE, List.of(), read, write)).isEqualTo(expected);
    }

    @Test
    void theOtherScopesAndReadOnlyPaths() {
        assertThat(findings(Http001Rule.WriteScope.HOST, List.of(), "/customers/42", "/audit-log")).isZero();
        assertThat(findings(Http001Rule.WriteScope.NONE, List.of(), "/customers/42", "/customers/42")).isOne();
        assertThat(findings(Http001Rule.WriteScope.HOST, List.of("/search/**"), "/customers/42", "/search/x")).isOne();
    }

    @Test
    void overlappingCallsAreMediumConfidence() {
        Invocation a = new Invocation("a", "f", "GET", "http", "h", 80, "/a", "", "fp", 200, 100, t0, List.of(), null);
        Invocation b = new Invocation("b", "f", "GET", "http", "h", 80, "/a", "", "fp", 200, 100, t0.plusMillis(10), List.of(), null);
        assertThat(run(a, b)).singleElement().extracting(Violation::confidence).isEqualTo(Violation.Confidence.MEDIUM);
    }

    @Test
    void failuresCountWhenConfiguredTo() {
        Http001Rule strict = new Http001Rule(Set.of("GET"), 1, false, List.of());
        assertThat(strict.evaluate(new FlowSnapshot("f", "GET /", null,
                List.of(call("GET", "/a", 500, 1), call("GET", "/a", 500, 2)), 0))).hasSize(1);
    }

    @Test
    void globSupportsSingleCharacterAndTrailingStar() {
        assertThat(Http001Rule.glob("/a?").matcher("/ab").matches()).isTrue();
        assertThat(Http001Rule.glob("/a?").matcher("/a/").matches()).isFalse();
        assertThat(Http001Rule.glob("/a*").matcher("/abc").matches()).isTrue();
        assertThat(Http001Rule.glob("/a*c").matcher("/abbc").matches()).isTrue();
    }

    @Test
    void twoCallsFromOneSiteAreStillHighConfidence() {
        assertThat(run(call("GET", "/a", 200, 1), call("GET", "/a", 200, 1)))
                .singleElement().extracting(Violation::confidence).isEqualTo(Violation.Confidence.HIGH);
    }

    @Test
    void globStarDoesNotCrossSlash() {
        assertThat(Http001Rule.glob("/a/*").matcher("/a/b/c").matches()).isFalse();
        assertThat(Http001Rule.glob("/a/**").matcher("/a/b/c").matches()).isTrue();
    }
}
