package com.rmtekton.foodcore.domain.order;

import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.infrastructure.config.TimeConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "orders")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Order {

    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "order_number", nullable = false, updatable = false, length = 40)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(name = "store_id", insertable = false, updatable = false)
    private UUID storeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_pool_id", nullable = false)
    private StockPool stockPool;

    @Column(name = "stock_pool_id", insertable = false, updatable = false)
    private UUID stockPoolId;

    @Convert(converter = OrderChannelConverter.class)
    @Column(name = "channel", nullable = false, updatable = false, length = 20)
    private OrderChannel channel;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "order_type", nullable = false, updatable = false, length = 20)
    private OrderType orderType = OrderType.COMMERCIAL;

    @Enumerated(EnumType.STRING)
    @Column(name = "fulfillment_type", nullable = false, updatable = false, length = 20)
    private FulfillmentType fulfillmentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private OrderStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 30)
    private PaymentStatus paymentStatus;

    @Column(name = "idempotency_key", updatable = false, length = 120)
    private String idempotencyKey;

    @Column(name = "external_order_id", updatable = false, length = 120)
    private String externalOrderId;

    @Column(name = "payment_gateway", length = 30)
    private String paymentGateway;

    @Column(name = "external_payment_id", length = 120)
    private String externalPaymentId;

    @Column(name = "customer_name", nullable = false, length = 120)
    private String customerName;

    @Column(name = "customer_phone", nullable = false, length = 20)
    private String customerPhone;

    @Column(name = "delivery_address", length = 255)
    private String deliveryAddress;

    @Column(name = "delivery_neighborhood", length = 120)
    private String deliveryNeighborhood;

    @Column(name = "delivery_complement", length = 120)
    private String deliveryComplement;

    @Column(name = "delivery_reference", length = 255)
    private String deliveryReference;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "items_subtotal", nullable = false, precision = 10, scale = 2)
    private BigDecimal itemsSubtotal;

    @Builder.Default
    @Column(name = "delivery_fee", nullable = false, precision = 10, scale = 2)
    private BigDecimal deliveryFee = ZERO_MONEY;

    @Builder.Default
    @Column(name = "courier_delivery_fee", nullable = false, precision = 10, scale = 2)
    private BigDecimal courierDeliveryFee = ZERO_MONEY;

    @Builder.Default
    @Column(name = "discount_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal discountAmount = ZERO_MONEY;

    @Column(name = "total_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "coupon_code", length = 60)
    private String couponCode;

    @Builder.Default
    @Column(name = "has_promotional_items", nullable = false)
    private boolean hasPromotionalItems = false;

    @Builder.Default
    @Column(name = "contains_paused_items", nullable = false)
    private boolean containsPausedItems = false;

    @Column(name = "courtesy_reason", length = 255)
    private String courtesyReason;

    @Builder.Default
    @Column(name = "stock_deducted", nullable = false)
    private boolean stockDeducted = false;

    @Column(name = "stock_deducted_at")
    private OffsetDateTime stockDeductedAt;

    @Column(name = "tracking_token", updatable = false)
    private UUID trackingToken;

    @Column(name = "delivery_confirmation_code", updatable = false, length = 4)
    private String deliveryConfirmationCode;

    @Column(name = "route_position")
    private Integer routePosition;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "cancellation_request_status", nullable = false, length = 20)
    private CancellationRequestStatus cancellationRequestStatus = CancellationRequestStatus.NONE;

    @Column(name = "cancellation_requested_at")
    private OffsetDateTime cancellationRequestedAt;

    @Column(name = "cancellation_request_reason", length = 255)
    private String cancellationRequestReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancelled_by", length = 20)
    private CancellationOrigin cancelledBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancellation_category", length = 30)
    private CancellationCategory cancellationCategory;

    @Column(name = "cancellation_reason", length = 255)
    private String cancellationReason;

    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;

    @Column(name = "cancelled_by_user_id")
    private UUID cancelledByUserId;

    @Column(name = "paid_at")
    private OffsetDateTime paidAt;

    @Column(name = "payment_confirmed_by_user_id")
    private UUID paymentConfirmedByUserId;

    @Column(name = "created_by_user_id", updatable = false)
    private UUID createdByUserId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Builder.Default
    @OneToMany(mappedBy = "order", fetch = FetchType.LAZY)
    private List<OrderItem> items = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "order", fetch = FetchType.LAZY)
    private List<OrderPayment> payments = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "order", fetch = FetchType.LAZY)
    private List<OrderStatusHistory> statusHistory = new ArrayList<>();

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now(TimeConfig.BUSINESS_ZONE_ID);
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = OffsetDateTime.now(TimeConfig.BUSINESS_ZONE_ID);
    }

    public UUID getStoreId() {
        return this.storeId != null
                ? this.storeId
                : (this.store != null ? this.store.getId() : null);
    }

    public UUID getStockPoolId() {
        return this.stockPoolId != null
                ? this.stockPoolId
                : (this.stockPool != null ? this.stockPool.getId() : null);
    }

    public boolean isCourtesy() {
        return this.orderType == OrderType.COURTESY;
    }

    public boolean isLiveMapAvailable() {
        return this.fulfillmentType == FulfillmentType.DELIVERY
                && this.routePosition != null
                && this.routePosition == 1
                && (this.status == OrderStatus.OUT_FOR_DELIVERY
                || this.status == OrderStatus.COURIER_ARRIVED
                || this.status == OrderStatus.FINALIZING_DELIVERY);
    }

    public boolean isPendingAccounting() {
        return this.status == OrderStatus.COMPLETED
                && this.paymentStatus == PaymentStatus.PAY_ON_DELIVERY;
    }

    public void transitionStatus(OrderStatus newStatus, Integer newRoutePosition) {
        this.status = newStatus;
        if (newRoutePosition != null) {
            this.routePosition = newRoutePosition;
        }
    }

    public void markStockDeducted(OffsetDateTime deductedAt) {
        this.stockDeducted = true;
        this.stockDeductedAt = deductedAt;
    }

    public void requestCancellation(String reason, OffsetDateTime requestedAt) {
        this.cancellationRequestStatus = CancellationRequestStatus.PENDING;
        this.cancellationRequestReason = reason;
        this.cancellationRequestedAt = requestedAt;
    }

    public void rejectCancellationRequest() {
        this.cancellationRequestStatus = CancellationRequestStatus.REJECTED;
    }

    public void markCancelled(
            CancellationOrigin origin,
            CancellationCategory category,
            String reason,
            UUID cancelledByUserId,
            OffsetDateTime cancelledAt
    ) {
        this.status = OrderStatus.CANCELLED;
        this.cancelledBy = origin;
        this.cancellationCategory = category;
        this.cancellationReason = reason;
        this.cancelledByUserId = cancelledByUserId;
        this.cancelledAt = cancelledAt;
        if (this.cancellationRequestStatus == CancellationRequestStatus.PENDING) {
            this.cancellationRequestStatus = CancellationRequestStatus.APPROVED;
        }
    }

    public void markPaymentConfirmed(
            UUID confirmedByUserId,
            OffsetDateTime paidAt,
            String paymentGateway,
            String externalPaymentId
    ) {
        this.paymentStatus = PaymentStatus.PAID;
        this.paymentConfirmedByUserId = confirmedByUserId;
        this.paidAt = paidAt;
        if (paymentGateway != null) {
            this.paymentGateway = paymentGateway;
        }
        if (externalPaymentId != null) {
            this.externalPaymentId = externalPaymentId;
        }
    }

    public void changePaymentStatus(PaymentStatus newPaymentStatus) {
        this.paymentStatus = newPaymentStatus;
    }
}