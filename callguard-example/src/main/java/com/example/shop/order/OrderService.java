package com.example.shop.order;

import com.example.shop.customer.Customer;
import com.example.shop.customer.CustomerClient;
import com.example.shop.pricing.PricingService;
import org.springframework.stereotype.Service;

/** Loads the customer, validates, prices and saves. It already has the customer that pricing fetches again. */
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
