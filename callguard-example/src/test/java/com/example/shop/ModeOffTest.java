package com.example.shop;

import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "callguard.mode=OFF")
class ModeOffTest extends DisabledSupport {
}
