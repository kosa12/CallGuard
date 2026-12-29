package io.github.kosa12.callguard.core.report;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Frame;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;

class ConsoleReporterTest {

    private static final Frame A = new Frame("p.A", "a", "A.java", 1);
    private static final Frame B = new Frame("p.B", "b", "B.java", 2);
    private static final Frame C = new Frame("p.C", "c", "C.java", 3);

    @Test
    void divergenceNamesWhereThePathsPart() {
        assertThat(ConsoleReporter.divergence(List.of(A), List.of(B))).startsWith("Paths diverge after the entry point");
        assertThat(ConsoleReporter.divergence(List.of(A, B), List.of(A, C))).startsWith("Paths diverge after A.a");
        assertThat(ConsoleReporter.divergence(List.of(A), List.of(new Frame("p.A", "a", "A.java", 7)))).contains("line 1 vs 7");
        assertThat(ConsoleReporter.divergence(List.of(A), List.of(A))).contains("same call path");
    }

    @Test
    void aCustomRuleMayReportFewerThanTwoCalls() {
        Invocation call = new Invocation("i", "f", "GET", "http", "h", 80, "/p", "", "fp", 200, 1, Instant.EPOCH, List.of(A), null);
        for (List<Invocation> calls : List.of(List.<Invocation>of(), List.of(call))) {
            assertThat(ConsoleReporter.format(new Violation("MY1", "title", new FlowSnapshot("f", "GET /x", null, calls, 0),
                    "something", calls, 0, 0, Violation.Confidence.HIGH, "fix it"))).contains("MY1", "fix it");
        }
    }

    @Test
    void printsEveryInvocationWithOrdinalAndTestName() {
        Invocation call = new Invocation("i", "f", "GET", "http", "h", 80, "/p", "", "fp", 200, 1, Instant.EPOCH, List.of(A), null);
        List<Invocation> calls = List.of(call, call, call, call);
        Violation violation = new Violation("HTTP001", "title", new FlowSnapshot("f", "GET /x", "T.test", calls, 0),
                "GET http://h/p", calls, 3, 3, Violation.Confidence.LOW, "reuse");
        List<String> printed = new ArrayList<>();

        new ConsoleReporter(printed::add).report(violation.flow(), List.of(violation));

        assertThat(printed).singleElement().asString().contains("Test: T.test", "First", "Second", "Third", "4th invocation");
    }
}
