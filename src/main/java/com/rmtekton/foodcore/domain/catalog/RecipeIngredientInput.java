package com.rmtekton.foodcore.domain.catalog;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Builder
public class RecipeIngredientInput {

    private final UUID stockItemId;
    private final BigDecimal quantity;
}