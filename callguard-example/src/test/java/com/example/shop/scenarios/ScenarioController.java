package com.example.shop.scenarios;

import com.example.shop.clients.CustomerApi;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.restclient.RestTemplateBuilder;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestTemplate;

/** Test-only business flows (RestTemplate is deprecated, but apps still use it, so it stays covered); each endpoint makes a specific pattern of downstream calls. */
@SuppressWarnings("removal")
@RestController
@RequestMapping("/scenario")
class ScenarioController {

    private final CustomerApi customerApi;
    private final String baseUrl;
    private final RestClient http;
    private final RestClient apacheClient;
    private final RestTemplate apacheTemplate;
    private final RestTemplate customTemplate;

    ScenarioController(RestClient.Builder builder, RestTemplateBuilder templates, @Value("${customer-service.url}") String baseUrl,
            CustomerApi customerApi) {
        this.customerApi = customerApi;
        this.baseUrl = baseUrl;
        this.http = builder.baseUrl(baseUrl).build();
        this.apacheClient = http.mutate().requestFactory(new HttpComponentsClientHttpRequestFactory()).build();
        this.apacheTemplate = templates.requestFactory(HttpComponentsClientHttpRequestFactory::new).build();
        this.customTemplate = templates.additionalInterceptors((req, body, exec) -> {
            req.getHeaders().add("X-Custom", "yes");
            return exec.execute(req, body);
        }).build();
    }

    RestTemplate customTemplate() {
        return customTemplate;
    }

    private String get(String uri) {
        return http.get().uri(uri).retrieve().body(String.class);
    }

    @GetMapping("/single")
    String single() {
        return get("/customers/42");
    }

    @GetMapping("/same-method")
    String sameMethod() {
        get("/customers/42");
        get("/customers/42");
        return "ok";
    }

    @GetMapping("/ids")
    String ids() {
        get("/customers/1");
        get("/customers/2");
        return "ok";
    }

    @GetMapping("/queries")
    String queries() {
        get("/items?page=1");
        get("/items?page=2");
        return "ok";
    }

    @GetMapping("/tenants")
    String tenants() {
        for (String tenant : List.of("acme", "globex")) {
            http.get().uri("/customers/42").header("X-Tenant-Id", tenant).retrieve().body(String.class);
        }
        return "ok";
    }

    @GetMapping("/auth")
    String auth() {
        for (String token : List.of("Bearer secret-token-one", "Bearer secret-token-two")) {
            http.get().uri("/customers/42").header("Authorization", token).retrieve().body(String.class);
        }
        return "ok";
    }

    @GetMapping("/retry")
    String retry() {
        try {
            get("/flaky");
        } catch (HttpServerErrorException e) {
            get("/flaky"); // the retry succeeds
        }
        return "ok";
    }

    @GetMapping("/polling")
    String polling() {
        for (int i = 0; i < 3; i++) {
            get("/job");
        }
        return "ok";
    }

    @GetMapping("/write-between")
    String writeBetween() {
        get("/customers/42");
        http.put().uri("/customers/42").body("{}").retrieve().toBodilessEntity();
        get("/customers/42");
        return "ok";
    }

    @GetMapping("/fail-after-duplicate")
    String failAfterDuplicate() {
        get("/customers/42");
        get("/customers/42");
        throw new IllegalStateException("business failure after the downstream calls");
    }

    @GetMapping("/health-twice")
    String healthTwice() {
        get("/health");
        get("/health");
        return "ok";
    }

    @GetMapping("/http-interface")
    String httpInterface() {
        customerApi.customer(42);
        customerApi.customer(42);
        return "ok";
    }

    @GetMapping("/apache-client")
    String apacheClient() {
        apacheClient.get().uri("/customers/42").retrieve().body(String.class);
        apacheClient.get().uri("/customers/42").retrieve().body(String.class);
        return "ok";
    }

    @GetMapping("/apache-template")
    String apacheTemplate() {
        apacheTemplate.getForObject(baseUrl + "/customers/42", String.class);
        apacheTemplate.getForObject(baseUrl + "/customers/42", String.class);
        return "ok";
    }

    @GetMapping("/cached-by-interceptor")
    String cachedByInterceptor() {
        byte[][] saved = new byte[1][];
        RestClient caching = http.mutate().requestInterceptor((request, body, execution) -> {
            if (saved[0] == null) {
                try (var response = execution.execute(request, body)) {
                    saved[0] = response.getBody().readAllBytes();
                }
            }
            return new MockClientHttpResponse(saved[0], 200);
        }).build();
        caching.get().uri("/customers/42").retrieve().body(byte[].class);
        caching.get().uri("/customers/42").retrieve().body(byte[].class);
        return "ok";
    }

    @GetMapping("/custom-interceptor")
    String customInterceptor() {
        customTemplate.getForObject(baseUrl + "/customers/42", String.class);
        customTemplate.getForObject(baseUrl + "/customers/42", String.class);
        return "ok";
    }
}
