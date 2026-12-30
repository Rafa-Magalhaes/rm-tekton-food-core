package com.rmtekton.foodcore.domain.order;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.user.User;
import com.rmtekton.foodcore.domain.user.UserRepository;
import com.rmtekton.foodcore.domain.user.UserRole;
import com.rmtekton.foodcore.infrastructure.config.TimeConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderPaymentServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-30T23:30:00Z");

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderPaymentRepository orderPaymentRepository;
    @Mock
    private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private OrderService orderService;

    private OrderPaymentService orderPaymentService;
    private UUID operatorId;
    private User operator;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_INSTANT, TimeConfig.BUSINESS_ZONE_ID);
        orderPaymentService = new OrderPaymentService(
                orderRepository,
                orderPaymentRepository,
                orderStatusHistoryRepository,
                userRepository,
                orderService,
                fixedClock
        );
        operatorId = UUID.randomUUID();
        operator = User.builder().id(operatorId).name("Operador").email("op@rmtekton.com").role(UserRole.USER).active(true).build();
    }

    @Test
    @DisplayName("Deve confirmar pagamento conforme planejado (1 clique), gravar fase CONFIRMED e mudar pedido para PAID")
    void shouldConfirmPaymentAsPlannedAndMarkOrderPaid() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId).orderNumber("1001").channel(OrderChannel.CASA).orderType(OrderType.COMMERCIAL)
                .status(OrderStatus.COMPLETED).paymentStatus(PaymentStatus.PAY_ON_DELIVERY)
                .totalAmount(new BigDecimal("58.00")).build();

        OrderPayment planned = OrderPayment.builder()
                .order(order).paymentPhase(PaymentPhase.PLANNED).paymentMethod(PaymentMethod.PIX)
                .amount(new BigDecimal("58.00")).pixChangeAmount(new BigDecimal("0.00")).build();

        when(userRepository.findByIdAndActiveTrue(operatorId)).thenReturn(Optional.of(operator));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderPaymentRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(orderId)).thenReturn(List.of(planned));
        when(orderRepository.saveAndFlush(order)).thenReturn(order);
        when(orderService.loadOrderDetails(order)).thenReturn(OrderDetails.builder().order(order).build());

        OrderDetails result = orderPaymentService.confirmPayment(orderId, true, List.of(), operatorId);

        assertThat(result.getOrder().getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(result.getOrder().getPaymentConfirmedByUserId()).isEqualTo(operatorId);
        assertThat(result.getOrder().isPendingAccounting()).isFalse();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<OrderService.OrderPaymentDraft>> draftsCaptor = ArgumentCaptor.forClass(List.class);
        verify(orderService).persistOrderPayments(eq(order), draftsCaptor.capture(), any());
        assertThat(draftsCaptor.getValue()).hasSize(1);
        assertThat(draftsCaptor.getValue().get(0).paymentPhase()).isEqualTo(PaymentPhase.CONFIRMED);
    }

    @Test
    @DisplayName("Deve promover AWAITING_PAYMENT para CONFIRMED ao confirmar pagamento manualmente na base")
    void shouldPromoteAwaitingPaymentToConfirmedOnManualConfirmation() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId).orderNumber("1002").channel(OrderChannel.CASA).orderType(OrderType.COMMERCIAL)
                .status(OrderStatus.AWAITING_PAYMENT).paymentStatus(PaymentStatus.AWAITING_ONLINE_PAYMENT)
                .totalAmount(new BigDecimal("50.00")).build();

        List<OrderPaymentInput> realPayments = List.of(
                OrderPaymentInput.builder().paymentMethod(PaymentMethod.PIX).amount(new BigDecimal("50.00")).build()
        );
        List<OrderService.OrderPaymentDraft> validatedDrafts = List.of(
                new OrderService.OrderPaymentDraft(PaymentPhase.CONFIRMED, PaymentMethod.PIX, new BigDecimal("50.00"), null, new BigDecimal("0.00"))
        );

        when(userRepository.findByIdAndActiveTrue(operatorId)).thenReturn(Optional.of(operator));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderService.validatePaymentEntries(OrderChannel.CASA, realPayments, new BigDecimal("50.00"), PaymentPhase.CONFIRMED))
                .thenReturn(validatedDrafts);
        when(orderRepository.saveAndFlush(order)).thenReturn(order);
        when(orderStatusHistoryRepository.saveAndFlush(any(OrderStatusHistory.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderService.loadOrderDetails(order)).thenReturn(OrderDetails.builder().order(order).build());

        OrderDetails result = orderPaymentService.confirmPayment(orderId, false, realPayments, operatorId);

        assertThat(result.getOrder().getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(result.getOrder().getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        verify(orderStatusHistoryRepository).saveAndFlush(any(OrderStatusHistory.class));
    }

    @Test
    @DisplayName("Deve permitir REFUNDED manual somente para pedidos PAID e bloquear para cortesia ou não pagos")
    void shouldEnforceManualRefundRules() {
        UUID orderId = UUID.randomUUID();
        Order paidOrder = Order.builder()
                .id(orderId).orderNumber("1003").orderType(OrderType.COMMERCIAL)
                .status(OrderStatus.CANCELLED).paymentStatus(PaymentStatus.PAID).build();

        when(userRepository.findByIdAndActiveTrue(operatorId)).thenReturn(Optional.of(operator));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(paidOrder));
        when(orderRepository.saveAndFlush(paidOrder)).thenReturn(paidOrder);
        when(orderStatusHistoryRepository.saveAndFlush(any(OrderStatusHistory.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderService.loadOrderDetails(paidOrder)).thenReturn(OrderDetails.builder().order(paidOrder).build());

        OrderDetails refunded = orderPaymentService.updateManualPaymentStatus(
                orderId, PaymentStatus.REFUNDED, "PIX devolvido pelo gestor", operatorId
        );
        assertThat(refunded.getOrder().getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);

        // Pedido ainda não pago não pode ser estornado
        Order unpaidOrder = Order.builder()
                .id(orderId).orderType(OrderType.COMMERCIAL)
                .status(OrderStatus.CONFIRMED).paymentStatus(PaymentStatus.PAY_ON_DELIVERY).build();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(unpaidOrder));

        assertThatThrownBy(() -> orderPaymentService.updateManualPaymentStatus(
                orderId, PaymentStatus.REFUNDED, "Tentativa indevida", operatorId
        ))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("PAID");

        // Pedido cortesia rejeita confirmação de pagamento
        Order courtesy = Order.builder()
                .id(orderId).orderType(OrderType.COURTESY)
                .status(OrderStatus.CONFIRMED).paymentStatus(PaymentStatus.WAIVED).build();
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(courtesy));

        assertThatThrownBy(() -> orderPaymentService.confirmPayment(orderId, true, List.of(), operatorId))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("cortesia");
    }
}