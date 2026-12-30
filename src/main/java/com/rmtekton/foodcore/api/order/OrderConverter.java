package com.rmtekton.foodcore.api.order;

import com.rmtekton.foodcore.api.order.dto.CourtesySummaryResponseDTO;
import com.rmtekton.foodcore.api.order.dto.CreateInternalOrderRequestDTO;
import com.rmtekton.foodcore.api.order.dto.InternalOrderItemRequestDTO;
import com.rmtekton.foodcore.api.order.dto.OrderItemResponseDTO;
import com.rmtekton.foodcore.api.order.dto.OrderPaymentRequestDTO;
import com.rmtekton.foodcore.api.order.dto.OrderPaymentResponseDTO;
import com.rmtekton.foodcore.api.order.dto.OrderResponseDTO;
import com.rmtekton.foodcore.api.order.dto.OrderStatusHistoryResponseDTO;
import com.rmtekton.foodcore.api.order.dto.PaymentWebhookResponseDTO;
import com.rmtekton.foodcore.api.order.dto.PublicCreateOrderRequestDTO;
import com.rmtekton.foodcore.api.order.dto.PublicOrderItemRequestDTO;
import com.rmtekton.foodcore.api.order.dto.PublicOrderItemResponseDTO;
import com.rmtekton.foodcore.api.order.dto.PublicOrderStatusHistoryResponseDTO;
import com.rmtekton.foodcore.api.order.dto.PublicOrderTrackingResponseDTO;
import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.order.CancellationCategory;
import com.rmtekton.foodcore.domain.order.CourtesySummaryResult;
import com.rmtekton.foodcore.domain.order.CreateOrderCommand;
import com.rmtekton.foodcore.domain.order.FulfillmentType;
import com.rmtekton.foodcore.domain.order.Order;
import com.rmtekton.foodcore.domain.order.OrderChannel;
import com.rmtekton.foodcore.domain.order.OrderDetails;
import com.rmtekton.foodcore.domain.order.OrderItem;
import com.rmtekton.foodcore.domain.order.OrderItemInput;
import com.rmtekton.foodcore.domain.order.OrderPayment;
import com.rmtekton.foodcore.domain.order.OrderPaymentInput;
import com.rmtekton.foodcore.domain.order.OrderSearchFilter;
import com.rmtekton.foodcore.domain.order.OrderStatus;
import com.rmtekton.foodcore.domain.order.OrderStatusHistory;
import com.rmtekton.foodcore.domain.order.OrderType;
import com.rmtekton.foodcore.domain.order.PaymentMethod;
import com.rmtekton.foodcore.domain.order.PaymentStatus;
import com.rmtekton.foodcore.domain.order.PaymentWebhookResult;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Component
public class OrderConverter {

    public CreateOrderCommand toPublicCreateCommand(
            String storeCode,
            String idempotencyKey,
            PublicCreateOrderRequestDTO request
    ) {
        return CreateOrderCommand.builder()
                .storeCode(storeCode)
                .channel(OrderChannel.CASA)
                .orderType(OrderType.COMMERCIAL)
                .fulfillmentType(parseFulfillmentType(request.getFulfillmentType()))
                .publicCheckout(true)
                .idempotencyKey(idempotencyKey)
                .onlinePayment(Boolean.TRUE.equals(request.getOnlinePayment()))
                .paymentGateway(request.getPaymentGateway())
                .externalPaymentId(request.getExternalPaymentId())
                .customerName(request.getCustomerName())
                .customerPhone(request.getCustomerPhone())
                .deliveryAddress(request.getDeliveryAddress())
                .deliveryNeighborhood(request.getDeliveryNeighborhood())
                .deliveryComplement(request.getDeliveryComplement())
                .deliveryReference(request.getDeliveryReference())
                .notes(request.getNotes())
                .deliveryFee(request.getDeliveryFee())
                .couponCode(request.getCouponCode())
                .courtesyConfirmed(false)
                .items(toPublicItemInputs(request.getItems()))
                .payments(toPaymentInputs(request.getPayments()))
                .build();
    }

    public CreateOrderCommand toInternalCreateCommand(
            UUID storeId,
            String headerIdempotencyKey,
            CreateInternalOrderRequestDTO request,
            UUID operatorUserId
    ) {
        String effectiveIdempotencyKey = resolveIdempotencyKey(headerIdempotencyKey, request.getIdempotencyKey());
        OrderType resolvedOrderType = (request.getOrderType() == null || request.getOrderType().isBlank())
                ? OrderType.COMMERCIAL
                : parseOrderType(request.getOrderType());

        return CreateOrderCommand.builder()
                .storeId(storeId)
                .channel(OrderChannel.fromCode(request.getChannel()))
                .orderType(resolvedOrderType)
                .fulfillmentType(parseFulfillmentType(request.getFulfillmentType()))
                .publicCheckout(false)
                .idempotencyKey(effectiveIdempotencyKey)
                .externalOrderId(request.getExternalOrderId())
                .marketplaceOrderNumber(request.getMarketplaceOrderNumber())
                .onlinePayment(Boolean.TRUE.equals(request.getOnlinePayment()))
                .paymentGateway(request.getPaymentGateway())
                .externalPaymentId(request.getExternalPaymentId())
                .customerName(request.getCustomerName())
                .customerPhone(request.getCustomerPhone())
                .deliveryAddress(request.getDeliveryAddress())
                .deliveryNeighborhood(request.getDeliveryNeighborhood())
                .deliveryComplement(request.getDeliveryComplement())
                .deliveryReference(request.getDeliveryReference())
                .notes(request.getNotes())
                .deliveryFee(request.getDeliveryFee())
                .courierDeliveryFee(request.getCourierDeliveryFee())
                .discountAmount(request.getDiscountAmount())
                .marketplaceTotalAmount(request.getMarketplaceTotalAmount())
                .couponCode(request.getCouponCode())
                .courtesyConfirmed(Boolean.TRUE.equals(request.getCourtesyConfirmed()))
                .courtesyReason(request.getCourtesyReason())
                .createdByUserId(operatorUserId)
                .items(toInternalItemInputs(request.getItems()))
                .payments(toPaymentInputs(request.getPayments()))
                .build();
    }

    public OrderSearchFilter toSearchFilter(
            UUID storeId,
            UUID stockPoolId,
            String rawChannel,
            String rawOrderType,
            String rawFulfillmentType,
            String rawStatus,
            String rawPaymentStatus,
            Boolean pendingAccounting,
            String customerPhone,
            String deliveryNeighborhood,
            UUID productId,
            Boolean hasPromotionalItems,
            String couponCode,
            String rawCancellationCategory,
            OffsetDateTime createdFrom,
            OffsetDateTime createdTo
    ) {
        return OrderSearchFilter.builder()
                .storeId(storeId)
                .stockPoolId(stockPoolId)
                .channel(parseOptionalChannel(rawChannel))
                .orderType(parseOptionalOrderType(rawOrderType))
                .fulfillmentType(parseOptionalFulfillmentType(rawFulfillmentType))
                .status(parseOptionalOrderStatus(rawStatus))
                .paymentStatus(parseOptionalPaymentStatus(rawPaymentStatus))
                .pendingAccounting(pendingAccounting)
                .customerPhone(sanitizeOptionalFilter(customerPhone))
                .deliveryNeighborhood(sanitizeOptionalFilter(deliveryNeighborhood))
                .productId(productId)
                .hasPromotionalItems(hasPromotionalItems)
                .couponCode(sanitizeOptionalFilter(couponCode))
                .cancellationCategory(parseOptionalCancellationCategory(rawCancellationCategory))
                .createdFrom(createdFrom)
                .createdTo(createdTo)
                .build();
    }

    public List<OrderPaymentInput> toPaymentInputs(List<OrderPaymentRequestDTO> requests) {
        if (requests == null) {
            return List.of();
        }
        return requests.stream()
                .filter(Objects::nonNull)
                .map(p -> OrderPaymentInput.builder()
                        .paymentMethod(parsePaymentMethod(p.getPaymentMethod()))
                        .amount(p.getAmount())
                        .cashReceived(p.getCashReceived())
                        .build())
                .toList();
    }

    public OrderStatus parseOrderStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.isBlank()) {
            throw new BusinessRuleException("O status do pedido é obrigatório");
        }
        try {
            return OrderStatus.valueOf(rawStatus.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException(
                    "Status de pedido inválido. Valores aceitos: AWAITING_PAYMENT, CONFIRMED, PREPARING, READY_FOR_PICKUP, OUT_FOR_DELIVERY, COURIER_ARRIVED, FINALIZING_DELIVERY, COMPLETED, CANCELLED"
            );
        }
    }

    public PaymentStatus parsePaymentStatus(String rawPaymentStatus) {
        if (rawPaymentStatus == null || rawPaymentStatus.isBlank()) {
            throw new BusinessRuleException("O status financeiro é obrigatório");
        }
        try {
            return PaymentStatus.valueOf(rawPaymentStatus.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException(
                    "Status financeiro inválido. Valores aceitos: PAY_ON_DELIVERY, AWAITING_ONLINE_PAYMENT, PAID, FAILED, REFUNDED, WAIVED"
            );
        }
    }

    public CancellationCategory parseCancellationCategory(String rawCategory) {
        if (rawCategory == null || rawCategory.isBlank()) {
            throw new BusinessRuleException("A categoria do cancelamento é obrigatória");
        }
        try {
            return CancellationCategory.valueOf(rawCategory.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException(
                    "Categoria de cancelamento inválida. Valores aceitos: OUT_OF_STOCK, CUSTOMER_REQUEST, DELIVERY_ISSUE, PAYMENT_FAILED, OTHER"
            );
        }
    }

    public OrderResponseDTO toResponse(OrderDetails details) {
        Order order = details.getOrder();
        List<OrderItemResponseDTO> items = details.getItems().stream()
                .map(this::toItemResponse)
                .toList();
        List<OrderPaymentResponseDTO> payments = details.getPayments().stream()
                .map(this::toPaymentResponse)
                .toList();
        List<OrderStatusHistoryResponseDTO> history = details.getStatusHistory().stream()
                .map(this::toHistoryResponse)
                .toList();

        return OrderResponseDTO.builder()
                .id(order.getId())
                .orderNumber(order.getOrderNumber())
                .storeId(order.getStoreId())
                .stockPoolId(order.getStockPoolId())
                .channel(order.getChannel())
                .orderType(order.getOrderType())
                .fulfillmentType(order.getFulfillmentType())
                .status(order.getStatus())
                .paymentStatus(order.getPaymentStatus())
                .pendingAccounting(order.isPendingAccounting())
                .idempotencyKey(order.getIdempotencyKey())
                .externalOrderId(order.getExternalOrderId())
                .paymentGateway(order.getPaymentGateway())
                .externalPaymentId(order.getExternalPaymentId())
                .customerName(order.getCustomerName())
                .customerPhone(order.getCustomerPhone())
                .deliveryAddress(order.getDeliveryAddress())
                .deliveryNeighborhood(order.getDeliveryNeighborhood())
                .deliveryComplement(order.getDeliveryComplement())
                .deliveryReference(order.getDeliveryReference())
                .notes(order.getNotes())
                .itemsSubtotal(order.getItemsSubtotal())
                .deliveryFee(order.getDeliveryFee())
                .courierDeliveryFee(order.getCourierDeliveryFee())
                .discountAmount(order.getDiscountAmount())
                .totalAmount(order.getTotalAmount())
                .couponCode(order.getCouponCode())
                .hasPromotionalItems(order.isHasPromotionalItems())
                .containsPausedItems(order.isContainsPausedItems())
                .courtesyReason(order.getCourtesyReason())
                .stockDeducted(order.isStockDeducted())
                .stockDeductedAt(order.getStockDeductedAt())
                .trackingToken(order.getTrackingToken())
                .deliveryConfirmationCode(order.getDeliveryConfirmationCode())
                .routePosition(order.getRoutePosition())
                .liveMapAvailable(order.isLiveMapAvailable())
                .cancellationRequestStatus(order.getCancellationRequestStatus())
                .cancellationRequestedAt(order.getCancellationRequestedAt())
                .cancellationRequestReason(order.getCancellationRequestReason())
                .cancelledBy(order.getCancelledBy())
                .cancellationCategory(order.getCancellationCategory())
                .cancellationReason(order.getCancellationReason())
                .cancelledAt(order.getCancelledAt())
                .cancelledByUserId(order.getCancelledByUserId())
                .paidAt(order.getPaidAt())
                .paymentConfirmedByUserId(order.getPaymentConfirmedByUserId())
                .createdByUserId(order.getCreatedByUserId())
                .items(items)
                .payments(payments)
                .statusHistory(history)
                .createdAt(order.getCreatedAt())
                .updatedAt(order.getUpdatedAt())
                .build();
    }

    public PublicOrderTrackingResponseDTO toPublicTrackingResponse(OrderDetails details) {
        Order order = details.getOrder();
        List<PublicOrderItemResponseDTO> items = details.getItems().stream()
                .map(this::toPublicItemResponse)
                .toList();
        List<PublicOrderStatusHistoryResponseDTO> history = details.getStatusHistory().stream()
                .map(this::toPublicHistoryResponse)
                .toList();

        return PublicOrderTrackingResponseDTO.builder()
                .orderNumber(order.getOrderNumber())
                .trackingToken(order.getTrackingToken())
                .fulfillmentType(order.getFulfillmentType())
                .status(order.getStatus())
                .paymentStatus(order.getPaymentStatus())
                .routePosition(order.getRoutePosition())
                .liveMapAvailable(order.isLiveMapAvailable())
                .deliveryConfirmationCode(order.getDeliveryConfirmationCode())
                .itemsSubtotal(order.getItemsSubtotal())
                .deliveryFee(order.getDeliveryFee())
                .discountAmount(order.getDiscountAmount())
                .totalAmount(order.getTotalAmount())
                .cancellationRequestStatus(order.getCancellationRequestStatus())
                .cancelledBy(order.getCancelledBy())
                .items(items)
                .statusHistory(history)
                .createdAt(order.getCreatedAt())
                .build();
    }

    public CourtesySummaryResponseDTO toCourtesySummaryResponse(CourtesySummaryResult result) {
        return CourtesySummaryResponseDTO.builder()
                .storeId(result.getStoreId())
                .periodStart(result.getPeriodStart())
                .periodEnd(result.getPeriodEnd())
                .courtesyOrderCount(result.getCourtesyOrderCount())
                .totalItemsValue(result.getTotalItemsValue())
                .totalCourierDeliveryCost(result.getTotalCourierDeliveryCost())
                .totalCourtesyInvestment(result.getTotalCourtesyInvestment())
                .build();
    }

    public PaymentWebhookResponseDTO toWebhookResponse(PaymentWebhookResult result) {
        Order order = result.getDetails().getOrder();
        return PaymentWebhookResponseDTO.builder()
                .orderId(order.getId())
                .orderNumber(order.getOrderNumber())
                .status(order.getStatus())
                .paymentStatus(order.getPaymentStatus())
                .alreadyProcessed(result.isAlreadyProcessed())
                .build();
    }

    private List<OrderItemInput> toPublicItemInputs(List<PublicOrderItemRequestDTO> requests) {
        if (requests == null) {
            return List.of();
        }
        return requests.stream()
                .filter(Objects::nonNull)
                .map(item -> OrderItemInput.builder()
                        .primaryProductId(item.getPrimaryProductId())
                        .secondHalfProductId(item.getSecondHalfProductId())
                        .productCrustId(item.getProductCrustId())
                        .quantity(item.getQuantity() != null ? item.getQuantity() : 0)
                        .notes(item.getNotes())
                        .build())
                .toList();
    }

    private List<OrderItemInput> toInternalItemInputs(List<InternalOrderItemRequestDTO> requests) {
        if (requests == null) {
            return List.of();
        }
        return requests.stream()
                .filter(Objects::nonNull)
                .map(item -> OrderItemInput.builder()
                        .primaryProductId(item.getPrimaryProductId())
                        .secondHalfProductId(item.getSecondHalfProductId())
                        .productCrustId(item.getProductCrustId())
                        .quantity(item.getQuantity() != null ? item.getQuantity() : 0)
                        .marketplaceUnitPrice(item.getMarketplaceUnitPrice())
                        .notes(item.getNotes())
                        .build())
                .toList();
    }

    private String resolveIdempotencyKey(String headerKey, String bodyKey) {
        String cleanHeader = sanitizeOptionalFilter(headerKey);
        String cleanBody = sanitizeOptionalFilter(bodyKey);
        if (cleanHeader != null && cleanBody != null && !cleanHeader.equals(cleanBody)) {
            throw new BusinessRuleException("A chave de idempotência informada no cabeçalho diverge da informada no corpo da requisição");
        }
        return cleanHeader != null ? cleanHeader : cleanBody;
    }

    private OrderType parseOrderType(String rawOrderType) {
        try {
            return OrderType.valueOf(rawOrderType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("Tipo de pedido inválido. Valores aceitos: COMMERCIAL, COURTESY");
        }
    }

    private FulfillmentType parseFulfillmentType(String rawFulfillmentType) {
        if (rawFulfillmentType == null || rawFulfillmentType.isBlank()) {
            throw new BusinessRuleException("A modalidade do pedido é obrigatória");
        }
        try {
            return FulfillmentType.valueOf(rawFulfillmentType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("Modalidade de pedido inválida. Valores aceitos: DELIVERY, PICKUP");
        }
    }

    private PaymentMethod parsePaymentMethod(String rawMethod) {
        if (rawMethod == null || rawMethod.isBlank()) {
            throw new BusinessRuleException("A forma de pagamento é obrigatória");
        }
        try {
            return PaymentMethod.valueOf(rawMethod.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException(
                    "Forma de pagamento inválida. Valores aceitos: PIX, CREDIT_CARD, DEBIT_CARD, CASH, ONLINE_MARKETPLACE"
            );
        }
    }

    private OrderChannel parseOptionalChannel(String rawChannel) {
        return (rawChannel == null || rawChannel.isBlank()) ? null : OrderChannel.fromCode(rawChannel);
    }

    private OrderType parseOptionalOrderType(String rawOrderType) {
        return (rawOrderType == null || rawOrderType.isBlank()) ? null : parseOrderType(rawOrderType);
    }

    private FulfillmentType parseOptionalFulfillmentType(String rawFulfillmentType) {
        return (rawFulfillmentType == null || rawFulfillmentType.isBlank()) ? null : parseFulfillmentType(rawFulfillmentType);
    }

    private OrderStatus parseOptionalOrderStatus(String rawStatus) {
        return (rawStatus == null || rawStatus.isBlank()) ? null : parseOrderStatus(rawStatus);
    }

    private PaymentStatus parseOptionalPaymentStatus(String rawPaymentStatus) {
        return (rawPaymentStatus == null || rawPaymentStatus.isBlank()) ? null : parsePaymentStatus(rawPaymentStatus);
    }

    private CancellationCategory parseOptionalCancellationCategory(String rawCategory) {
        return (rawCategory == null || rawCategory.isBlank()) ? null : parseCancellationCategory(rawCategory);
    }

    private String sanitizeOptionalFilter(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return null;
        }
        return rawValue.trim();
    }

    private OrderItemResponseDTO toItemResponse(OrderItem item) {
        return OrderItemResponseDTO.builder()
                .id(item.getId())
                .primaryProductId(item.getPrimaryProductId())
                .primaryProductName(item.getPrimaryProductNameSnapshot())
                .primaryProductSku(item.getPrimaryProductSkuSnapshot())
                .primaryProductCategory(item.getPrimaryProductCategorySnapshot())
                .primaryProductPromotional(item.isPrimaryProductPromotionalSnapshot())
                .secondHalfProductId(item.getSecondHalfProductId())
                .secondHalfProductName(item.getSecondHalfProductNameSnapshot())
                .secondHalfProductSku(item.getSecondHalfProductSkuSnapshot())
                .productCrustId(item.getProductCrustId())
                .productCrustName(item.getProductCrustNameSnapshot())
                .halfAndHalf(item.isHalfAndHalf())
                .quantity(item.getQuantity())
                .unitPrice(item.getUnitPrice())
                .crustUnitPrice(item.getCrustUnitPrice())
                .lineTotal(item.getLineTotal())
                .notes(item.getNotes())
                .build();
    }

    private OrderPaymentResponseDTO toPaymentResponse(OrderPayment payment) {
        return OrderPaymentResponseDTO.builder()
                .id(payment.getId())
                .paymentPhase(payment.getPaymentPhase())
                .paymentMethod(payment.getPaymentMethod())
                .amount(payment.getAmount())
                .cashReceived(payment.getCashReceived())
                .pixChangeAmount(payment.getPixChangeAmount())
                .createdAt(payment.getCreatedAt())
                .build();
    }

    private OrderStatusHistoryResponseDTO toHistoryResponse(OrderStatusHistory entry) {
        return OrderStatusHistoryResponseDTO.builder()
                .id(entry.getId())
                .status(entry.getStatus())
                .notes(entry.getNotes())
                .changedByUserId(entry.getChangedByUserId())
                .createdAt(entry.getCreatedAt())
                .build();
    }

    private PublicOrderItemResponseDTO toPublicItemResponse(OrderItem item) {
        return PublicOrderItemResponseDTO.builder()
                .primaryProductName(item.getPrimaryProductNameSnapshot())
                .secondHalfProductName(item.getSecondHalfProductNameSnapshot())
                .productCrustName(item.getProductCrustNameSnapshot())
                .halfAndHalf(item.isHalfAndHalf())
                .quantity(item.getQuantity())
                .unitPrice(item.getUnitPrice())
                .crustUnitPrice(item.getCrustUnitPrice())
                .lineTotal(item.getLineTotal())
                .notes(item.getNotes())
                .build();
    }

    private PublicOrderStatusHistoryResponseDTO toPublicHistoryResponse(OrderStatusHistory entry) {
        return PublicOrderStatusHistoryResponseDTO.builder()
                .status(entry.getStatus())
                .notes(entry.getNotes())
                .createdAt(entry.getCreatedAt())
                .build();
    }
}