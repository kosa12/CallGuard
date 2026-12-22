package com.example.shop;

import org.springframework.stereotype.Service;

@Service
public class OrderService {

    private final CustomerClient customers;
    private final ValidationService validation;
    private final PricingService pricing;
    private final OrderRepository orders;

    OrderService(CustomerClient customers, ValidationService validation, PricingService pricing, OrderRepository orders) {
        this.customers = customers;
        this.validation = validation;
        this.pricing = pricing;
        this.orders = orders;
    }

    public Order createOrder(OrderRequest request) {
        Customer customer = customers.getCustomer(request.customerId());
        validation.validate(request);
        long total = pricing.calculate(customer.id(), request.amountCents());
        return orders.save(customer.name(), total);
    }
}
