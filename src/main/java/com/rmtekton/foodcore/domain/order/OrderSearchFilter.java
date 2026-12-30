package com.rmtekton.foodcore.domain.order;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Builder
public class OrderSearchFilter {

    private final UUID storeId;
    private final UUID stockPoolId;
    private final OrderChannel channel;
    private final OrderType orderType;
    private final FulfillmentType fulfillmentType;
    private final OrderStatus status;
    private final PaymentStatus paymentStatus;
    private final Boolean pendingAccounting;
    private final String customerPhone;
    private final String deliveryNeighborhood;
    private final UUID productId;
    private final Boolean hasPromotionalItems;
    private final String couponCode;
    private final CancellationCategory cancellationCategory;
    private final OffsetDateTime createdFrom;
    private final OffsetDateTime createdTo;
}