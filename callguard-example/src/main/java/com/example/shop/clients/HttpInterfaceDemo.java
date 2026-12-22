package com.example.shop.clients;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * WATCHED. A declarative {@code @HttpExchange} interface ({@link CustomerApi}) registered with
 * {@code @ImportHttpServices} and backed by {@code RestClient}.
 */
@RestController
@RequestMapping("/demo")
public class HttpInterfaceDemo {

    private final CustomerApi customers;

    HttpInterfaceDemo(CustomerApi customers) {
        this.customers = customers;
    }

    @GetMapping("/http-interface")
    String fetchTwice() {
        customers.customer(42);
        return customers.customer(42); // reported
    }
}
