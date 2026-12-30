package com.rmtekton.foodcore.domain.order;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OrderPaymentRepository extends JpaRepository<OrderPayment, UUID> {

    List<OrderPayment> findAllByOrderIdOrderByCreatedAtAscIdAsc(UUID orderId);

    List<OrderPayment> findAllByOrderIdInOrderByCreatedAtAscIdAsc(List<UUID> orderIds);

    boolean existsByOrderIdAndPaymentPhase(UUID orderId, PaymentPhase paymentPhase);
}