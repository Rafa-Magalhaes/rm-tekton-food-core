package com.rmtekton.foodcore.domain.stock;

import com.rmtekton.foodcore.infrastructure.config.TimeConfig;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "stock_movements")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class StockMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "stock_pool_id", nullable = false, updatable = false)
    private UUID stockPoolId;

    @Column(name = "stock_item_id", nullable = false, updatable = false)
    private UUID stockItemId;

    @Column(name = "store_id", updatable = false)
    private UUID storeId;

    @Column(name = "order_id", updatable = false)
    private UUID orderId;

    @Column(name = "performed_by_user_id", nullable = false, updatable = false)
    private UUID performedByUserId;

    @Column(name = "stock_item_name_snapshot", nullable = false, updatable = false, length = 120)
    private String stockItemNameSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit_of_measure_snapshot", nullable = false, updatable = false, length = 20)
    private StockUnitOfMeasure unitOfMeasureSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, updatable = false, length = 30)
    private StockMovementType movementType;

    @Column(name = "quantity_delta", nullable = false, updatable = false, precision = 12, scale = 3)
    private BigDecimal quantityDelta;

    @Column(name = "balance_before", nullable = false, updatable = false, precision = 12, scale = 3)
    private BigDecimal balanceBefore;

    @Column(name = "balance_after", nullable = false, updatable = false, precision = 12, scale = 3)
    private BigDecimal balanceAfter;

    @Column(name = "reason", nullable = false, updatable = false, length = 255)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @PrePersist
    void onCreate() {
        this.createdAt = OffsetDateTime.now(TimeConfig.BUSINESS_ZONE_ID);
    }
}