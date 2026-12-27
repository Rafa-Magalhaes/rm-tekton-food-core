package com.rmtekton.foodcore.api.catalog.dto;

import com.rmtekton.foodcore.domain.catalog.ProductCategory;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Builder
public class PublicMenuProductResponseDTO {

    private final UUID id;
    private final UUID productBaseId;
    private final String name;
    private final ProductCategory category;
    private final String description;
    private final String imageUrl;
    private final BigDecimal price;
    private final boolean allowHalfAndHalf;
    private final boolean promotional;
}