package com.example.shop.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.shop.support.ShopTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "callguard.exclude.paths=/customers/**")
class ExcludePathsTest extends ShopTestSupport {

    @Test
    void configuredExclusionsApply() {
        call("/scenario/same-method");
        awaitFlows(1);
        assertThat(collector.violations()).isEmpty();
    }
}
