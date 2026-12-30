package com.rmtekton.foodcore.api.store.dto;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class StoreResponseDTO {

    private final UUID id;
    private final UUID stockPoolId;
    private final String name;
    private final String code;
    private final String ifoodStoreUrl;
    private final boolean active;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime updatedAt;
}