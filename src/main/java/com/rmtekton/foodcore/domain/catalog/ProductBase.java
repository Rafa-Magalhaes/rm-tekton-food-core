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

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "product_bases")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ProductBase {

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

    @Column(name = "code", nullable = false, length = 50)
    private String code;

    @Builder.Default
    @Column(name = "allow_crust", nullable = false)
    private boolean allowCrust = false;

    @Builder.Default
    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Builder.Default
    @OneToMany(mappedBy = "productBase", fetch = FetchType.LAZY)
    private List<ProductBaseItem> items = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "productBase", fetch = FetchType.LAZY)
    private List<Product> products = new ArrayList<>();

    @Builder.Default
    @OneToMany(mappedBy = "productBase", fetch = FetchType.LAZY)
    private List<ProductCrust> crusts = new ArrayList<>();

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

    public void updateDetails(String name, String code) {
        updateDetails(name, code, this.allowCrust);
    }

    public void updateDetails(String name, String code, boolean allowCrust) {
        this.name = name;
        this.code = code;
        this.allowCrust = allowCrust;
    }

    public void deactivate() {
        this.active = false;
    }
}