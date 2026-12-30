package com.rmtekton.foodcore.domain.order;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Builder
public class OrderItemInput {

    private final UUID primaryProductId;
    private final UUID secondHalfProductId;
    private final UUID productCrustId;
    private final int quantity;
    private final BigDecimal marketplaceUnitPrice;
    private final String notes;
}