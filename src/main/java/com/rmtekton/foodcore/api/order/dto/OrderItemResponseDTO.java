package com.rmtekton.foodcore.api.order.dto;

import com.rmtekton.foodcore.domain.catalog.ProductCategory;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Builder
public class OrderItemResponseDTO {

    private final UUID id;
    private final UUID primaryProductId;
    private final String primaryProductName;
    private final String primaryProductSku;
    private final ProductCategory primaryProductCategory;
    private final boolean primaryProductPromotional;
    private final UUID secondHalfProductId;
    private final String secondHalfProductName;
    private final String secondHalfProductSku;
    private final UUID productCrustId;
    private final String productCrustName;
    private final boolean halfAndHalf;
    private final int quantity;
    private final BigDecimal unitPrice;
    private final BigDecimal crustUnitPrice;
    private final BigDecimal lineTotal;
    private final String notes;
}