package com.example.shop.clients;

import java.io.IOException;
import java.net.URI;
import org.apache.http.HttpHost;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.util.EntityUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** WATCHED through CallGuard's agent. The legacy Apache HttpClient 4, still found in older libraries. */
@RestController
@RequestMapping("/demo/apache4")
public class ApacheHttpClient4Demo {

    private final CloseableHttpClient http = HttpClients.createDefault();
    private final String baseUrl;

    ApacheHttpClient4Demo(@Value("${customer-service.url}") String baseUrl) {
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
        HttpHost host = HttpHost.create(URI.create(baseUrl).toString());
        http.execute(host, new HttpGet("/customers/42"), response -> EntityUtils.toString(response.getEntity()));
        return http.execute(host, new HttpGet("/customers/42"), response -> EntityUtils.toString(response.getEntity()));
    }
}
