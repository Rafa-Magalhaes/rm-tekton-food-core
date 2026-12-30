package com.rmtekton.foodcore.api.order.dto;

import com.rmtekton.foodcore.domain.order.OrderStatus;
import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;

@Getter
@Builder
public class PublicOrderStatusHistoryResponseDTO {

    private final OrderStatus status;
    private final String notes;
    private final OffsetDateTime createdAt;
}