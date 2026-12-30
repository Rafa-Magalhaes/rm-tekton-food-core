package com.rmtekton.foodcore.api.order.dto;

import com.rmtekton.foodcore.domain.order.OrderStatus;
import com.rmtekton.foodcore.domain.order.PaymentStatus;
import lombok.Builder;
import lombok.Getter;

import java.util.UUID;

@Getter
@Builder
public class PaymentWebhookResponseDTO {

    private final UUID orderId;
    private final String orderNumber;
    private final OrderStatus status;
    private final PaymentStatus paymentStatus;
    private final boolean alreadyProcessed;
}