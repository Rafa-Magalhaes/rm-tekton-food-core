package com.rmtekton.foodcore.domain.catalog;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class ProductBaseDetails {

    private final ProductBase base;
    private final List<ProductBaseItem> items;
}