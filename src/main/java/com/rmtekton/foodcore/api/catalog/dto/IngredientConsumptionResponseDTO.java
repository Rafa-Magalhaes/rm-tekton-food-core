package com.rmtekton.foodcore.api.catalog.dto;

import com.rmtekton.foodcore.domain.stock.StockHealthStatus;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Builder
public class IngredientConsumptionResponseDTO {

    private final UUID stockItemId;
    private final String stockItemName;
    private final String stockItemSku;
    private final StockUnitOfMeasure unitOfMeasure;
    private final BigDecimal requiredQuantity;
    private final BigDecimal currentQuantity;
    private final BigDecimal minimumQuantity;
    private final StockHealthStatus currentHealthStatus;
    private final long maxUnitsSupported;
}