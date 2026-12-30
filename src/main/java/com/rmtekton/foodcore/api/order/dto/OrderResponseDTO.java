package com.rmtekton.foodcore.api.order.dto;

import com.rmtekton.foodcore.domain.order.CancellationCategory;
import com.rmtekton.foodcore.domain.order.CancellationOrigin;
import com.rmtekton.foodcore.domain.order.CancellationRequestStatus;
import com.rmtekton.foodcore.domain.order.FulfillmentType;
import com.rmtekton.foodcore.domain.order.OrderChannel;
import com.rmtekton.foodcore.domain.order.OrderStatus;
import com.rmtekton.foodcore.domain.order.OrderType;
import com.rmtekton.foodcore.domain.order.PaymentStatus;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class OrderResponseDTO {

    private final UUID id;
    private final String orderNumber;
    private final UUID storeId;
    private final UUID stockPoolId;
    private final OrderChannel channel;
    private final OrderType orderType;
    private final FulfillmentType fulfillmentType;
    private final OrderStatus status;
    private final PaymentStatus paymentStatus;
    private final boolean pendingAccounting;
    private final String idempotencyKey;
    private final String externalOrderId;
    private final String paymentGateway;
    private final String externalPaymentId;
    private final String customerName;
    private final String customerPhone;
    private final String deliveryAddress;
    private final String deliveryNeighborhood;
    private final String deliveryComplement;
    private final String deliveryReference;
    private final String notes;
    private final BigDecimal itemsSubtotal;
    private final BigDecimal deliveryFee;
    private final BigDecimal courierDeliveryFee;
    private final BigDecimal discountAmount;
    private final BigDecimal totalAmount;
    private final String couponCode;
    private final boolean hasPromotionalItems;
    private final boolean containsPausedItems;
    private final String courtesyReason;
    private final boolean stockDeducted;
    private final OffsetDateTime stockDeductedAt;
    private final UUID trackingToken;
    private final String deliveryConfirmationCode;
    private final Integer routePosition;
    private final boolean liveMapAvailable;
    private final CancellationRequestStatus cancellationRequestStatus;
    private final OffsetDateTime cancellationRequestedAt;
    private final String cancellationRequestReason;
    private final CancellationOrigin cancelledBy;
    private final CancellationCategory cancellationCategory;
    private final String cancellationReason;
    private final OffsetDateTime cancelledAt;
    private final UUID cancelledByUserId;
    private final OffsetDateTime paidAt;
    private final UUID paymentConfirmedByUserId;
    private final UUID createdByUserId;
    private final List<OrderItemResponseDTO> items;
    private final List<OrderPaymentResponseDTO> payments;
    private final List<OrderStatusHistoryResponseDTO> statusHistory;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime updatedAt;
}