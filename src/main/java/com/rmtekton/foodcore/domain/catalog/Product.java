package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.stock.StockPool;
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
@Table(name = "products")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_pool_id", nullable = false)
    private StockPool stockPool;

    @Column(name = "stock_pool_id", insertable = false, updatable = false)
    private UUID stockPoolId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_base_id")
    private ProductBase productBase;

    @Column(name = "product_base_id", insertable = false, updatable = false)
    private UUID productBaseId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "sku", nullable = false, length = 60)
    private String sku;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 30)
    private ProductCategory category;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Column(name = "price", nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Builder.Default
    @Column(name = "allow_half_and_half", nullable = false)
    private boolean allowHalfAndHalf = false;

    @Builder.Default
    @Column(name = "promotional", nullable = false)
    private boolean promotional = false;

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
    @OneToMany(mappedBy = "product", fetch = FetchType.LAZY)
    private List<ProductRecipeItem> recipeItems = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "product", fetch = FetchType.LAZY)
    private List<ProductPauseReason> pauseReasons = new ArrayList<>();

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

    public boolean isPizzaCategory() {
        return this.category == ProductCategory.SAVORY_PIZZA
                || this.category == ProductCategory.SWEET_PIZZA;
    }

    public void updateDetails(
            ProductBase productBase,
            String name,
            String sku,
            ProductCategory category,
            String description,
            String imageUrl,
            BigDecimal price,
            boolean allowHalfAndHalf
    ) {
        updateDetails(productBase, name, sku, category, description, imageUrl, price, allowHalfAndHalf, this.promotional);
    }

    public void updateDetails(
            ProductBase productBase,
            String name,
            String sku,
            ProductCategory category,
            String description,
            String imageUrl,
            BigDecimal price,
            boolean allowHalfAndHalf,
            boolean promotional
    ) {
        this.productBase = productBase;
        this.productBaseId = productBase != null ? productBase.getId() : null;
        this.name = name;
        this.sku = sku;
        this.category = category;
        this.description = description;
        this.imageUrl = imageUrl;
        this.price = price;
        this.allowHalfAndHalf = allowHalfAndHalf;
        this.promotional = promotional;
    }

    public void changeAvailability(boolean available) {
        this.available = available;
    }

    public void deactivate() {
        this.active = false;
        this.available = false;
    }
}