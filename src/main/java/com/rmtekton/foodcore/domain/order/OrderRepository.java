package com.rmtekton.foodcore.domain.order;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {

    @Query(value = "SELECT nextval('seq_casa_order_number')", nativeQuery = true)
    Long nextCasaOrderNumber();

    Optional<Order> findByStoreIdAndIdempotencyKey(UUID storeId, String idempotencyKey);

    Optional<Order> findByStoreIdAndChannelAndExternalOrderId(UUID storeId, OrderChannel channel, String externalOrderId);

    Optional<Order> findByTrackingToken(UUID trackingToken);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :orderId")
    Optional<Order> findByIdForUpdate(@Param("orderId") UUID orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.trackingToken = :trackingToken")
    Optional<Order> findByTrackingTokenForUpdate(@Param("trackingToken") UUID trackingToken);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.paymentGateway = :paymentGateway AND o.externalPaymentId = :externalPaymentId")
    Optional<Order> findByPaymentGatewayAndExternalPaymentIdForUpdate(
            @Param("paymentGateway") String paymentGateway,
            @Param("externalPaymentId") String externalPaymentId
    );
}