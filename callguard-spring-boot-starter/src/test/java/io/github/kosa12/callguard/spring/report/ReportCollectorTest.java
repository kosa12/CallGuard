package io.github.kosa12.callguard.spring.report;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import io.github.kosa12.callguard.core.model.FlowSnapshot;
import io.github.kosa12.callguard.core.model.Violation;

@ExtendWith(OutputCaptureExtension.class)
class ReportCollectorTest {

    private static Violation violation(String testName) {
        return new Violation("HTTP001", "t", new FlowSnapshot("f", "GET /", testName, List.of(), 0), "r", List.of(), 1, 1,
                Violation.Confidence.HIGH, "r");
    }

    @Test
    void eachViolationIsClaimedOnceByItsOwnTest() {
        ReportCollector collector = new ReportCollector();
        collector.report(violation(null).flow(), List.of(violation("T.a"), violation(null)));

        assertThat(collector.claim("T.b", false)).isEmpty();
        assertThat(collector.claim("T.a", false)).hasSize(1);
        assertThat(collector.claim("T.a", true)).hasSize(1);
        assertThat(collector.claim("T.a", true)).isEmpty();
    }

    @Test
    void memoryIsBoundedAndReachingTheLimitIsSaidOnce(CapturedOutput output) {
        ReportCollector collector = new ReportCollector();
        collector.report(violation(null).flow(), Collections.nCopies(10_001, violation(null)));
        assertThat(collector.violations()).hasSize(10_000);

        var flow = violation(null).flow();
        collector.report(flow, java.util.stream.IntStream.range(0, 10_001)
                .mapToObj(i -> new io.github.kosa12.callguard.core.model.Violation("R", "t", flow, "finding-" + (char) ('a' + i % 26)
                        + i, java.util.List.of(), 0, 0, io.github.kosa12.callguard.core.model.Violation.Confidence.LOW, "r"))
                .toList());
        assertThat(collector.distinctFindings()).hasSize(10_000);
        assertThat(output).containsOnlyOnce("no more than 10000 findings");
    }
}
