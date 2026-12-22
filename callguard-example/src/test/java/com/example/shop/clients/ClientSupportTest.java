package com.example.shop.clients;

import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.shop.support.Downstream;
import com.example.shop.support.ShopTestSupport;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;

/** Proves what the comments in the {@code clients} package claim. Every endpoint really makes two identical calls. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ClientSupportTest extends ShopTestSupport {

    @ParameterizedTest
    @ValueSource(strings = {"rest-client", "rest-template", "http-interface", "bean/rest-client", "bean/rest-template"})
    void watchedClientsAreReported(String client) {
        call("/demo/" + client);
        awaitFlows(1);

        assertThat(collector.calls()).isEqualTo(2);
        assertThat(collector.violations()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"rest-client-create", "new-rest-template", "jdk-http-client", "other-thread"})
    void unwatchedClientsAreInvisible(String client) {
        call("/demo/unwatched/" + client);
        awaitFlows(1);

        Downstream.SERVER.verify(2, getRequestedFor(urlEqualTo("/customers/42"))); // the calls did happen
        assertThat(collector.calls()).isZero();
    }
}
