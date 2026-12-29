package io.github.kosa12.callguard.spring;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.core.io.ByteArrayResource;
import io.github.kosa12.callguard.core.model.Violation;
import io.github.kosa12.callguard.core.record.StackCapture;
import io.github.kosa12.callguard.core.report.ConsoleReporter;
import io.github.kosa12.callguard.core.report.Reporter;

class CallGuardAutoConfigurationTest {

    @Test
    void everyPropertyBinds() {
        Map<String, String> source = new HashMap<>();
        source.put("callguard.enabled", "false");
        source.put("callguard.mode", "FAIL");
        source.put("callguard.fail-on-confidence", "HIGH");
        source.put("callguard.base-packages", "a.b");
        source.put("callguard.http.enabled", "false");
        source.put("callguard.http.methods", "GET");
        source.put("callguard.http.instrument-clients", "false");
        source.put("callguard.http.max-occurrences", "3");
        source.put("callguard.http.ignore-failed-requests", "false");
        source.put("callguard.http.fingerprint-headers", "X-A");
        source.put("callguard.http.ignored-query-params", "ts");
        source.put("callguard.http.max-invocations-per-flow", "5");
        source.put("callguard.http.write-invalidates", "resource");
        source.put("callguard.http.read-only-paths", "/search");
        source.put("callguard.reporting.sources", "false");
        source.put("callguard.reporting.source-directories", "gen/java");
        source.put("callguard.exclude.paths", "/x");
        source.put("callguard.reporting.console", "false");
        source.put("callguard.reporting.json", "false");
        source.put("callguard.reporting.output-directory", "out");

        CallGuardProperties p = new Binder(new MapConfigurationPropertySource(source))
                .bind("callguard", CallGuardProperties.class).get();

        assertThat(p.isEnabled()).isFalse();
        assertThat(p.getMode()).isEqualTo(CallGuardProperties.Mode.FAIL);
        assertThat(p.getFailOnConfidence()).isEqualTo(Violation.Confidence.HIGH);
        assertThat(p.getBasePackages()).containsExactly("a.b");
        assertThat(p.getHttp().isEnabled()).isFalse();
        assertThat(p.getHttp().getMethods()).containsExactly("GET");
        assertThat(p.getHttp().isInstrumentClients()).isFalse();
        assertThat(p.getHttp().getWriteInvalidates())
                .isEqualTo(io.github.kosa12.callguard.core.detection.Http001Rule.WriteScope.RESOURCE);
        assertThat(p.getHttp().getReadOnlyPaths()).containsExactly("/search");
        assertThat(p.getReporting().isSources()).isFalse();
        assertThat(p.getReporting().getSourceDirectories()).containsExactly("gen/java");
        assertThat(p.getHttp().getMaxOccurrences()).isEqualTo(3);
        assertThat(p.getHttp().isIgnoreFailedRequests()).isFalse();
        assertThat(p.getHttp().getFingerprintHeaders()).containsExactly("X-A");
        assertThat(p.getHttp().getIgnoredQueryParams()).containsExactly("ts");
        assertThat(p.getHttp().getMaxInvocationsPerFlow()).isEqualTo(5);
        assertThat(p.getExclude().getPaths()).containsExactly("/x");
        assertThat(p.getReporting().isConsole()).isFalse();
        assertThat(p.getReporting().isJson()).isFalse();
        assertThat(p.getReporting().getOutputDirectory()).isEqualTo("out");
    }

    private static void withReportCollector(java.util.function.Consumer<io.github.kosa12.callguard.spring.report.ReportCollector> check,
                                            String... properties) {
        new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(CallGuardAutoConfiguration.class))
                .withPropertyValues("callguard.http.instrument-clients=false", "callguard.reporting.json=false")
                .withPropertyValues(properties)
                .run(context -> check.accept(context.getBean(io.github.kosa12.callguard.spring.report.ReportCollector.class)));
    }

    @Test
    void theBaselineIsOptInAndAMissingFileAcceptsNothing(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        var call = new io.github.kosa12.callguard.core.model.Invocation("i", "f", "GET", "http", "svc", 80, "/a", "", "fp", 200, 1,
                java.time.Instant.EPOCH, java.util.List.of(), null);
        var finding = new io.github.kosa12.callguard.core.model.Violation("HTTP001", "t",
                new io.github.kosa12.callguard.core.model.FlowSnapshot("f", "GET /x", null, java.util.List.of(call), 0), "r",
                java.util.List.of(call, call), 1, 1, io.github.kosa12.callguard.core.model.Violation.Confidence.HIGH, "r");
        var file = dir.resolve("baseline.txt");
        java.nio.file.Files.writeString(file, "HTTP001 | GET /x | GET http://svc/a\n");

        withReportCollector(c -> assertThat(c.isAccepted(finding)).isFalse());
        withReportCollector(c -> assertThat(c.isAccepted(finding)).isFalse(), "callguard.baseline.file= ");
        withReportCollector(c -> assertThat(c.isAccepted(finding)).isTrue(), "callguard.baseline.file=" + file);
        withReportCollector(c -> assertThat(c.isAccepted(finding)).isFalse(), "callguard.baseline.file=" + dir.resolve("typo"));
        // nothing to write to: warned about, not fatal
        withReportCollector(c -> assertThat(c.isAccepted(finding)).isFalse(), "callguard.baseline.update=true");
    }

    @ParameterizedTest
    @CsvSource({"mode: OFF,false", "mode: 'off',false", "mode: WARN,true", "enabled: off,false", "enabled: \"no\",false",
            "enabled: true,true", "http.enabled: \"off\",false", "base-packages: a.b,true"})
    void theOffSwitchesWorkHoweverYamlSpellsThem(String yaml, boolean on) throws Exception {
        var source = new YamlPropertySourceLoader().load("test", new ByteArrayResource(("callguard." + yaml).getBytes())).getFirst();
        new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(CallGuardAutoConfiguration.class))
                .withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(source))
                .withPropertyValues("callguard.http.instrument-clients=false", "callguard.reporting.json=false",
                        "callguard.reporting.html=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.containsBean("callGuardFilter")).isEqualTo(on);
                });
    }

    @ParameterizedTest
    @CsvSource({"false,false", "off,false", "no,false", "true,true", "on,true"})
    void theAgentCanBeSwitchedOffInEverySpelling(String value, boolean on) {
        new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(CallGuardAutoConfiguration.class))
                .withPropertyValues("callguard.http.instrument-clients=" + value, "callguard.reporting.json=false",
                        "callguard.reporting.html=false")
                .run(context -> assertThat(context.containsBean("callGuardClientInstrumentation")).isEqualTo(on));
    }

    @Test
    void theReportCanBeWrittenWithoutSourcesOrWithExtraOnes() {
        withReportCollector(c -> assertThat(c.violations()).isEmpty(), "callguard.reporting.sources=false");
        withReportCollector(c -> assertThat(c.violations()).isEmpty(), "callguard.reporting.source-directories=gen/java");
    }

    @Test
    void explicitPackagesAndSilencedReportingAreHonoured() {
        new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(CallGuardAutoConfiguration.class))
                .withPropertyValues("callguard.base-packages=a.b", "callguard.reporting.json=false",
                        "callguard.reporting.console=false", "callguard.reporting.html=false")
                .run(context -> {
                    Reporter console = context.getBean("callGuardConsoleReporter", Reporter.class);
                    assertThat(console).isNotInstanceOf(ConsoleReporter.class);
                    console.report(null, List.of()); // the silent reporter accepts anything
                    assertThat(context).hasSingleBean(StackCapture.class);
                });
    }

    @Test
    void stackCaptureWorksWithoutAnApplicationPackage() {
        new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(CallGuardAutoConfiguration.class))
                .withPropertyValues("callguard.reporting.json=false")
                .run(context -> assertThat(context).hasSingleBean(ConsoleReporter.class));
    }
}
