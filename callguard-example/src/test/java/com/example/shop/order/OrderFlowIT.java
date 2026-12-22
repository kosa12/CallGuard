package com.example.shop.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.example.shop.support.ShopTestSupport;
import io.github.kosa12.callguard.core.model.Violation;
import io.github.kosa12.callguard.spring.report.RunReport;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** Vertical slice: one real HTTP request in, two identical downstream GETs out from different services. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrderFlowIT extends ShopTestSupport {

    @Test
    void functionallyCorrectButFetchesCustomerTwice() throws Exception {
        Order order = placeOrder();

        assertThat(order.customerName()).isEqualTo("Ada");
        assertThat(order.totalCents()).isEqualTo(9_000); // 10% gold discount: all functional assertions pass

        // the server thread analyzes after the response is sent, hence await
        await().untilAsserted(() -> assertThat(collector.violations()).hasSize(1));
        Violation v = collector.violations().get(0);
        assertThat(v.rule()).isEqualTo("HTTP001");
        assertThat(v.invocations()).hasSize(2);
        assertThat(v.flow().entryPoint()).isEqualTo("POST /orders");
        assertThat(v.flow().testName()).isEqualTo("OrderFlowIT.functionallyCorrectButFetchesCustomerTwice");
        assertThat(v.confidence()).isEqualTo(Violation.Confidence.HIGH);
        assertThat(v.invocations().get(0).stack().stream().map(Object::toString)).contains(
                "OrderService.createOrder(OrderService.java:25)", "CustomerClient.getCustomer(CustomerClient.java:19)");
        assertThat(v.invocations().get(1).stack().stream().map(Object::toString)).contains(
                "OrderService.createOrder(OrderService.java:27)", "PricingService.calculate(PricingService.java:16)",
                "DiscountService.getDiscountPercent(DiscountService.java:17)");
        assertThat(collector.flows()).isEqualTo(1);
        assertThat(collector.calls()).isEqualTo(2);

        RunReport.writeAll();
        String json = Files.readString(Path.of("target/callguard/report.json"));
        assertThat(json).contains("\"test\": \"OrderFlowIT.functionallyCorrectButFetchesCustomerTwice\"",
                "\"businessFlow\": \"POST /orders\"", "\"violationsByRule\"", "\"executionFlows\"")
                .doesNotContain("Authorization");
    }
}
