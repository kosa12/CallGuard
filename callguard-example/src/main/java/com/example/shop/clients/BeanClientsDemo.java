package com.example.shop.clients;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

/**
 * WATCHED. Clients made by hand, without a builder, but declared as beans: CallGuard adds its interceptor to the bean.
 * The same {@code new RestTemplate()} inside a method is not watched, see {@link UnwatchedClientsDemo}.
 */
@SuppressWarnings("removal")
@RestController
@RequestMapping("/demo/bean")
public class BeanClientsDemo {

    @Configuration(proxyBeanMethods = false)
    static class Clients {

        @Bean
        RestTemplate legacyRestTemplate() {
            return new RestTemplate();
        }

        @Bean
        RestClient handMadeRestClient() {
            return RestClient.create();
        }
    }

    private final RestTemplate template;
    private final RestClient client;
    private final String url;

    BeanClientsDemo(RestTemplate legacyRestTemplate, RestClient handMadeRestClient,
            @Value("${customer-service.url}") String url) {
        this.template = legacyRestTemplate;
        this.client = handMadeRestClient;
        this.url = url + "/customers/42";
    }

    @GetMapping("/rest-template")
    String restTemplate() {
        template.getForObject(url, String.class);
        return template.getForObject(url, String.class); // reported
    }

    @GetMapping("/rest-client")
    String restClient() {
        client.get().uri(url).retrieve().body(String.class);
        return client.get().uri(url).retrieve().body(String.class); // reported
    }
}
