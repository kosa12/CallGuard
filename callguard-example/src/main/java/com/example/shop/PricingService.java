package com.example.shop;

import org.springframework.stereotype.Service;

@Service
public class PricingService {

    private final DiscountService discounts;

    PricingService(DiscountService discounts) {
        this.discounts = discounts;
    }

    public long calculate(long customerId, long amountCents) {
        return amountCents - amountCents * discounts.getDiscountPercent(customerId) / 100;
    }
}
