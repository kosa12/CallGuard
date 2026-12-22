package com.example.shop.clients;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

/** NOT WATCHED. Each endpoint makes the same redundant call, and CallGuard reports nothing. */
@RestController
@RequestMapping("/demo/unwatched")
public class UnwatchedClientsDemo {

    private final String url;
    private final RestClient springClient;

    UnwatchedClientsDemo(RestClient.Builder builder, @Value("${customer-service.url}") String url) {
        this.url = url + "/customers/42";
        this.springClient = builder.build();
    }

    /** A watched client, but called on other threads, which have no business flow bound to them. */
    @GetMapping("/other-thread")
    String otherThread() {
        Supplier<String> fetch = () -> springClient.get().uri(url).retrieve().body(String.class);
        CompletableFuture.supplyAsync(fetch).join();
        return CompletableFuture.supplyAsync(fetch).join();
    }

    /** {@code HttpURLConnection} used directly. (Spring clients that use it underneath are watched.) */
    @GetMapping("/url-connection")
    String urlConnection() throws IOException {
        read();
        return read();
    }

    private String read() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
        try (InputStream body = connection.getInputStream()) {
            return new String(body.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
