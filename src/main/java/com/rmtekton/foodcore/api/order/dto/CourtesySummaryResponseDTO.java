package com.rmtekton.foodcore.api.order.dto;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class CourtesySummaryResponseDTO {

    private final UUID storeId;
    private final OffsetDateTime periodStart;
    private final OffsetDateTime periodEnd;
    private final long courtesyOrderCount;
    private final BigDecimal totalItemsValue;
    private final BigDecimal totalCourierDeliveryCost;
    private final BigDecimal totalCourtesyInvestment;
}