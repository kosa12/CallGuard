package com.example.shop.clients;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** WATCHED through CallGuard's agent. The JDK's own {@code java.net.http.HttpClient}, blocking and asynchronous. */
@RestController
@RequestMapping("/demo/jdk")
public class JdkHttpClientDemo {

    private final HttpClient http = HttpClient.newHttpClient();
    private final HttpRequest request;

    JdkHttpClientDemo(@Value("${customer-service.url}") String url) {
        this.request = HttpRequest.newBuilder(URI.create(url + "/customers/42")).build();
    }

    @GetMapping("/send")
    String send() throws IOException, InterruptedException {
        http.send(request, HttpResponse.BodyHandlers.ofString());
        return http.send(request, HttpResponse.BodyHandlers.ofString()).body(); // reported
    }

    /** Recorded against the flow of the thread that starts the call, even though it completes elsewhere. */
    @GetMapping("/send-async")
    String sendAsync() {
        http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).join();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).join().body(); // reported
    }
}
