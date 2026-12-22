package com.example.shop.clients;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

/**
 * NOT WATCHED. Each endpoint makes the same redundant call, and CallGuard reports nothing for any of them.
 * If your application looks like this, the end-of-run summary says no outgoing calls were seen.
 */
@RestController
@RequestMapping("/demo")
public class UnwatchedClientsDemo {

    private final String url;
    private final RestClient springClient;

    UnwatchedClientsDemo(RestClient.Builder builder, @Value("${customer-service.url}") String url) {
        this.url = url + "/customers/42";
        this.springClient = builder.build();
    }

    /** Built by hand, so Spring never adds the interceptor. Fix: inject {@code RestClient.Builder}. */
    @GetMapping("/unwatched/rest-client-create")
    String restClientCreate() {
        RestClient http = RestClient.create();
        http.get().uri(url).retrieve().body(String.class);
        return http.get().uri(url).retrieve().body(String.class);
    }

    /** Same problem. Fix: inject {@code RestTemplateBuilder}. */
    @SuppressWarnings("removal")
    @GetMapping("/unwatched/new-rest-template")
    String newRestTemplate() {
        RestTemplate http = new RestTemplate();
        http.getForObject(url, String.class);
        return http.getForObject(url, String.class);
    }

    /** Not a Spring client at all; the same applies to Feign, WebClient and direct Apache HttpClient use. */
    @GetMapping("/unwatched/jdk-http-client")
    String jdkHttpClient() throws IOException, InterruptedException {
        try (HttpClient http = HttpClient.newHttpClient()) {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).build();
            http.send(request, HttpResponse.BodyHandlers.ofString());
            return http.send(request, HttpResponse.BodyHandlers.ofString()).body();
        }
    }

    /** A watched client, but called on other threads, which have no business flow bound to them. */
    @GetMapping("/unwatched/other-thread")
    String otherThread() {
        Supplier<String> fetch = () -> springClient.get().uri(url).retrieve().body(String.class);
        CompletableFuture.supplyAsync(fetch).join();
        return CompletableFuture.supplyAsync(fetch).join();
    }
}
