package com.rmtekton.foodcore.api.order.dto;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;

@Getter
@Builder
public class PublicOrderItemResponseDTO {

    private final String primaryProductName;
    private final String secondHalfProductName;
    private final String productCrustName;
    private final boolean halfAndHalf;
    private final int quantity;
    private final BigDecimal unitPrice;
    private final BigDecimal crustUnitPrice;
    private final BigDecimal lineTotal;
    private final String notes;
}