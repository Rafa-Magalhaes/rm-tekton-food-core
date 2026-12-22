package com.rmtekton.foodcore.domain.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ProductRecipeItemRepository extends JpaRepository<ProductRecipeItem, UUID> {

    @Query("SELECT pri FROM ProductRecipeItem pri JOIN FETCH pri.stockItem WHERE pri.product.id = :productId ORDER BY pri.stockItem.name ASC")
    List<ProductRecipeItem> findAllWithStockItemByProductId(@Param("productId") UUID productId);

    @Query("SELECT pri FROM ProductRecipeItem pri JOIN FETCH pri.stockItem WHERE pri.product.id IN :productIds ORDER BY pri.stockItem.name ASC")
    List<ProductRecipeItem> findAllWithStockItemByProductIds(@Param("productIds") List<UUID> productIds);

    @Query("SELECT CASE WHEN COUNT(pri) > 0 THEN true ELSE false END " +
            "FROM ProductRecipeItem pri " +
            "WHERE pri.stockItem.id = :stockItemId AND pri.product.active = true")
    boolean existsActiveProductUsingStockItem(@Param("stockItemId") UUID stockItemId);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM ProductRecipeItem pri WHERE pri.product.id = :productId")
    void deleteAllByProductId(@Param("productId") UUID productId);
}