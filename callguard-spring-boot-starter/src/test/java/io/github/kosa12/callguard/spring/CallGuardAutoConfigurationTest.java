package io.github.kosa12.callguard.spring;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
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

    @Test
    void explicitPackagesAndSilencedReportingAreHonoured() {
        new WebApplicationContextRunner().withConfiguration(AutoConfigurations.of(CallGuardAutoConfiguration.class))
                .withPropertyValues("callguard.base-packages=a.b", "callguard.reporting.json=false",
                        "callguard.reporting.console=false")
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
