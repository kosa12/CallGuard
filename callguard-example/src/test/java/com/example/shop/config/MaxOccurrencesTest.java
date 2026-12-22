package com.example.shop.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.shop.support.ShopTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// two identical calls are allowed; a third is not
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "callguard.http.max-occurrences=2")
class MaxOccurrencesTest extends ShopTestSupport {

    @Test
    void thresholdIsHonoured() {
        call("/scenario/same-method");
        call("/scenario/polling");
        awaitFlows(2);
        assertThat(collector.violations()).hasSize(1);
        assertThat(collector.violations().get(0).redundantCalls()).isEqualTo(1);
    }
}
