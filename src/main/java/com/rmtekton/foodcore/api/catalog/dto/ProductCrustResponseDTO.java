package com.rmtekton.foodcore.api.catalog.dto;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class ProductCrustResponseDTO {

    private final UUID id;
    private final UUID stockPoolId;
    private final UUID productBaseId;
    private final String name;
    private final String sku;
    private final String description;
    private final BigDecimal price;
    private final boolean available;
    private final boolean active;
    private final List<RecipeIngredientResponseDTO> recipeItems;
    private final List<PauseReasonResponseDTO> pauseReasons;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime updatedAt;
}