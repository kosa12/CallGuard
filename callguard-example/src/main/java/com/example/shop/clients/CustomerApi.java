package com.example.shop.clients;

import org.springframework.web.service.annotation.GetExchange;

/** Declarative HTTP interface client; no implementation class of its own. */
public interface CustomerApi {

    @GetExchange("/customers/{id}")
    String customer(@org.springframework.web.bind.annotation.PathVariable("id") long id);
}
