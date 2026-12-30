package com.rmtekton.foodcore.api.order.dto;

import com.rmtekton.foodcore.domain.order.PaymentMethod;
import com.rmtekton.foodcore.domain.order.PaymentPhase;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class OrderPaymentResponseDTO {

    private final UUID id;
    private final PaymentPhase paymentPhase;
    private final PaymentMethod paymentMethod;
    private final BigDecimal amount;
    private final BigDecimal cashReceived;
    private final BigDecimal pixChangeAmount;
    private final OffsetDateTime createdAt;
}