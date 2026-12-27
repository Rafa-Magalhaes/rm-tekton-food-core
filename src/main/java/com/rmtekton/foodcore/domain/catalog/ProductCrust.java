package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.stock.StockPool;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "product_crusts")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ProductCrust {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_pool_id", nullable = false)
    private StockPool stockPool;

    @Column(name = "stock_pool_id", insertable = false, updatable = false)
    private UUID stockPoolId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_base_id", nullable = false)
    private ProductBase productBase;

    @Column(name = "product_base_id", insertable = false, updatable = false)
    private UUID productBaseId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "sku", nullable = false, length = 60)
    private String sku;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "price", nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Builder.Default
    @Column(name = "available", nullable = false)
    private boolean available = true;

    @Builder.Default
    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Builder.Default
    @OneToMany(mappedBy = "productCrust", fetch = FetchType.LAZY)
    private List<ProductCrustRecipeItem> recipeItems = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "productCrust", fetch = FetchType.LAZY)
    private List<ProductCrustPauseReason> pauseReasons = new ArrayList<>();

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

    public UUID getProductBaseId() {
        return this.productBaseId != null
                ? this.productBaseId
                : (this.productBase != null ? this.productBase.getId() : null);
    }

    public void updateDetails(
            ProductBase productBase,
            String name,
            String sku,
            String description,
            BigDecimal price
    ) {
        this.productBase = productBase;
        this.productBaseId = productBase != null ? productBase.getId() : null;
        this.name = name;
        this.sku = sku;
        this.description = description;
        this.price = price;
    }

    public void changeAvailability(boolean available) {
        this.available = available;
    }

    public void deactivate() {
        this.active = false;
        this.available = false;
    }
}