package com.rmtekton.foodcore.api.catalog.dto;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class ProductBaseResponseDTO {

    private final UUID id;
    private final UUID stockPoolId;
    private final String name;
    private final String code;
    private final boolean allowCrust;
    private final boolean active;
    private final List<RecipeIngredientResponseDTO> items;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime updatedAt;
}