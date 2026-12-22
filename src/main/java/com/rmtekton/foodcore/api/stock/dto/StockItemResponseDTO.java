package com.rmtekton.foodcore.api.stock.dto;

import com.rmtekton.foodcore.domain.stock.StockHealthStatus;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class StockItemResponseDTO {

    private final UUID id;
    private final UUID stockPoolId;
    private final String name;
    private final String sku;
    private final StockUnitOfMeasure unitOfMeasure;
    private final BigDecimal currentQuantity;
    private final BigDecimal minimumQuantity;
    private final BigDecimal packageQuantity;
    private final boolean belowMinimum;
    private final StockHealthStatus healthStatus;
    private final boolean active;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime updatedAt;
}