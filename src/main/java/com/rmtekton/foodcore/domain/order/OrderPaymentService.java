package com.rmtekton.foodcore.domain.order;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderPaymentService {

    private static final String ORDER_NOT_FOUND_MESSAGE = "Pedido não encontrado";
    private static final String OPERATOR_NOT_FOUND_MESSAGE = "Operador responsável não encontrado";

    private final OrderRepository orderRepository;
    private final OrderPaymentRepository orderPaymentRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final UserRepository userRepository;
    private final OrderService orderService;
    private final Clock clock;

    @Transactional
    public OrderDetails confirmPayment(
            UUID orderId,
            boolean confirmAsPlanned,
            List<OrderPaymentInput> confirmedPayments,
            UUID actorUserId
    ) {
        if (orderId == null) {
            throw new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE);
        }
        validateActiveOperator(actorUserId);

        Order lockedOrder = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE));

        if (lockedOrder.isCourtesy() || lockedOrder.getPaymentStatus() == PaymentStatus.WAIVED) {
            throw new BusinessRuleException("Pedidos de cortesia são isentos de pagamento");
        }
        if (lockedOrder.getStatus() == OrderStatus.CANCELLED) {
            throw new BusinessRuleException("Não é possível confirmar pagamento de um pedido cancelado");
        }
        if (lockedOrder.getPaymentStatus() == PaymentStatus.PAID) {
            throw new BusinessRuleException("O pagamento deste pedido já foi confirmado");
        }
        if (lockedOrder.getPaymentStatus() == PaymentStatus.REFUNDED) {
            throw new BusinessRuleException("Não é possível confirmar pagamento de um pedido já estornado");
        }

        List<OrderService.OrderPaymentDraft> confirmedDrafts;
        if (confirmAsPlanned) {
            if (confirmedPayments != null && !confirmedPayments.isEmpty()) {
                throw new BusinessRuleException("Ao confirmar conforme planejado, não informe uma nova lista de parcelas");
            }
            List<OrderPayment> planned = orderPaymentRepository
                    .findAllByOrderIdOrderByCreatedAtAscIdAsc(lockedOrder.getId())
                    .stream()
                    .filter(p -> p.getPaymentPhase() == PaymentPhase.PLANNED)
                    .toList();
            if (planned.isEmpty()) {
                throw new BusinessRuleException("Este pedido não possui parcelas planejadas para confirmação rápida");
            }
            confirmedDrafts = planned.stream()
                    .map(p -> new OrderService.OrderPaymentDraft(
                            PaymentPhase.CONFIRMED,
                            p.getPaymentMethod(),
                            p.getAmount(),
                            p.getCashReceived(),
                            p.getPixChangeAmount()
                    ))
                    .toList();
        } else {
            confirmedDrafts = orderService.validatePaymentEntries(
                    lockedOrder.getChannel(),
                    confirmedPayments,
                    lockedOrder.getTotalAmount(),
                    PaymentPhase.CONFIRMED
            );
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        orderService.persistOrderPayments(lockedOrder, confirmedDrafts, now);

        String gateway = lockedOrder.getPaymentGateway() != null ? lockedOrder.getPaymentGateway() : "MANUAL";
        lockedOrder.markPaymentConfirmed(actorUserId, now, gateway, lockedOrder.getExternalPaymentId());

        if (lockedOrder.getStatus() == OrderStatus.AWAITING_PAYMENT) {
            lockedOrder.transitionStatus(OrderStatus.CONFIRMED, null);
            orderStatusHistoryRepository.saveAndFlush(
                    OrderStatusHistory.builder()
                            .order(lockedOrder)
                            .status(OrderStatus.CONFIRMED)
                            .notes("Pagamento confirmado manualmente; pedido liberado para a cozinha")
                            .changedByUserId(actorUserId)
                            .createdAt(now)
                            .build()
            );
        }

        orderRepository.saveAndFlush(lockedOrder);
        return orderService.loadOrderDetails(lockedOrder);
    }

    @Transactional
    public OrderDetails updateManualPaymentStatus(
            UUID orderId,
            PaymentStatus targetPaymentStatus,
            String rawReason,
            UUID adminUserId
    ) {
        if (orderId == null) {
            throw new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE);
        }
        if (targetPaymentStatus != PaymentStatus.REFUNDED && targetPaymentStatus != PaymentStatus.FAILED) {
            throw new BusinessRuleException("A alteração manual de status financeiro aceita apenas REFUNDED ou FAILED");
        }
        if (rawReason == null || rawReason.isBlank()) {
            throw new BusinessRuleException("O motivo da alteração de status financeiro é obrigatório");
        }
        validateActiveOperator(adminUserId);

        Order lockedOrder = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE));

        if (lockedOrder.isCourtesy() || lockedOrder.getPaymentStatus() == PaymentStatus.WAIVED) {
            throw new BusinessRuleException("Pedidos de cortesia são isentos e não aceitam estorno ou falha de pagamento");
        }

        if (targetPaymentStatus == PaymentStatus.REFUNDED) {
            if (lockedOrder.getPaymentStatus() != PaymentStatus.PAID) {
                throw new BusinessRuleException("Somente pedidos com pagamento confirmado (PAID) podem ser marcados como estornados (REFUNDED)");
            }
        } else {
            if (lockedOrder.getPaymentStatus() == PaymentStatus.PAID
                    || lockedOrder.getPaymentStatus() == PaymentStatus.REFUNDED) {
                throw new BusinessRuleException("Não é possível marcar como FAILED um pedido já pago ou estornado");
            }
        }

        lockedOrder.changePaymentStatus(targetPaymentStatus);
        orderRepository.saveAndFlush(lockedOrder);

        orderStatusHistoryRepository.saveAndFlush(
                OrderStatusHistory.builder()
                        .order(lockedOrder)
                        .status(lockedOrder.getStatus())
                        .notes("Status financeiro alterado manualmente para " + targetPaymentStatus.name() + ": " + rawReason.trim())
                        .changedByUserId(adminUserId)
                        .createdAt(OffsetDateTime.now(clock))
                        .build()
        );

        return orderService.loadOrderDetails(lockedOrder);
    }

    private void validateActiveOperator(UUID userId) {
        if (userId == null || userRepository.findByIdAndActiveTrue(userId).isEmpty()) {
            throw new ResourceNotFoundException(OPERATOR_NOT_FOUND_MESSAGE);
        }
    }
}