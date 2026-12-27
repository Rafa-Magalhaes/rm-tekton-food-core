package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.stock.StockItem;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import java.util.UUID;

@Entity
@Table(name = "product_crust_recipe_items")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ProductCrustRecipeItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_crust_id", nullable = false)
    private ProductCrust productCrust;

    @Column(name = "product_crust_id", insertable = false, updatable = false)
    private UUID productCrustId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_item_id", nullable = false)
    private StockItem stockItem;

    @Column(name = "stock_item_id", insertable = false, updatable = false)
    private UUID stockItemId;

    @Column(name = "quantity", nullable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    public UUID getProductCrustId() {
        return this.productCrustId != null
                ? this.productCrustId
                : (this.productCrust != null ? this.productCrust.getId() : null);
    }

    public UUID getStockItemId() {
        return this.stockItemId != null
                ? this.stockItemId
                : (this.stockItem != null ? this.stockItem.getId() : null);
    }
}