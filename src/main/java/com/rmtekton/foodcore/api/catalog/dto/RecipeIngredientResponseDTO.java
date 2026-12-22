package com.rmtekton.foodcore.api.catalog.dto;

import com.rmtekton.foodcore.domain.stock.StockHealthStatus;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Builder
public class RecipeIngredientResponseDTO {

    private final UUID stockItemId;
    private final String stockItemName;
    private final String stockItemSku;
    private final StockUnitOfMeasure unitOfMeasure;
    private final BigDecimal quantity;
    private final BigDecimal currentStockQuantity;
    private final StockHealthStatus stockHealthStatus;
}