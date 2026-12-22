package com.example.shop.clients;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

/**
 * WATCHED. {@code RestClient} built from the injected {@code RestClient.Builder}: the recommended style.
 * Spring applies CallGuard's interceptor to every client made from that builder.
 */
@RestController
@RequestMapping("/demo")
public class RestClientDemo {

    private final RestClient http;

    RestClientDemo(RestClient.Builder builder, @Value("${customer-service.url}") String url) {
        this.http = builder.baseUrl(url).build();
    }

    @GetMapping("/rest-client")
    String fetchTwice() {
        http.get().uri("/customers/{id}", 42).retrieve().body(String.class);
        return http.get().uri("/customers/{id}", 42).retrieve().body(String.class); // reported
    }
}
