package com.rmtekton.foodcore.domain.catalog;

import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class ProductCapacityResult {

    private final UUID stockPoolId;
    private final UUID primaryProductId;
    private final String primaryProductName;
    private final UUID secondHalfProductId;
    private final String secondHalfProductName;
    private final UUID productCrustId;
    private final String productCrustName;
    private final boolean halfAndHalf;
    private final long maxProducibleUnits;
    private final List<UUID> bottleneckStockItemIds;
    private final List<IngredientConsumption> ingredients;
}