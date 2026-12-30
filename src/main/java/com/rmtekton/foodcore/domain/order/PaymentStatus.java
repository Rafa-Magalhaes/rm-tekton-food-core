package com.rmtekton.foodcore.domain.order;

public enum PaymentStatus {
    PAY_ON_DELIVERY,
    AWAITING_ONLINE_PAYMENT,
    PAID,
    FAILED,
    REFUNDED,
    WAIVED
}