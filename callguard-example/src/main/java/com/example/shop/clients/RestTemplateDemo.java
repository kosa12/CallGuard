package com.example.shop.clients;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.restclient.RestTemplateBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;

/**
 * WATCHED. {@code RestTemplate} built from the injected {@code RestTemplateBuilder}.
 * Spring 7.1 deprecated RestTemplate; it is here because many applications still use it.
 */
@SuppressWarnings("removal")
@RestController
@RequestMapping("/demo")
public class RestTemplateDemo {

    private final RestTemplate http;

    RestTemplateDemo(RestTemplateBuilder builder, @Value("${customer-service.url}") String url) {
        this.http = builder.rootUri(url).build();
    }

    @GetMapping("/rest-template")
    String fetchTwice() {
        http.getForObject("/customers/{id}", String.class, 42);
        return http.getForObject("/customers/{id}", String.class, 42); // reported
    }
}
