package com.example.shop.clients;

import java.net.http.HttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.reactive.JdkClientHttpConnector;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * WATCHED through CallGuard's agent, as long as the request is subscribed on the thread handling the incoming request:
 * {@code block()}, {@code Mono.zip}, {@code Mono.when}. See {@link UnwatchedClientsDemo} for the chained case.
 */
@RestController
@RequestMapping("/demo/web-client")
public class WebClientDemo {

    private final WebClient injected;
    private final WebClient handMade = WebClient.create();
    private final String url;

    WebClientDemo(WebClient.Builder builder, @Value("${customer-service.url}") String url) {
        this.injected = builder.build();
        this.url = url + "/customers/42";
    }

    @GetMapping("/create")
    String create() {
        fetch(handMade).block();
        return fetch(handMade).block(); // reported
    }

    @GetMapping("/builder")
    String builder() {
        fetch(injected).block();
        return fetch(injected).block(); // reported
    }

    /** On top of the JDK client, which is watched too: still recorded once per request. */
    @GetMapping("/jdk-connector")
    String jdkConnector() {
        WebClient http = WebClient.builder().clientConnector(new JdkClientHttpConnector(HttpClient.newHttpClient())).build();
        fetch(http).block();
        return fetch(http).block(); // reported
    }

    /** Concurrent identical requests: reported with MEDIUM confidence. */
    @GetMapping("/zip")
    String zip() {
        return Mono.zip(fetch(handMade), fetch(handMade), (first, second) -> second).block();
    }

    private Mono<String> fetch(WebClient http) {
        return http.get().uri(url).retrieve().bodyToMono(String.class);
    }
}
