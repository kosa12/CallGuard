package io.github.kosa12.callguard.core.report;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class JsonReportTest {

    private Violation violation(String entry, String test, String request) {
        Instant t = Instant.parse("2026-01-01T00:00:00Z");
        List<Invocation> calls = List.of(
                new Invocation("a", "f", "GET", "http", "h", 80, "/x", "", "fp", 200, 10, t, List.of(new Frame("p.A", "m", "A.java", 1)), null),
                new Invocation("b", "f", "GET", "http", "h", 80, "/x", "", "fp", 200, 7, t.plusSeconds(1), List.of(new Frame("p.B", "m", "B.java", 2)), null));
        FlowSnapshot flow = new FlowSnapshot("f", entry, test, calls, 0);
        return new Violation("HTTP001", "t \"quoted\"", flow, request, calls, 1, 7, Violation.Confidence.HIGH, "r");
    }

    @Test
    void summarizesAndIsDeterministic() {
        Violation a = violation("POST /orders", "T.a", "GET http://h/x");
        Violation b = violation("GET /cart", "T.b", "GET http://h/y");
        String json = JsonReport.render(5, 12, List.of(a, b));
        assertThat(json).isEqualTo(JsonReport.render(5, 12, List.of(b, a)));
        assertThat(json).contains("\"executionFlows\": 5", "\"outgoingHttpCalls\": 12", "\"duplicateRequestGroups\": 2",
                "\"potentiallyRedundantInvocations\": 2", "\"cumulativeRedundantDurationMs\": 14",
                "\"POST /orders\": 1", "\"HTTP001\": 2", "t \\\"quoted\\\"", "\"A.m(A.java:1)\"");
        assertThat(json.indexOf("T.a")).isLessThan(json.indexOf("T.b"));
    }

    @Test
    void escapesEverythingJsonRequires() {
        Violation v = violation("GET /\\ \n \r \t \u0001", "T", "GET http://h/x");
        assertThat(JsonReport.render(1, 2, List.of(v))).contains("GET /\\\\ \\n \\r \\t \\u0001");
    }

    @Test
    void findingsThatTieAreOrderedByRequest() {
        Violation first = violation("GET /x", "T", "GET http://h/a");
        Violation second = violation("GET /x", "T", "GET http://h/b");
        String json = JsonReport.render(1, 4, List.of(second, first, first));
        assertThat(json.indexOf("http://h/a")).isLessThan(json.indexOf("http://h/b"));
    }

    @Test
    void customFindingsWithoutCallsCanTie() {
        Violation v = new Violation("MY1", "t", new FlowSnapshot("f", "GET /x", "T", List.of(), 0), "something", List.of(), 0, 0,
                Violation.Confidence.HIGH, "r");
        assertThat(JsonReport.render(1, 0, List.of(v, v))).contains("\"MY1\": 2");
    }

    @Test
    void emptyRunIsValid() {
        assertThat(JsonReport.render(0, 0, List.of())).contains("\"violations\": []", "\"violationsByRule\": {}");
    }
}
