package com.example.shop.order;

import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Repository;

@Repository
public class OrderRepository {
    private final AtomicLong ids = new AtomicLong();

    public Order save(String customerName, long totalCents) {
        return new Order(ids.incrementAndGet(), customerName, totalCents);
    }
}
