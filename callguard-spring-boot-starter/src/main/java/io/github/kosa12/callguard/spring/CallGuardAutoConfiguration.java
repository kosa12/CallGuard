package io.github.kosa12.callguard.spring;

import io.github.kosa12.callguard.spring.agent.ClientInstrumentation;
import io.github.kosa12.callguard.spring.report.ReportCollector;
import io.github.kosa12.callguard.spring.report.RunReport;
import io.github.kosa12.callguard.spring.test.CurrentTest;
import io.github.kosa12.callguard.spring.web.CallGuardFilter;
import io.github.kosa12.callguard.spring.web.CallGuardInterceptor;
import io.github.kosa12.callguard.spring.web.HttpCallRecorder;
import io.github.kosa12.callguard.core.report.Baseline;
import io.github.kosa12.callguard.core.report.ConsoleReporter;
import io.github.kosa12.callguard.core.report.SourcePages;
import io.github.kosa12.callguard.core.fingerprint.DefaultFingerprintStrategy;
import io.github.kosa12.callguard.core.detection.DetectionEngine;
import io.github.kosa12.callguard.core.fingerprint.FingerprintStrategy;
import io.github.kosa12.callguard.core.record.FlowRecorder;
import io.github.kosa12.callguard.core.detection.Http001Rule;
import io.github.kosa12.callguard.core.report.Reporter;
import io.github.kosa12.callguard.core.record.StackCapture;
import io.github.kosa12.callguard.core.context.ThreadLocalContextProvider;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apache.commons.logging.LogFactory;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.restclient.RestClientCustomizer;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.web.client.RestClient;

@AutoConfiguration
@EnableConfigurationProperties(CallGuardProperties.class)
@Conditional(CallGuardAutoConfiguration.SwitchedOn.class)
public class CallGuardAutoConfiguration {

    private static final Log log = LogFactory.getLog(CallGuardAutoConfiguration.class);

    /** Binds the values as the properties do: YAML reads a bare {@code OFF} as false, which only binding turns back into OFF. */
    static class SwitchedOn implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            Binder binder = Binder.get(context.getEnvironment());
            return binder.bind("callguard.enabled", Boolean.class).orElse(true)
                    && binder.bind("callguard.http.enabled", Boolean.class).orElse(true)
                    && binder.bind("callguard.mode", CallGuardProperties.Mode.class).orElse(CallGuardProperties.Mode.WARN)
                    != CallGuardProperties.Mode.OFF;
        }
    }

    static class AgentSwitchedOn implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return Binder.get(context.getEnvironment()).bind("callguard.http.instrument-clients", Boolean.class).orElse(true);
        }
    }

    private static Baseline readBaseline(CallGuardProperties.BaselineFile settings) {
        var file = java.nio.file.Path.of(settings.getFile());
        try {
            return Baseline.of(java.nio.file.Files.readAllLines(file));
        } catch (java.io.IOException e) {
            if (!settings.isUpdate()) { // when updating, a missing file is simply about to be created
                log.warn("CallGuard cannot read the baseline " + file.toAbsolutePath() + "; no finding is accepted", e);
            }
            return Baseline.of(List.of());
        }
    }

    @Bean
    @ConditionalOnMissingBean
    FlowRecorder callGuardFlowRecorder(CallGuardProperties p) {
        return new FlowRecorder(p.getHttp().getMaxInvocationsPerFlow());
    }

    @Bean
    @ConditionalOnMissingBean
    ThreadLocalContextProvider callGuardContextProvider() {
        return new ThreadLocalContextProvider();
    }

    @Bean
    @ConditionalOnMissingBean
    FingerprintStrategy callGuardFingerprintStrategy(CallGuardProperties p) {
        Set<String> headers = new HashSet<>(DefaultFingerprintStrategy.DEFAULT_HEADERS);
        headers.addAll(p.getHttp().getFingerprintHeaders());
        return new DefaultFingerprintStrategy(headers, Set.copyOf(p.getHttp().getIgnoredQueryParams()));
    }

    @Bean
    @ConditionalOnMissingBean
    StackCapture callGuardStackCapture(CallGuardProperties p, BeanFactory beanFactory) {
        List<String> packages = !p.getBasePackages().isEmpty() ? p.getBasePackages()
                : AutoConfigurationPackages.has(beanFactory) ? AutoConfigurationPackages.get(beanFactory) : List.of();
        return new StackCapture(packages);
    }

    @Bean
    @ConditionalOnMissingBean
    ReportCollector callGuardReportCollector(CallGuardProperties p) {
        var baseline = p.getBaseline();
        boolean configured = baseline.getFile() != null && !baseline.getFile().isBlank();
        ReportCollector collector = new ReportCollector(configured ? readBaseline(baseline) : Baseline.of(List.of()));
        if (baseline.isUpdate()) {
            if (configured) {
                RunReport.updateBaseline(collector, java.nio.file.Path.of(baseline.getFile()));
            } else {
                log.warn("callguard.baseline.update is set but callguard.baseline.file is not; no baseline is written");
            }
        }
        var reporting = p.getReporting();
        RunReport.register(collector, reporting.isJson() ? java.nio.file.Path.of(reporting.getOutputDirectory()) : null,
                reporting.isConsole());
        if (reporting.isHtml()) {
            RunReport.registerHtml(collector, java.nio.file.Path.of(reporting.getOutputDirectory()), sourceDirectories(reporting));
        }
        return collector;
    }

    /** Configured directories come first, so that they win over the conventional ones. */
    private static List<java.nio.file.Path> sourceDirectories(CallGuardProperties.Reporting reporting) {
        if (!reporting.isSources()) {
            return List.of();
        }
        return java.util.stream.Stream.concat(reporting.getSourceDirectories().stream().map(java.nio.file.Path::of),
                SourcePages.conventionalDirectories(java.nio.file.Path.of("")).stream()).toList();
    }

    @Bean
    @ConditionalOnMissingBean
    DetectionEngine callGuardDetectionEngine(CallGuardProperties p) {
        var h = p.getHttp();
        return new DetectionEngine(List.of(new Http001Rule(Set.copyOf(h.getMethods()), h.getMaxOccurrences(),
                h.isIgnoreFailedRequests(), p.getExclude().getPaths(), h.getWriteInvalidates(), h.getReadOnlyPaths())));
    }

    @Bean
    HttpCallRecorder callGuardHttpCallRecorder(ThreadLocalContextProvider ctx, FlowRecorder recorder, FingerprintStrategy fp,
                                               StackCapture stacks) {
        return new HttpCallRecorder(ctx, recorder, fp, stacks);
    }

    @Bean
    CallGuardInterceptor callGuardInterceptor(HttpCallRecorder calls) {
        return new CallGuardInterceptor(calls);
    }

    /** Watches clients however they are created, by rewriting them with a Java agent. */
    @Bean
    @Conditional(AgentSwitchedOn.class)
    ClientInstrumentation callGuardClientInstrumentation(HttpCallRecorder calls) {
        return ClientInstrumentation.start(calls);
    }

    // Only clients built from Spring's builders are instrumented; `new RestTemplate()` / `RestClient.create()` are not.
    // Nested and conditional by name: an application without spring-boot-restclient must still start.
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.boot.restclient.RestClientCustomizer")
    static class RestClientConfiguration {

        @Bean
        RestClientCustomizer callGuardRestClientCustomizer(CallGuardInterceptor i) {
            return (RestClient.Builder b) -> b.requestInterceptors(list -> addOnce(list, i));
        }
    }

    // RestTemplate is deprecated for removal (Spring 7.1) but still widely used. Kept apart from RestClient so that
    // a Spring version without it simply skips this class.
    @SuppressWarnings("removal")
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = {"org.springframework.boot.restclient.RestTemplateCustomizer",
            "org.springframework.web.client.RestTemplate"})
    static class RestTemplateConfiguration {

        @Bean
        org.springframework.boot.restclient.RestTemplateCustomizer callGuardRestTemplateCustomizer(CallGuardInterceptor i) {
            return (org.springframework.web.client.RestTemplate rt) -> addOnce(rt.getInterceptors(), i);
        }
    }

    // Clients declared as beans without a builder (`new RestTemplate()`, `RestClient.create()`) are instrumented here.
    // Static and lazy, so registering the post-processor does not create other beans early.
    @SuppressWarnings("removal")
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.web.client.RestTemplate")
    static class RestTemplateBeanConfiguration {

        @Bean
        static BeanPostProcessor callGuardRestTemplateBeans(ObjectProvider<CallGuardInterceptor> interceptor) {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (bean instanceof org.springframework.web.client.RestTemplate template) {
                        addOnce(template.getInterceptors(), interceptor.getObject());
                    }
                    return bean;
                }
            };
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.web.client.RestClient")
    static class RestClientBeanConfiguration {

        @Bean
        static BeanPostProcessor callGuardRestClientBeans(ObjectProvider<CallGuardInterceptor> interceptor) {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    return bean instanceof RestClient client ? instrument(client, name, interceptor.getObject()) : bean;
                }
            };
        }

        /** A RestClient is immutable, so an uninstrumented one is replaced by a copy that keeps its configuration. */
        private static RestClient instrument(RestClient client, String name, CallGuardInterceptor interceptor) {
            try {
                boolean[] added = new boolean[1];
                RestClient.Builder copy = client.mutate().requestInterceptors(list -> added[0] = addOnce(list, interceptor));
                return added[0] ? copy.build() : client;
            } catch (RuntimeException e) {
                LogFactory.getLog(CallGuardAutoConfiguration.class)
                        .warn("CallGuard cannot watch the RestClient bean '" + name + "'; it is left unchanged", e);
                return client;
            }
        }
    }

    private static boolean addOnce(List<ClientHttpRequestInterceptor> list, CallGuardInterceptor i) {
        if (list.stream().anyMatch(x -> x instanceof CallGuardInterceptor)) {
            return false;
        }
        return list.add(i);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(name = "jakarta.servlet.Filter")
    static class ServletConfiguration {

        @Bean
        @ConditionalOnMissingBean
        Reporter callGuardConsoleReporter(CallGuardProperties p) {
            return p.getReporting().isConsole() ? new ConsoleReporter(System.out::println) : (flow, violations) -> { };
        }

        @Bean
        CallGuardFilter callGuardFilter(FlowRecorder recorder, ThreadLocalContextProvider ctx, DetectionEngine engine,
                                        List<Reporter> reporters, ApplicationContext context) {
            return new CallGuardFilter(recorder, ctx, engine, reporters,
                    request -> CurrentTest.resolve(request.getHeader(CurrentTest.HEADER), context)); // includes ReportCollector, which is a Reporter bean
        }
    }
}
