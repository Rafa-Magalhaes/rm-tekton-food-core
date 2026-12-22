package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.stock.StockHealthStatus;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Builder
public class BatchIngredientProjection {

    private final UUID stockItemId;
    private final String stockItemName;
    private final String stockItemSku;
    private final StockUnitOfMeasure unitOfMeasure;
    private final BigDecimal requiredQuantity;
    private final BigDecimal currentQuantity;
    private final BigDecimal projectedBalance;
    private final BigDecimal shortage;
    private final boolean sufficient;
    private final StockHealthStatus currentHealthStatus;
    private final StockHealthStatus projectedHealthStatus;
}