package com.rmtekton.foodcore.domain.catalog;

import lombok.Builder;
import lombok.Getter;

import java.util.UUID;

@Getter
@Builder
public class BatchSimulationItemInput {

    private final UUID primaryProductId;
    private final UUID secondHalfProductId;
    private final UUID productCrustId;
    private final int quantity;
}