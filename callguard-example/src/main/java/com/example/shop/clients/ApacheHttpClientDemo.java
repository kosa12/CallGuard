package com.example.shop.clients;

import java.io.IOException;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** WATCHED through CallGuard's agent. Apache HttpClient 5 used directly (the classic, blocking API). */
@RestController
@RequestMapping("/demo/apache")
public class ApacheHttpClientDemo {

    private final CloseableHttpClient http = HttpClients.createDefault();
    private final String baseUrl;

    ApacheHttpClientDemo(@Value("${customer-service.url}") String baseUrl) {
        this.baseUrl = baseUrl;
    }

    @GetMapping("/full-url")
    String fullUrl() throws IOException {
        String url = baseUrl + "/customers/42";
        http.execute(new HttpGet(url), response -> EntityUtils.toString(response.getEntity()));
        return http.execute(new HttpGet(url), response -> EntityUtils.toString(response.getEntity())); // reported
    }

    /** Host and path given separately. */
    @GetMapping("/host-and-path")
    String hostAndPath() throws IOException {
        HttpHost host = HttpHost.create(java.net.URI.create(baseUrl));
        http.execute(host, new HttpGet("/customers/42"), response -> EntityUtils.toString(response.getEntity()));
        return http.execute(host, new HttpGet("/customers/42"), response -> EntityUtils.toString(response.getEntity()));
    }
}
