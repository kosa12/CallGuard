package com.example.shop.clients;

import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.example.shop.support.Downstream;
import com.example.shop.support.ShopTestSupport;
import io.github.kosa12.callguard.core.model.Invocation;
import io.github.kosa12.callguard.core.model.Violation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;

/** Proves what the comments in the {@code clients} package claim. Every endpoint really makes two identical calls. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ClientSupportTest extends ShopTestSupport {

    @ParameterizedTest
    @ValueSource(strings = {"rest-client", "rest-template", "http-interface", "bean/rest-client", "bean/rest-template",
            "hand-made/rest-client-field", "hand-made/rest-client-create", "hand-made/rest-client-builder",
            "hand-made/new-rest-template", "apache/full-url", "apache4/full-url", "apache4/host-and-path", "apache/host-and-path", "jdk/send", "jdk/send-async", "web-client/create", "web-client/builder", "web-client/jdk-connector"})
    void watchedClientsAreReportedExactlyOnce(String client) {
        call("/demo/" + client);
        awaitFlows(1);

        // two calls, not more: a client running on top of another must not be recorded twice
        await().untilAsserted(() -> assertThat(collector.calls()).isEqualTo(2));
        assertThat(collector.violations()).singleElement().satisfies(v -> {
            assertThat(v.invocations()).extracting(Invocation::status).containsExactly(200, 200);
            assertThat(v.invocations().getFirst().path()).isEqualTo("/customers/42");
            assertThat(v.invocations().getFirst().stack()).anyMatch(f -> f.className().startsWith("com.example.shop.clients"));
        });
    }

    @Test
    void concurrentWebClientRequestsAreReportedAsOverlapping() {
        call("/demo/web-client/zip");
        awaitFlows(1);

        assertThat(collector.calls()).isEqualTo(2);
        assertThat(collector.violations()).singleElement()
                .satisfies(v -> assertThat(v.confidence()).isEqualTo(Violation.Confidence.MEDIUM));
    }

    @Test
    void aWebClientRequestChainedAfterAnotherIsNotSeen() {
        call("/demo/unwatched/web-client-chain");
        awaitFlows(1);

        Downstream.SERVER.verify(2, getRequestedFor(urlEqualTo("/customers/42")));
        assertThat(collector.calls()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"other-thread", "url-connection"})
    void unwatchedClientsAreInvisible(String client) {
        call("/demo/unwatched/" + client);
        awaitFlows(1);

        Downstream.SERVER.verify(2, getRequestedFor(urlEqualTo("/customers/42"))); // the calls did happen
        assertThat(collector.calls()).isZero();
    }
}
