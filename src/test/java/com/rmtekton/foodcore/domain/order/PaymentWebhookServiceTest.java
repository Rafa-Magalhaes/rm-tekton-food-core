package com.rmtekton.foodcore.domain.order;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.InvalidCredentialsException;
import com.rmtekton.foodcore.infrastructure.config.TimeConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentWebhookServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-30T23:45:00Z");

    @Mock
    private PaymentWebhookAuthenticator webhookAuthenticator;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderPaymentRepository orderPaymentRepository;
    @Mock
    private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Mock
    private OrderService orderService;

    private PaymentWebhookService paymentWebhookService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_INSTANT, TimeConfig.BUSINESS_ZONE_ID);
        paymentWebhookService = new PaymentWebhookService(
                webhookAuthenticator,
                orderRepository,
                orderPaymentRepository,
                orderStatusHistoryRepository,
                orderService,
                fixedClock
        );
    }

    @Test
    @DisplayName("Deve confirmar pagamento online via webhook Asaas promovendo AWAITING_PAYMENT para CONFIRMED e responder idempotentemente no reenvio")
    void shouldConfirmOnlinePaymentAndHandleIdempotentRetry() {
        UUID orderId = UUID.randomUUID();
        Order order = Order.builder()
                .id(orderId).orderNumber("1050").channel(OrderChannel.CASA).orderType(OrderType.COMMERCIAL)
                .status(OrderStatus.AWAITING_PAYMENT).paymentStatus(PaymentStatus.AWAITING_ONLINE_PAYMENT)
                .paymentGateway("ASAAS").externalPaymentId("pay_asaas_999")
                .totalAmount(new BigDecimal("65.00")).build();

        OrderPayment planned = OrderPayment.builder()
                .order(order).paymentPhase(PaymentPhase.PLANNED).paymentMethod(PaymentMethod.PIX)
                .amount(new BigDecimal("65.00")).pixChangeAmount(new BigDecimal("0.00")).build();

        when(webhookAuthenticator.isAuthorized("ASAAS", "token-ok")).thenReturn(true);
        when(orderRepository.findByPaymentGatewayAndExternalPaymentIdForUpdate("ASAAS", "pay_asaas_999"))
                .thenReturn(Optional.of(order));
        when(orderPaymentRepository.existsByOrderIdAndPaymentPhase(orderId, PaymentPhase.CONFIRMED)).thenReturn(false);
        when(orderPaymentRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(orderId)).thenReturn(List.of(planned));
        when(orderRepository.saveAndFlush(order)).thenReturn(order);
        when(orderStatusHistoryRepository.saveAndFlush(any(OrderStatusHistory.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderService.loadOrderDetails(order)).thenReturn(OrderDetails.builder().order(order).build());

        PaymentWebhookResult first = paymentWebhookService.processPaymentConfirmation(
                "asaas", "token-ok", null, "pay_asaas_999"
        );

        assertThat(first.isAlreadyProcessed()).isFalse();
        assertThat(first.getDetails().getOrder().getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(first.getDetails().getOrder().getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        verify(orderService).persistOrderPayments(eq(order), anyList(), any());

        // Reenvio duplicado do Asaas -> idempotente (alreadyProcessed = true)
        PaymentWebhookResult retry = paymentWebhookService.processPaymentConfirmation(
                "asaas", "token-ok", null, "pay_asaas_999"
        );

        assertThat(retry.isAlreadyProcessed()).isTrue();
        verify(orderRepository).saveAndFlush(order); // chamado apenas 1 vez
    }

    @Test
    @DisplayName("Deve lançar InvalidCredentialsException (401) quando token do webhook for inválido e bloquear pedido cancelado")
    void shouldRejectUnauthorizedWebhookAndCancelledOrders() {
        when(webhookAuthenticator.isAuthorized("ASAAS", "token-errado")).thenReturn(false);

        assertThatThrownBy(() -> paymentWebhookService.processPaymentConfirmation(
                "asaas", "token-errado", UUID.randomUUID(), null
        )).isInstanceOf(InvalidCredentialsException.class);

        verify(orderRepository, never()).findByIdForUpdate(any());

        UUID cancelledId = UUID.randomUUID();
        Order cancelled = Order.builder()
                .id(cancelledId).orderType(OrderType.COMMERCIAL)
                .status(OrderStatus.CANCELLED).paymentStatus(PaymentStatus.AWAITING_ONLINE_PAYMENT).build();

        when(webhookAuthenticator.isAuthorized("ASAAS", "token-ok")).thenReturn(true);
        when(orderRepository.findByIdForUpdate(cancelledId)).thenReturn(Optional.of(cancelled));

        assertThatThrownBy(() -> paymentWebhookService.processPaymentConfirmation(
                "asaas", "token-ok", cancelledId, null
        ))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("cancelado");
    }
}