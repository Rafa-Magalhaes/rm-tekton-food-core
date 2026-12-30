package com.rmtekton.foodcore.domain.order;

public enum OrderStatus {
    AWAITING_PAYMENT,
    CONFIRMED,
    PREPARING,
    READY_FOR_PICKUP,
    OUT_FOR_DELIVERY,
    COURIER_ARRIVED,
    FINALIZING_DELIVERY,
    COMPLETED,
    CANCELLED
}