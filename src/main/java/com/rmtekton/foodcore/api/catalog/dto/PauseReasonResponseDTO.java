package com.rmtekton.foodcore.api.catalog.dto;

import com.rmtekton.foodcore.domain.catalog.PauseReasonType;
import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class PauseReasonResponseDTO {

    private final PauseReasonType reasonType;
    private final UUID stockItemId;
    private final String stockItemName;
    private final OffsetDateTime createdAt;
}