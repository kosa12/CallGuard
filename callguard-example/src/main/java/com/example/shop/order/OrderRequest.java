package com.example.shop.order;

public record OrderRequest(long customerId, long amountCents) {
}
