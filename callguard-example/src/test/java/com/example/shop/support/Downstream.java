package com.example.shop.support;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.stubbing.Scenario;

/** The simulated microservices, one WireMock server per JVM (it dies with the JVM). */
public final class Downstream {

    public static final WireMockServer SERVER = new WireMockServer(WireMockConfiguration.options().dynamicPort());

    private Downstream() {
    }

    public static synchronized String url() {
        if (!SERVER.isRunning()) {
            SERVER.start();
            SERVER.stubFor(get(urlPathMatching("/customers/\\d+")).willReturn(json("{\"id\":42,\"name\":\"Ada\",\"tier\":\"GOLD\"}")));
            SERVER.stubFor(put(urlEqualTo("/customers/42")).willReturn(aResponse().withStatus(204)));
            SERVER.stubFor(get(urlPathEqualTo("/items")).willReturn(json("[]")));
            SERVER.stubFor(get(urlPathEqualTo("/job")).willReturn(json("{}")));
            SERVER.stubFor(get(urlPathEqualTo("/health")).willReturn(json("{}")));
            // first call fails, the retry succeeds
            SERVER.stubFor(get(urlPathEqualTo("/flaky")).inScenario("flaky").whenScenarioStateIs(Scenario.STARTED)
                    .willReturn(aResponse().withStatus(500)).willSetStateTo("recovered"));
            SERVER.stubFor(get(urlPathEqualTo("/flaky")).inScenario("flaky").whenScenarioStateIs("recovered").willReturn(json("{}")));
        }
        return SERVER.baseUrl();
    }

    public static void reset() {
        SERVER.resetScenarios();
        SERVER.resetRequests();
    }

    private static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder json(String body) {
        return aResponse().withHeader("Content-Type", "application/json").withBody(body);
    }
}
