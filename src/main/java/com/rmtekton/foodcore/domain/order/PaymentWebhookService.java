package com.rmtekton.foodcore.domain.order;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.InvalidCredentialsException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentWebhookService {

    private static final String ORDER_NOT_FOUND_MESSAGE = "Pedido não encontrado para o evento de pagamento informado";

    private final PaymentWebhookAuthenticator webhookAuthenticator;
    private final OrderRepository orderRepository;
    private final OrderPaymentRepository orderPaymentRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final OrderService orderService;
    private final Clock clock;

    @Transactional
    public PaymentWebhookResult processPaymentConfirmation(
            String rawGateway,
            String providedToken,
            UUID orderId,
            String rawExternalPaymentId
    ) {
        if (rawGateway == null || rawGateway.isBlank()) {
            throw new BusinessRuleException("O gateway de pagamento é obrigatório");
        }
        String normalizedGateway = rawGateway.trim().toUpperCase(Locale.ROOT);

        if (!webhookAuthenticator.isAuthorized(normalizedGateway, providedToken)) {
            throw new InvalidCredentialsException("Token de autenticação do webhook inválido ou não autorizado");
        }

        String sanitizedExternalPaymentId = (rawExternalPaymentId != null && !rawExternalPaymentId.isBlank())
                ? rawExternalPaymentId.trim()
                : null;

        if (orderId == null && sanitizedExternalPaymentId == null) {
            throw new BusinessRuleException("Informe orderId ou externalPaymentId para localizar o pedido do webhook");
        }

        Order lockedOrder = (sanitizedExternalPaymentId != null && orderId == null)
                ? orderRepository.findByPaymentGatewayAndExternalPaymentIdForUpdate(normalizedGateway, sanitizedExternalPaymentId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE))
                : orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE));

        if (lockedOrder.isCourtesy() || lockedOrder.getPaymentStatus() == PaymentStatus.WAIVED) {
            throw new BusinessRuleException("Pedidos de cortesia são isentos e não aceitam confirmação via webhook");
        }

        // Idempotência estrita: reenvios duplicados do gateway retornam 200 OK sem efeitos colaterais
        if (lockedOrder.getPaymentStatus() == PaymentStatus.PAID) {
            return PaymentWebhookResult.builder()
                    .details(orderService.loadOrderDetails(lockedOrder))
                    .alreadyProcessed(true)
                    .build();
        }

        if (lockedOrder.getStatus() == OrderStatus.CANCELLED) {
            throw new BusinessRuleException("Pedido cancelado não pode ser confirmado automaticamente via webhook");
        }

        OffsetDateTime now = OffsetDateTime.now(clock);

        if (!orderPaymentRepository.existsByOrderIdAndPaymentPhase(lockedOrder.getId(), PaymentPhase.CONFIRMED)) {
            List<OrderPayment> planned = orderPaymentRepository
                    .findAllByOrderIdOrderByCreatedAtAscIdAsc(lockedOrder.getId())
                    .stream()
                    .filter(p -> p.getPaymentPhase() == PaymentPhase.PLANNED)
                    .toList();

            List<OrderService.OrderPaymentDraft> confirmedDrafts = planned.stream()
                    .map(p -> new OrderService.OrderPaymentDraft(
                            PaymentPhase.CONFIRMED,
                            p.getPaymentMethod(),
                            p.getAmount(),
                            p.getCashReceived(),
                            p.getPixChangeAmount()
                    ))
                    .toList();

            orderService.persistOrderPayments(lockedOrder, confirmedDrafts, now);
        }

        lockedOrder.markPaymentConfirmed(
                null,
                now,
                normalizedGateway,
                sanitizedExternalPaymentId != null ? sanitizedExternalPaymentId : lockedOrder.getExternalPaymentId()
        );

        if (lockedOrder.getStatus() == OrderStatus.AWAITING_PAYMENT) {
            lockedOrder.transitionStatus(OrderStatus.CONFIRMED, null);
            orderStatusHistoryRepository.saveAndFlush(
                    OrderStatusHistory.builder()
                            .order(lockedOrder)
                            .status(OrderStatus.CONFIRMED)
                            .notes("Pagamento online confirmado via webhook (" + normalizedGateway + "); pedido liberado para a cozinha")
                            .changedByUserId(null)
                            .createdAt(now)
                            .build()
            );
        }

        orderRepository.saveAndFlush(lockedOrder);

        return PaymentWebhookResult.builder()
                .details(orderService.loadOrderDetails(lockedOrder))
                .alreadyProcessed(false)
                .build();
    }
}