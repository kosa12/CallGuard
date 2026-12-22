package com.example.shop.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.shop.support.ShopTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// without the agent only Spring-provided clients are watched, even though another context may have installed it
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "callguard.http.instrument-clients=false")
class AgentOffTest extends ShopTestSupport {

    @Test
    void handMadeClientsAreIgnoredAndBuilderClientsStillWatched() {
        call("/demo/hand-made/rest-client-create");
        awaitFlows(1);
        assertThat(collector.calls()).isZero();

        call("/demo/rest-client");
        awaitFlows(2);
        assertThat(collector.calls()).isEqualTo(2);
    }
}
