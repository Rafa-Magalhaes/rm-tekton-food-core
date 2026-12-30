package com.rmtekton.foodcore.api.order.dto;

import com.rmtekton.foodcore.domain.order.OrderStatus;
import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class OrderStatusHistoryResponseDTO {

    private final UUID id;
    private final OrderStatus status;
    private final String notes;
    private final UUID changedByUserId;
    private final OffsetDateTime createdAt;
}