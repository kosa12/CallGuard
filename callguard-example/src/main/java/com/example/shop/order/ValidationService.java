package com.example.shop.order;

import org.springframework.stereotype.Service;

@Service
public class ValidationService {
    public void validate(OrderRequest request) {
        if (request.amountCents() <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
    }
}
