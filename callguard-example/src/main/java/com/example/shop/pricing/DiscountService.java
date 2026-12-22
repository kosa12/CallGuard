package com.example.shop.pricing;

import com.example.shop.customer.CustomerClient;
import org.springframework.stereotype.Service;

@Service
public class DiscountService {

    private final CustomerClient customers;

    DiscountService(CustomerClient customers) {
        this.customers = customers;
    }

    /** Added later by another developer: it re-fetches a customer the order flow already loaded. */
    public int getDiscountPercent(long customerId) {
        return "GOLD".equals(customers.getCustomer(customerId).tier()) ? 10 : 0;
    }
}
