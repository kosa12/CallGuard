package com.example.shop.clients;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

/**
 * WATCHED through CallGuard's agent. Spring clients created by hand, in a field or inside a method: no builder is
 * injected and they are not beans.
 */
@SuppressWarnings("removal")
@RestController
@RequestMapping("/demo/hand-made")
public class HandMadeClientsDemo {

    private final RestClient field = RestClient.create();
    private final String url;

    HandMadeClientsDemo(@Value("${customer-service.url}") String url) {
        this.url = url + "/customers/42";
    }

    @GetMapping("/rest-client-field")
    String restClientField() {
        field.get().uri(url).retrieve().body(String.class);
        return field.get().uri(url).retrieve().body(String.class); // reported
    }

    @GetMapping("/rest-client-create")
    String restClientCreate() {
        RestClient http = RestClient.create();
        http.get().uri(url).retrieve().body(String.class);
        return http.get().uri(url).retrieve().body(String.class); // reported
    }

    @GetMapping("/rest-client-builder")
    String restClientBuilder() {
        RestClient http = RestClient.builder().build();
        http.get().uri(url).retrieve().body(String.class);
        return http.get().uri(url).retrieve().body(String.class); // reported
    }

    @GetMapping("/new-rest-template")
    String newRestTemplate() {
        RestTemplate http = new RestTemplate();
        http.getForObject(url, String.class);
        return http.getForObject(url, String.class); // reported
    }
}
