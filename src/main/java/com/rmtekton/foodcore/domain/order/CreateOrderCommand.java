package com.rmtekton.foodcore.domain.order;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class CreateOrderCommand {

    private final UUID storeId;
    private final String storeCode;
    private final OrderChannel channel;
    private final OrderType orderType;
    private final FulfillmentType fulfillmentType;
    private final boolean publicCheckout;
    private final String idempotencyKey;
    private final String externalOrderId;
    private final String marketplaceOrderNumber;
    private final boolean onlinePayment;
    private final String paymentGateway;
    private final String externalPaymentId;
    private final String customerName;
    private final String customerPhone;
    private final String deliveryAddress;
    private final String deliveryNeighborhood;
    private final String deliveryComplement;
    private final String deliveryReference;
    private final String notes;
    private final BigDecimal deliveryFee;
    private final BigDecimal courierDeliveryFee;
    private final BigDecimal discountAmount;
    private final BigDecimal marketplaceTotalAmount;
    private final String couponCode;
    private final boolean courtesyConfirmed;
    private final String courtesyReason;
    private final UUID createdByUserId;
    private final List<OrderItemInput> items;
    private final List<OrderPaymentInput> payments;
}