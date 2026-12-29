package com.example.shop.scenarios;

import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.example.shop.support.Downstream;
import com.example.shop.support.ShopTestSupport;
import io.github.kosa12.callguard.core.model.Violation;
import io.github.kosa12.callguard.core.model.Violation.Confidence;
import io.github.kosa12.callguard.spring.web.CallGuardInterceptor;
import io.github.kosa12.callguard.spring.report.RunReport;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.restclient.RestTemplateCustomizer;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.client.HttpServerErrorException;

/** Detection accuracy against real HTTP: every scenario makes actual calls to WireMock over a real server port. */
@SuppressWarnings("removal")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ScenarioTest extends ShopTestSupport {

    @Autowired ScenarioController scenarios;
    @Autowired ObjectProvider<RestTemplateCustomizer> templateCustomizers;

    private Violation onlyViolation() {
        assertThat(collector.violations()).hasSize(1);
        return collector.violations().get(0);
    }

    // 1
    @Test
    void identicalGetsFromTheSameMethodAreFlagged() {
        call("/scenario/same-method");
        awaitFlows(1);
        Violation v = onlyViolation();
        assertThat(v.invocations()).hasSize(2);
        assertThat(v.confidence()).isEqualTo(Confidence.HIGH);
        assertThat(v.invocations().get(0).stack().getLast().method()).isEqualTo("get");
    }

    // 4
    @Test
    void differentResourceIdsAreNotDuplicates() {
        call("/scenario/ids");
        awaitFlows(1);
        assertThat(collector.violations()).isEmpty();
    }

    // 5
    @Test
    void differentQueryParametersAreNotDuplicates() {
        call("/scenario/queries");
        awaitFlows(1);
        assertThat(collector.violations()).isEmpty();
    }

    // 6
    @Test
    void differentTenantsAndCredentialsAreNotDuplicatesAndSecretsNeverReachTheReport() throws Exception {
        call("/scenario/tenants");
        call("/scenario/auth");
        awaitFlows(2);
        assertThat(collector.violations()).isEmpty();

        RunReport.writeAll();
        assertThat(Files.readString(Path.of("target/callguard/report.json"))).doesNotContain("secret-token");
    }

    // 7
    @Test
    void failedRequestFollowedByRetryIsNotFlagged() {
        call("/scenario/retry");
        awaitFlows(1);
        Downstream.SERVER.verify(2, getRequestedFor(urlPathEqualTo("/flaky")));
        assertThat(collector.calls()).isEqualTo(2);
        assertThat(collector.violations()).isEmpty();
    }

    // 8
    @Test
    void pollingIsReportedButOnlyWithLowConfidence() {
        call("/scenario/polling");
        awaitFlows(1);
        Violation v = onlyViolation();
        assertThat(v.invocations()).hasSize(3);
        assertThat(v.redundantCalls()).isEqualTo(2);
        assertThat(v.confidence()).isEqualTo(Confidence.LOW);
    }

    // 9
    @Test
    void getPutGetIsNotFlagged() {
        call("/scenario/write-between");
        awaitFlows(1);
        assertThat(collector.calls()).isEqualTo(3);
        assertThat(collector.violations()).isEmpty();
    }

    // 10 + 21
    @Test
    void independentRequestsInOneTestNeverShareState() {
        for (int i = 0; i < 3; i++) {
            call("/scenario/single"); // same call each time, but each request is its own flow
        }
        awaitFlows(3);
        assertThat(collector.violations()).isEmpty();

        call("/scenario/same-method");
        call("/scenario/same-method");
        awaitFlows(5);
        assertThat(collector.violations()).hasSize(2).allSatisfy(v -> assertThat(v.invocations()).hasSize(2));
        assertThat(collector.violations().stream().map(v -> v.flow().id()).distinct()).hasSize(2);
        assertThat(recorder.openFlows()).isZero();
    }

    // 11
    @Test
    void parallelIncomingRequestsAreIsolated() {
        int n = 12;
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<CompletableFuture<String>> calls = IntStream.range(0, n)
                    .mapToObj(i -> CompletableFuture.supplyAsync(() -> call(i % 2 == 0 ? "/scenario/same-method" : "/scenario/single"), pool))
                    .toList();
            calls.forEach(CompletableFuture::join);
        } finally {
            pool.shutdown();
        }
        awaitFlows(n);
        // even requests contain a duplicate, odd ones do not; nothing may bleed between flows
        assertThat(collector.violations()).hasSize(n / 2).allSatisfy(v -> {
            assertThat(v.flow().entryPoint()).isEqualTo("GET /scenario/same-method");
            assertThat(v.invocations()).hasSize(2);
            assertThat(v.invocations()).allSatisfy(i -> assertThat(i.flowId()).isEqualTo(v.flow().id()));
        });
        assertThat(collector.calls()).isEqualTo(n / 2 * 2 + n / 2);
    }

    // 12
    @Test
    void exceptionInBusinessLogicStillReportsAndCleansUp() {
        assertThatThrownBy(() -> call("/scenario/fail-after-duplicate")).isInstanceOf(HttpServerErrorException.class);
        awaitFlows(1);
        assertThat(onlyViolation().flow().entryPoint()).isEqualTo("GET /scenario/fail-after-duplicate");
        assertThat(recorder.openFlows()).isZero();

        call("/scenario/single"); // the same server thread must start clean
        awaitFlows(2);
        assertThat(collector.violations()).hasSize(1);
    }

    // 13
    @Test
    void existingInterceptorsKeepWorkingAndCallGuardIsRegisteredOnce() {
        call("/scenario/custom-interceptor");
        awaitFlows(1);
        assertThat(onlyViolation().invocations()).hasSize(2);
        Downstream.SERVER.verify(2, getRequestedFor(urlEqualTo("/customers/42")).withHeader("X-Custom", equalTo("yes")));

        // 22: applying the customizers again must not add a second interceptor
        templateCustomizers.forEach(c -> c.customize(scenarios.customTemplate()));
        assertThat(scenarios.customTemplate().getInterceptors()).filteredOn(CallGuardInterceptor.class::isInstance).hasSize(1);
    }

    @Test
    void aCallAnsweredFromTheApplicationsOwnCacheIsNotCounted() {
        call("/scenario/cached-by-interceptor");
        awaitFlows(1);
        Downstream.SERVER.verify(1, getRequestedFor(urlEqualTo("/customers/42")));
        assertThat(collector.calls()).isEqualTo(1);
        assertThat(collector.violations()).isEmpty();
    }

    // 16 (default exclusion list contains /health)
    @Test
    void excludedPathsAreNotReported() {
        call("/scenario/health-twice");
        awaitFlows(1);
        assertThat(collector.calls()).isEqualTo(2);
        assertThat(collector.violations()).isEmpty();
    }

    // 19
    @Test
    void restTemplateOnApacheHttpClient5IsInstrumented() {
        call("/scenario/apache-template");
        awaitFlows(1);
        assertThat(onlyViolation().invocations()).hasSize(2);
        Downstream.SERVER.verify(2, getRequestedFor(urlEqualTo("/customers/42")).withHeader("User-Agent", containing("Apache-HttpClient")));
    }

    // 20
    @Test
    void restClientOnApacheHttpClient5IsInstrumented() {
        call("/scenario/apache-client");
        awaitFlows(1);
        assertThat(onlyViolation().invocations()).hasSize(2);
        Downstream.SERVER.verify(2, getRequestedFor(urlEqualTo("/customers/42")).withHeader("User-Agent", containing("Apache-HttpClient")));
    }

    @Test
    void declarativeHttpInterfaceClientsAreInstrumented() {
        call("/scenario/http-interface");
        awaitFlows(1);
        Violation v = onlyViolation();
        assertThat(v.invocations()).hasSize(2);
        // the generated proxy is filtered out: the report points at the caller
        assertThat(v.invocations().get(0).stack().getLast().method()).isEqualTo("httpInterface");
    }

    // 22
    @Test
    void instrumentationItselfAddsNoExtraRecords() {
        call("/scenario/single");
        awaitFlows(1);
        assertThat(collector.calls()).isEqualTo(1);
        await().untilAsserted(() -> assertThat(recorder.openFlows()).isZero());
    }
}
