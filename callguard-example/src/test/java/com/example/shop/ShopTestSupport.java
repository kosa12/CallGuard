package com.example.shop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.github.kosa12.callguard.core.record.FlowRecorder;
import io.github.kosa12.callguard.spring.report.ReportCollector;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

/**
 * Wires the downstream WireMock into the app and offers a plain client (deliberately NOT Spring-built, so it is
 * never instrumented) that plays the test's own caller. {@code collector}/{@code recorder} are null when CallGuard is off.
 */
abstract class ShopTestSupport {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("customer-service.url", Downstream::url);
    }

    @Value("${local.server.port:0}") int port;
    @Autowired(required = false) ReportCollector collector;
    @Autowired(required = false) FlowRecorder recorder;

    @BeforeEach
    void reset() {
        Downstream.reset();
        if (collector != null) {
            collector.clear();
        }
    }

    RestClient client() {
        return RestClient.create("http://localhost:" + port);
    }

    String call(String path) {
        return client().get().uri(path).retrieve().body(String.class);
    }

    Order placeOrder() {
        return client().post().uri("/orders").body(new OrderRequest(42, 10_000)).retrieve().body(Order.class);
    }

    /** The server thread analyses after the response is sent, so wait until {@code n} flows have been analysed. */
    void awaitFlows(int n) {
        await().untilAsserted(() -> assertThat(collector.flows()).isEqualTo(n));
    }
}
