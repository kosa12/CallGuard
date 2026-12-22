package com.example.shop.config;

import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "callguard.enabled=false")
class EnabledFalseTest extends DisabledSupport {
}
