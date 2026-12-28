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
    void saysWhenABaselineCannotBeWritten() throws Exception {
        Path blocker = Path.of("target", "not-a-directory-either");
        Files.createDirectories(blocker.getParent());
        Files.writeString(blocker, "a file where a directory should be");
        RunReport.updateBaseline(new ReportCollector(), blocker.resolve("baseline.txt"));
        try {
            assertThatThrownBy(RunReport::writeAll).isInstanceOf(UncheckedIOException.class).hasMessageContaining("could not write");
        } finally {
            var field = RunReport.class.getDeclaredField("BASELINES");
            field.setAccessible(true);
            ((java.util.Map<?, ?>) field.get(null)).clear(); // so that the shutdown hook can write normally
            Files.delete(blocker);
        }
    }

    @Test
    void theSummarySaysHowManyFindingsTheBaselineAccepts() throws Exception {
        var call = new io.github.kosa12.callguard.core.model.Invocation("i", "f", "GET", "http", "svc", 80, "/a", "", "fp", 200, 1,
                java.time.Instant.EPOCH, java.util.List.of(), null);
        var flow = new io.github.kosa12.callguard.core.model.FlowSnapshot("f", "GET /x", null, java.util.List.of(call), 0);
        var collector = new ReportCollector(io.github.kosa12.callguard.core.report.Baseline.of(
                java.util.List.of("HTTP001 | GET /x | GET http://svc/a")));
        collector.report(flow, java.util.List.of(new io.github.kosa12.callguard.core.model.Violation("HTTP001", "t", flow, "r",
                java.util.List.of(call, call), 1, 1, io.github.kosa12.callguard.core.model.Violation.Confidence.HIGH, "r")));
        RunReport.register(collector, null, true);
        var original = System.out;
        var printed = new java.io.ByteArrayOutputStream();
        System.setOut(new java.io.PrintStream(printed));
        try {
            RunReport.printSummary();
        } finally {
            System.setOut(original);
            collector.clear();
        }
        assertThat(printed.toString()).contains("1 of the findings are accepted by the baseline");
    }

    @Test
    void anUpdatedBaselineKeepsFindingsClearedDuringTheRun(@org.junit.jupiter.api.io.TempDir Path dir) throws Exception {
        var collector = new ReportCollector();
        for (String path : java.util.List.of("/a", "/b")) {
            var call = new io.github.kosa12.callguard.core.model.Invocation("i", "f", "GET", "http", "svc", 80, path, "", "fp", 200,
                    1, java.time.Instant.EPOCH, java.util.List.of(), null);
            var flow = new io.github.kosa12.callguard.core.model.FlowSnapshot("f", "GET /x", null, java.util.List.of(call), 0);
            collector.report(flow, java.util.List.of(new io.github.kosa12.callguard.core.model.Violation("HTTP001", "t", flow, "r",
                    java.util.List.of(call, call), 1, 1, io.github.kosa12.callguard.core.model.Violation.Confidence.HIGH, "r")));
            collector.clear();
        }
        Path file = dir.resolve("baseline.txt");
        RunReport.updateBaseline(collector, file);
        RunReport.writeAll();
        assertThat(Files.readAllLines(file)).contains("HTTP001 | GET /x | GET http://svc/a",
                "HTTP001 | GET /x | GET http://svc/b");
        var field = RunReport.class.getDeclaredField("BASELINES");
        field.setAccessible(true);
        ((java.util.Map<?, ?>) field.get(null)).clear(); // the directory is about to be deleted
    }

    @Test
    void theReportIsWrittenEvenWhenItsSourcePagesCannotBe(@org.junit.jupiter.api.io.TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("sources"), "a file where the pages' directory should be");
        Files.writeString(dir.resolve("Shop.java"), "class Shop {}");
        var call = new io.github.kosa12.callguard.core.model.Invocation("i", "f", "GET", "http", "svc", 80, "/a", "", "fp", 200, 1,
                java.time.Instant.EPOCH,
                java.util.List.of(new io.github.kosa12.callguard.core.model.Frame("Shop", "buy", "Shop.java", 1)), null);
        var flow = new io.github.kosa12.callguard.core.model.FlowSnapshot("f", "GET /x", null, java.util.List.of(call), 0);
        var collector = new ReportCollector();
        collector.report(flow, java.util.List.of(new io.github.kosa12.callguard.core.model.Violation("HTTP001", "t", flow, "r",
                java.util.List.of(call, call), 1, 1, io.github.kosa12.callguard.core.model.Violation.Confidence.HIGH, "r")));
        RunReport.registerHtml(collector, dir, java.util.List.of(dir));
        try {
            RunReport.writeAll();
            assertThat(Files.readString(dir.resolve("report.html"))).contains("Shop.buy(Shop.java:1)")
                    .doesNotContain("href=\"sources");
        } finally {
            var field = RunReport.class.getDeclaredField("PAGES");
            field.setAccessible(true);
            ((java.util.Map<?, ?>) field.get(null)).clear(); // the directory is about to be deleted
        }
    }

    @Test
    void warnsWhenNothingWasWatched() {
        assertThat(RunReport.summary(0, 0, 0)).startsWith("WARNING").contains("No incoming requests");
        assertThat(RunReport.summary(3, 0, 0)).startsWith("WARNING").contains("3 business flow(s)", "No outgoing calls");
        assertThat(RunReport.summary(3, 4, 1)).isEqualTo("CallGuard: 3 business flow(s), 4 outgoing HTTP call(s), 1 finding(s).");
    }
}
