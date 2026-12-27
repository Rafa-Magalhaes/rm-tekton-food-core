package com.rmtekton.foodcore.domain.catalog;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class ProductDetails {

    private final Product product;
    private final List<ProductBaseItem> baseItems;
    private final List<ProductRecipeItem> recipeItems;

    @Builder.Default
    private final List<ProductPauseReason> pauseReasons = List.of();
}