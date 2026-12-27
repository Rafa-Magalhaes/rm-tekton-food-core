package com.rmtekton.foodcore.domain.catalog;

import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class StockItemAvailabilityBatchResult {

    private final UUID stockPoolId;
    private final UUID stockItemId;
    private final String stockItemName;
    private final boolean available;
    private final List<UUID> affectedProductIds;
    private final List<UUID> affectedCrustIds;
    private final List<UUID> stillPausedProductIds;
    private final List<UUID> stillPausedCrustIds;
}