package com.example.shop;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Downstream customer microservice. */
@Component
public class CustomerClient {

    private final RestClient http;

    CustomerClient(RestClient.Builder builder, @Value("${customer-service.url}") String baseUrl) {
        this.http = builder.baseUrl(baseUrl).build();
    }

    public Customer getCustomer(long id) {
        return http.get().uri("/customers/{id}", id).retrieve().body(Customer.class);
    }
}
