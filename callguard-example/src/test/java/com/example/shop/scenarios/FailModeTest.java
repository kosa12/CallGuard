package com.example.shop.scenarios;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

import com.example.shop.support.ShopTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.platform.testkit.engine.EngineTestKit;
import org.springframework.boot.test.context.SpringBootTest;

/** FAIL mode must fail the test even though the violation happens on a server thread. */
class FailModeTest {

    @Test
    void failModeFailsTheTestWithAReadableMessage() {
        var results = EngineTestKit.engine("junit-jupiter").selectors(selectClass(FailFixture.class)).execute();

        results.testEvents().assertStatistics(s -> s.started(1).failed(1));
        Throwable failure = results.testEvents().failed().stream().findFirst().orElseThrow()
                .getRequiredPayload(org.junit.platform.engine.TestExecutionResult.class).getThrowable().orElseThrow();
        assertThat(failure).isInstanceOf(AssertionError.class);
        assertThat(failure.getMessage()).contains("mode FAIL", "HTTP001", "POST /orders", "FailFixture.orderPasses",
                "call 1: ", "OrderService.createOrder(OrderService.java:25)", "call 2: ", "DiscountService.getDiscountPercent");
    }

    @Test
    void warnModeDoesNotFail() {
        var results = EngineTestKit.engine("junit-jupiter").selectors(selectClass(WarnFixture.class)).execute();

        results.testEvents().assertStatistics(s -> s.started(1).succeeded(1));
    }

    @Test
    void failOnConfidenceIgnoresLessCertainFindings() {
        var results = EngineTestKit.engine("junit-jupiter").selectors(selectClass(HighOnlyFixture.class)).execute();

        results.testEvents().assertStatistics(s -> s.started(1).succeeded(1));
    }

    // Fixtures are not named *Test, so Surefire never runs them directly; only the tests above do.
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "callguard.mode=FAIL")
    static class FailFixture extends ShopTestSupport {
        @Test
        void orderPasses() {
            assertThat(placeOrder().customerName()).isEqualTo("Ada");
        }
    }

    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    static class WarnFixture extends ShopTestSupport {
        @Test
        void orderPasses() {
            assertThat(placeOrder().customerName()).isEqualTo("Ada");
        }
    }

    // polling is reported with LOW confidence, below the HIGH threshold
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = {"callguard.mode=FAIL", "callguard.fail-on-confidence=HIGH"})
    static class HighOnlyFixture extends ShopTestSupport {
        @Test
        void pollingPasses() {
            call("/scenario/polling");
            awaitFlows(1);
            assertThat(collector.violations()).hasSize(1);
        }
    }
}
