package com.rmtekton.foodcore.api.order.dto;

import com.rmtekton.foodcore.domain.order.CancellationOrigin;
import com.rmtekton.foodcore.domain.order.CancellationRequestStatus;
import com.rmtekton.foodcore.domain.order.FulfillmentType;
import com.rmtekton.foodcore.domain.order.OrderStatus;
import com.rmtekton.foodcore.domain.order.PaymentStatus;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class PublicOrderTrackingResponseDTO {

    private final String orderNumber;
    private final UUID trackingToken;
    private final FulfillmentType fulfillmentType;
    private final OrderStatus status;
    private final PaymentStatus paymentStatus;
    private final Integer routePosition;
    private final boolean liveMapAvailable;
    private final String deliveryConfirmationCode;
    private final BigDecimal itemsSubtotal;
    private final BigDecimal deliveryFee;
    private final BigDecimal discountAmount;
    private final BigDecimal totalAmount;
    private final CancellationRequestStatus cancellationRequestStatus;
    private final CancellationOrigin cancelledBy;
    private final List<PublicOrderItemResponseDTO> items;
    private final List<PublicOrderStatusHistoryResponseDTO> statusHistory;
    private final OffsetDateTime createdAt;
}