package com.rmtekton.foodcore.api.catalog.dto;

import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class BatchSimulationResponseDTO {

    private final UUID stockPoolId;
    private final boolean allSufficient;
    private final List<BatchIngredientProjectionResponseDTO> ingredients;
}