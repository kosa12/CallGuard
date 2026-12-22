package io.github.kosa12.callguard.spring.report;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RunReportTest {

    @Test
    void warnsWhenNothingWasWatched() {
        assertThat(RunReport.summary(0, 0, 0)).startsWith("WARNING").contains("No incoming requests");
        assertThat(RunReport.summary(3, 0, 0)).startsWith("WARNING").contains("3 business flow(s)", "No outgoing calls");
        assertThat(RunReport.summary(3, 4, 1)).isEqualTo("CallGuard: 3 business flow(s), 4 outgoing HTTP call(s), 1 finding(s).");
    }
}
