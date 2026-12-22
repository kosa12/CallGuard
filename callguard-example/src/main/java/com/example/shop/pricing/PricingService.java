package com.example.shop.pricing;

import org.springframework.stereotype.Service;

/** Passes only the customer id on, which is why {@link DiscountService} fetches the customer again. */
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
