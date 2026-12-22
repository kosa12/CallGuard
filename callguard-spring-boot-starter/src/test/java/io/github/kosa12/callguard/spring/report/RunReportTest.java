package io.github.kosa12.callguard.spring.report;

import static org.assertj.core.api.Assertions.assertThat;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class RunReportTest {

    @Test
    void writesOnlyWhereAskedAndSaysWhenItCannot() throws Exception {
        RunReport.register(new ReportCollector(), null, false);
        Path blocker = Path.of("target", "not-a-directory");
        Files.createDirectories(blocker.getParent());
        Files.writeString(blocker, "a file where a directory should be");
        RunReport.register(new ReportCollector(), blocker, true);
        try {
            assertThatThrownBy(RunReport::writeAll).isInstanceOf(UncheckedIOException.class).hasMessageContaining("could not write");
        } finally {
            Files.delete(blocker); // so that the shutdown hook can write normally
        }
    }

    @Test
    void printsNoSummaryWhenNobodyAskedForOne() throws Exception {
        var field = RunReport.class.getDeclaredField("SUMMARIZED");
        field.setAccessible(true);
        ((java.util.List<?>) field.get(null)).clear();
        var original = System.out;
        var printed = new java.io.ByteArrayOutputStream();
        System.setOut(new java.io.PrintStream(printed));
        try {
            RunReport.printSummary();
        } finally {
            System.setOut(original);
        }
        assertThat(printed.toString()).isEmpty();
    }

    @Test
    void warnsWhenNothingWasWatched() {
        assertThat(RunReport.summary(0, 0, 0)).startsWith("WARNING").contains("No incoming requests");
        assertThat(RunReport.summary(3, 0, 0)).startsWith("WARNING").contains("3 business flow(s)", "No outgoing calls");
        assertThat(RunReport.summary(3, 4, 1)).isEqualTo("CallGuard: 3 business flow(s), 4 outgoing HTTP call(s), 1 finding(s).");
    }
}
