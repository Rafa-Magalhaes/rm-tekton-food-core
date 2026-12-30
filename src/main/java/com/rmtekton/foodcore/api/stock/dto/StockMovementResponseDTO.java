package com.rmtekton.foodcore.api.stock.dto;

import com.rmtekton.foodcore.domain.stock.StockMovementType;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class StockMovementResponseDTO {

    private final UUID id;
    private final UUID stockPoolId;
    private final UUID stockItemId;
    private final UUID storeId;
    private final UUID orderId;
    private final UUID performedByUserId;
    private final String stockItemNameSnapshot;
    private final StockUnitOfMeasure unitOfMeasureSnapshot;
    private final StockMovementType movementType;
    private final BigDecimal quantityDelta;
    private final BigDecimal balanceBefore;
    private final BigDecimal balanceAfter;
    private final String reason;
    private final OffsetDateTime createdAt;
}