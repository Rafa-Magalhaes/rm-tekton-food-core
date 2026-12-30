package com.rmtekton.foodcore.domain.order;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class CourtesySummaryResult {

    private final UUID storeId;
    private final OffsetDateTime periodStart;
    private final OffsetDateTime periodEnd;
    private final long courtesyOrderCount;
    private final BigDecimal totalItemsValue;
    private final BigDecimal totalCourierDeliveryCost;
    private final BigDecimal totalCourtesyInvestment;
}