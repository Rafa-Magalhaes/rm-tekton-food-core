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
@Table(name = "product_base_items")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ProductBaseItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_base_id", nullable = false)
    private ProductBase productBase;

    @Column(name = "product_base_id", insertable = false, updatable = false)
    private UUID productBaseId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_item_id", nullable = false)
    private StockItem stockItem;

    @Column(name = "stock_item_id", insertable = false, updatable = false)
    private UUID stockItemId;

    @Column(name = "quantity", nullable = false, precision = 12, scale = 3)
    private BigDecimal quantity;

    public UUID getProductBaseId() {
        return this.productBaseId != null
                ? this.productBaseId
                : (this.productBase != null ? this.productBase.getId() : null);
    }

    public UUID getStockItemId() {
        return this.stockItemId != null
                ? this.stockItemId
                : (this.stockItem != null ? this.stockItem.getId() : null);
    }
}