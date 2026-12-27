package com.rmtekton.foodcore.domain.catalog;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class ProductCrustDetails {

    private final ProductCrust crust;

    @Builder.Default
    private final List<ProductCrustRecipeItem> recipeItems = List.of();

    @Builder.Default
    private final List<ProductCrustPauseReason> pauseReasons = List.of();
}