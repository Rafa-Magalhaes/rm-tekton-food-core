package com.rmtekton.foodcore.api.catalog.dto;

import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class StockItemAvailabilityBatchResponseDTO {

    private final UUID stockPoolId;
    private final UUID stockItemId;
    private final String stockItemName;
    private final boolean available;
    private final List<UUID> affectedProductIds;
    private final List<UUID> affectedCrustIds;
    private final List<UUID> stillPausedProductIds;
    private final List<UUID> stillPausedCrustIds;
}