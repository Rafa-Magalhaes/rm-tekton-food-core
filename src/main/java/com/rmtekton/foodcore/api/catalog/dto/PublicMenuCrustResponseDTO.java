package com.rmtekton.foodcore.api.catalog.dto;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Builder
public class PublicMenuCrustResponseDTO {

    private final UUID id;
    private final UUID productBaseId;
    private final String name;
    private final String description;
    private final BigDecimal price;
}