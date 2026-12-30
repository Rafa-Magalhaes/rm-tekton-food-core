package com.rmtekton.foodcore.domain.order;

import com.rmtekton.foodcore.domain.catalog.ProductCategory;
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
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

@Entity
@Table(name = "order_items")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class OrderItem {

    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Column(name = "order_id", insertable = false, updatable = false)
    private UUID orderId;

    @Column(name = "primary_product_id", nullable = false, updatable = false)
    private UUID primaryProductId;

    @Column(name = "primary_product_name_snapshot", nullable = false, updatable = false, length = 120)
    private String primaryProductNameSnapshot;

    @Column(name = "primary_product_sku_snapshot", nullable = false, updatable = false, length = 60)
    private String primaryProductSkuSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "primary_product_category_snapshot", nullable = false, updatable = false, length = 30)
    private ProductCategory primaryProductCategorySnapshot;

    @Builder.Default
    @Column(name = "primary_product_promotional_snapshot", nullable = false, updatable = false)
    private boolean primaryProductPromotionalSnapshot = false;

    @Column(name = "second_half_product_id", updatable = false)
    private UUID secondHalfProductId;

    @Column(name = "second_half_product_name_snapshot", updatable = false, length = 120)
    private String secondHalfProductNameSnapshot;

    @Column(name = "second_half_product_sku_snapshot", updatable = false, length = 60)
    private String secondHalfProductSkuSnapshot;

    @Column(name = "product_crust_id", updatable = false)
    private UUID productCrustId;

    @Column(name = "product_crust_name_snapshot", updatable = false, length = 120)
    private String productCrustNameSnapshot;

    @Column(name = "quantity", nullable = false, updatable = false)
    private int quantity;

    @Column(name = "unit_price", nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal unitPrice;

    @Builder.Default
    @Column(name = "crust_unit_price", nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal crustUnitPrice = ZERO_MONEY;

    @Column(name = "line_total", nullable = false, updatable = false, precision = 10, scale = 2)
    private BigDecimal lineTotal;

    @Column(name = "notes", updatable = false, length = 255)
    private String notes;

    public UUID getOrderId() {
        return this.orderId != null
                ? this.orderId
                : (this.order != null ? this.order.getId() : null);
    }

    public boolean isHalfAndHalf() {
        return this.secondHalfProductId != null;
    }
}