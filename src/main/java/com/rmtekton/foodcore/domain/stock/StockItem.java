package com.rmtekton.foodcore.domain.stock;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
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
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "stock_items")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class StockItem {

    private static final BigDecimal ZERO_QUANTITY = BigDecimal.ZERO.setScale(3, RoundingMode.UNNECESSARY);
    private static final BigDecimal DEFAULT_ALERT_STEP = BigDecimal.ONE.setScale(3, RoundingMode.UNNECESSARY);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_pool_id", nullable = false)
    private StockPool stockPool;

    @Column(name = "stock_pool_id", insertable = false, updatable = false)
    private UUID stockPoolId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "sku", nullable = false, length = 60)
    private String sku;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit_of_measure", nullable = false, length = 20)
    private StockUnitOfMeasure unitOfMeasure;

    @Builder.Default
    @Column(name = "current_quantity", nullable = false, precision = 12, scale = 3)
    private BigDecimal currentQuantity = ZERO_QUANTITY;

    @Builder.Default
    @Column(name = "minimum_quantity", nullable = false, precision = 12, scale = 3)
    private BigDecimal minimumQuantity = ZERO_QUANTITY;

    @Column(name = "package_quantity", precision = 12, scale = 3)
    private BigDecimal packageQuantity;

    @Builder.Default
    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    void onCreate() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public UUID getStockPoolId() {
        return this.stockPoolId != null
                ? this.stockPoolId
                : (this.stockPool != null ? this.stockPool.getId() : null);
    }

    public void updateDetails(String name, String sku, StockUnitOfMeasure unitOfMeasure, BigDecimal minimumQuantity) {
        updateDetails(name, sku, unitOfMeasure, minimumQuantity, this.packageQuantity);
    }

    public void updateDetails(
            String name,
            String sku,
            StockUnitOfMeasure unitOfMeasure,
            BigDecimal minimumQuantity,
            BigDecimal packageQuantity
    ) {
        this.name = name;
        this.sku = sku;
        this.unitOfMeasure = unitOfMeasure;
        this.minimumQuantity = minimumQuantity;
        this.packageQuantity = packageQuantity;
    }

    public void applyBalance(BigDecimal newBalance) {
        this.currentQuantity = newBalance;
    }

    public boolean isBelowMinimum() {
        return this.currentQuantity.compareTo(this.minimumQuantity) < 0;
    }

    public BigDecimal resolveAlertStep() {
        return this.packageQuantity != null ? this.packageQuantity : DEFAULT_ALERT_STEP;
    }

    public StockHealthStatus getHealthStatus() {
        return StockHealthStatus.evaluate(this.currentQuantity, this.minimumQuantity, resolveAlertStep());
    }

    public void deactivate() {
        this.active = false;
    }
}