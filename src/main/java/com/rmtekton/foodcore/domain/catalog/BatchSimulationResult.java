package com.rmtekton.foodcore.domain.catalog;

import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class BatchSimulationResult {

    private final UUID stockPoolId;
    private final boolean allSufficient;
    private final List<BatchIngredientProjection> ingredients;
}