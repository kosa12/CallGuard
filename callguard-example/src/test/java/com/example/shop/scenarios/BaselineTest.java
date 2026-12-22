package com.example.shop.scenarios;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

import com.example.shop.order.OrderRequest;
import com.example.shop.support.Downstream;
import com.example.shop.support.ShopTestSupport;
import io.github.kosa12.callguard.spring.report.RunReport;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.testkit.engine.EngineExecutionResults;
import org.junit.platform.testkit.engine.EngineTestKit;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;

/** Record the accepted findings once; afterwards only new ones fail, even though IDs and ports differ. */
class BaselineTest {

    private static final String FILE = "target/baseline-test/callguard-baseline.txt";

    @Test
    void knownFindingsPassAndNewOnesFail() throws IOException {
        Files.deleteIfExists(Path.of(FILE));

        run(Record.class).testEvents().assertStatistics(s -> s.succeeded(1)); // FAIL mode, but updating
        RunReport.writeAll(); // normally happens when the test JVM exits
        assertThat(Files.readString(Path.of(FILE)))
                .contains("HTTP001 | POST /orders | GET http://localhost/customers/{id}\n");

        var results = run(Check.class);
        results.testEvents().assertStatistics(s -> s.succeeded(1).failed(1));
        var failed = results.testEvents().failed().stream().findFirst().orElseThrow();
        assertThat(failed.getRequiredPayload(TestExecutionResult.class).getThrowable().orElseThrow())
                .hasMessageContaining("1 violation(s) in Check.aNewDuplicateFails")
                .hasMessageContaining("baseline line: HTTP001 | GET /scenario/same-method | GET http://localhost/customers/{id}");
    }

    private static EngineExecutionResults run(Class<?> fixture) {
        return EngineTestKit.engine("junit-jupiter").selectors(selectClass(fixture)).execute();
    }

    // closing the context afterwards makes the next fixture read the file afresh
    @DirtiesContext
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"callguard.mode=FAIL",
            "callguard.baseline.file=" + FILE, "callguard.baseline.update=true"})
    static class Record extends ShopTestSupport {
        @Test
        void theExistingDuplicate() {
            placeOrder();
        }
    }

    @DirtiesContext
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = {"callguard.mode=FAIL", "callguard.baseline.file=" + FILE})
    static class Check extends ShopTestSupport {
        @Test
        void theSameDuplicateForAnotherCustomerPasses() {
            Downstream.SERVER.stubFor(get(urlEqualTo("/customers/57"))
                    .willReturn(okJson("{\"id\":57,\"name\":\"Grace\",\"tier\":\"GOLD\"}")));
            client().post().uri("/orders").body(new OrderRequest(57, 10_000)).retrieve().toBodilessEntity();
            awaitFlows(1);
            // it really is the same duplicate with another ID, so passing is down to the baseline
            assertThat(collector.violations()).singleElement()
                    .satisfies(v -> assertThat(v.invocations().getFirst().path()).isEqualTo("/customers/57"));
        }

        @Test
        void aNewDuplicateFails() {
            call("/scenario/same-method");
        }
    }
}
