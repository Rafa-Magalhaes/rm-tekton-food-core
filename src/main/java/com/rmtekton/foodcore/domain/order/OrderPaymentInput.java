package com.rmtekton.foodcore.domain.order;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;

@Getter
@Builder
public class OrderPaymentInput {

    private final PaymentMethod paymentMethod;
    private final BigDecimal amount;
    private final BigDecimal cashReceived;
}