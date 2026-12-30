package com.rmtekton.foodcore.api.order;

import com.rmtekton.foodcore.api.order.dto.CreateInternalOrderRequestDTO;
import com.rmtekton.foodcore.api.order.dto.InternalOrderItemRequestDTO;
import com.rmtekton.foodcore.api.order.dto.OrderPaymentRequestDTO;
import com.rmtekton.foodcore.api.order.dto.OrderResponseDTO;
import com.rmtekton.foodcore.api.order.dto.PublicCreateOrderRequestDTO;
import com.rmtekton.foodcore.api.order.dto.PublicOrderItemRequestDTO;
import com.rmtekton.foodcore.api.order.dto.PublicOrderTrackingResponseDTO;
import com.rmtekton.foodcore.domain.catalog.ProductCategory;
import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.order.CancellationCategory;
import com.rmtekton.foodcore.domain.order.CreateOrderCommand;
import com.rmtekton.foodcore.domain.order.FulfillmentType;
import com.rmtekton.foodcore.domain.order.Order;
import com.rmtekton.foodcore.domain.order.OrderChannel;
import com.rmtekton.foodcore.domain.order.OrderDetails;
import com.rmtekton.foodcore.domain.order.OrderItem;
import com.rmtekton.foodcore.domain.order.OrderPayment;
import com.rmtekton.foodcore.domain.order.OrderStatus;
import com.rmtekton.foodcore.domain.order.OrderStatusHistory;
import com.rmtekton.foodcore.domain.order.OrderType;
import com.rmtekton.foodcore.domain.order.PaymentMethod;
import com.rmtekton.foodcore.domain.order.PaymentPhase;
import com.rmtekton.foodcore.domain.order.PaymentStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderConverterTest {

    private final OrderConverter converter = new OrderConverter();

    @Test
    @DisplayName("Deve converter checkout público travando canal CASA, tipo COMMERCIAL e publicCheckout=true")
    void shouldBuildLockedPublicCreateCommand() {
        UUID productId = UUID.randomUUID();
        PublicCreateOrderRequestDTO dto = PublicCreateOrderRequestDTO.builder()
                .fulfillmentType("  delivery ")
                .onlinePayment(true)
                .customerName("Ana Costa")
                .customerPhone("81999991111")
                .deliveryAddress("Rua A, 10")
                .deliveryNeighborhood("Piedade")
                .items(List.of(PublicOrderItemRequestDTO.builder()
                        .primaryProductId(productId)
                        .quantity(2)
                        .build()))
                .payments(List.of(OrderPaymentRequestDTO.builder()
                        .paymentMethod(" pix ")
                        .amount(new BigDecimal("100.00"))
                        .build()))
                .build();

        CreateOrderCommand command = converter.toPublicCreateCommand("BELLA", "idem-123", dto);

        assertThat(command.getStoreCode()).isEqualTo("BELLA");
        assertThat(command.getChannel()).isEqualTo(OrderChannel.CASA);
        assertThat(command.getOrderType()).isEqualTo(OrderType.COMMERCIAL);
        assertThat(command.getFulfillmentType()).isEqualTo(FulfillmentType.DELIVERY);
        assertThat(command.isPublicCheckout()).isTrue();
        assertThat(command.isCourtesyConfirmed()).isFalse();
        assertThat(command.getIdempotencyKey()).isEqualTo("idem-123");
        assertThat(command.getPayments()).hasSize(1);
        assertThat(command.getPayments().get(0).getPaymentMethod()).isEqualTo(PaymentMethod.PIX);
    }

    @Test
    @DisplayName("Deve converter canal 99FOOD e rejeitar chaves de idempotência divergentes entre header e body")
    void shouldParse99FoodAndRejectConflictingIdempotencyKeys() {
        UUID storeId = UUID.randomUUID();
        UUID operatorId = UUID.randomUUID();

        CreateInternalOrderRequestDTO dto99 = CreateInternalOrderRequestDTO.builder()
                .channel(" 99food ")
                .fulfillmentType("DELIVERY")
                .externalOrderId("99-ext-1")
                .marketplaceOrderNumber("9901")
                .customerName("Carlos")
                .customerPhone("81988880000")
                .deliveryAddress("Rua B, 20")
                .deliveryNeighborhood("Candeias")
                .items(List.of(InternalOrderItemRequestDTO.builder()
                        .primaryProductId(UUID.randomUUID())
                        .quantity(1)
                        .marketplaceUnitPrice(new BigDecimal("55.00"))
                        .build()))
                .build();

        CreateOrderCommand command = converter.toInternalCreateCommand(storeId, null, dto99, operatorId);
        assertThat(command.getChannel()).isEqualTo(OrderChannel.NINETY_NINE_FOOD);
        assertThat(command.getChannel().getCode()).isEqualTo("99FOOD");
        assertThat(command.getOrderType()).isEqualTo(OrderType.COMMERCIAL);

        CreateInternalOrderRequestDTO conflictDto = CreateInternalOrderRequestDTO.builder()
                .channel("CASA")
                .fulfillmentType("PICKUP")
                .idempotencyKey("body-key")
                .customerName("Carlos")
                .customerPhone("81988880000")
                .items(List.of(InternalOrderItemRequestDTO.builder()
                        .primaryProductId(UUID.randomUUID())
                        .quantity(1)
                        .build()))
                .build();

        assertThatThrownBy(() -> converter.toInternalCreateCommand(storeId, "header-key", conflictDto, operatorId))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("diverge");
    }

    @Test
    @DisplayName("Deve projetar flags derivadas pendingAccounting e liveMapAvailable nos DTOs interno e público")
    void shouldMapDerivedFlagsToInternalAndPublicResponses() {
        UUID orderId = UUID.randomUUID();
        UUID trackingToken = UUID.randomUUID();

        Order order = Order.builder()
                .id(orderId)
                .orderNumber("1001")
                .storeId(UUID.randomUUID())
                .stockPoolId(UUID.randomUUID())
                .channel(OrderChannel.CASA)
                .orderType(OrderType.COMMERCIAL)
                .fulfillmentType(FulfillmentType.DELIVERY)
                .status(OrderStatus.OUT_FOR_DELIVERY)
                .paymentStatus(PaymentStatus.PAY_ON_DELIVERY)
                .routePosition(1)
                .trackingToken(trackingToken)
                .deliveryConfirmationCode("7391")
                .itemsSubtotal(new BigDecimal("50.00"))
                .deliveryFee(new BigDecimal("8.00"))
                .courierDeliveryFee(new BigDecimal("8.00"))
                .discountAmount(new BigDecimal("0.00"))
                .totalAmount(new BigDecimal("58.00"))
                .build();

        OrderItem item = OrderItem.builder()
                .id(UUID.randomUUID())
                .order(order)
                .primaryProductId(UUID.randomUUID())
                .primaryProductNameSnapshot("Calabresa G")
                .primaryProductSkuSnapshot("PIZ-CAL")
                .primaryProductCategorySnapshot(ProductCategory.SAVORY_PIZZA)
                .quantity(1)
                .unitPrice(new BigDecimal("50.00"))
                .crustUnitPrice(new BigDecimal("0.00"))
                .lineTotal(new BigDecimal("50.00"))
                .build();

        OrderPayment payment = OrderPayment.builder()
                .id(UUID.randomUUID())
                .order(order)
                .paymentPhase(PaymentPhase.PLANNED)
                .paymentMethod(PaymentMethod.CASH)
                .amount(new BigDecimal("58.00"))
                .cashReceived(new BigDecimal("60.00"))
                .pixChangeAmount(new BigDecimal("2.00"))
                .build();

        OrderStatusHistory history = OrderStatusHistory.builder()
                .id(UUID.randomUUID())
                .order(order)
                .status(OrderStatus.OUT_FOR_DELIVERY)
                .notes("Saiu para entrega (1º da rota)")
                .changedByUserId(UUID.randomUUID())
                .build();

        OrderDetails details = OrderDetails.builder()
                .order(order)
                .items(List.of(item))
                .payments(List.of(payment))
                .statusHistory(List.of(history))
                .build();

        OrderResponseDTO internal = converter.toResponse(details);
        PublicOrderTrackingResponseDTO tracking = converter.toPublicTrackingResponse(details);

        assertThat(internal.isLiveMapAvailable()).isTrue();
        assertThat(internal.isPendingAccounting()).isFalse();
        assertThat(internal.getPayments()).hasSize(1);
        assertThat(internal.getPayments().get(0).getPixChangeAmount()).isEqualTo(new BigDecimal("2.00"));

        assertThat(tracking.getTrackingToken()).isEqualTo(trackingToken);
        assertThat(tracking.isLiveMapAvailable()).isTrue();
        assertThat(tracking.getDeliveryConfirmationCode()).isEqualTo("7391");
        assertThat(tracking.getItems()).hasSize(1);
        assertThat(tracking.getStatusHistory()).hasSize(1);
    }

    @Test
    @DisplayName("Deve lançar BusinessRuleException para strings de enum inválidas")
    void shouldThrowBusinessRuleExceptionForInvalidEnums() {
        assertThatThrownBy(() -> converter.parseOrderStatus("INVALID"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> converter.parsePaymentStatus("FREE"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> converter.parseCancellationCategory("UNKNOWN"))
                .isInstanceOf(BusinessRuleException.class);
        assertThat(converter.parseCancellationCategory(" out_of_stock "))
                .isEqualTo(CancellationCategory.OUT_OF_STOCK);
    }
}