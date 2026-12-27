package com.rmtekton.foodcore.domain.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ProductCrustRecipeItemRepository extends JpaRepository<ProductCrustRecipeItem, UUID> {

    @Query("SELECT pcri FROM ProductCrustRecipeItem pcri " +
            "JOIN FETCH pcri.stockItem " +
            "WHERE pcri.productCrust.id = :crustId " +
            "ORDER BY pcri.stockItem.name ASC")
    List<ProductCrustRecipeItem> findAllWithStockItemByCrustId(@Param("crustId") UUID crustId);

    @Query("SELECT pcri FROM ProductCrustRecipeItem pcri " +
            "JOIN FETCH pcri.stockItem " +
            "WHERE pcri.productCrust.id IN :crustIds " +
            "ORDER BY pcri.stockItem.name ASC")
    List<ProductCrustRecipeItem> findAllWithStockItemByCrustIds(@Param("crustIds") List<UUID> crustIds);

    @Query("SELECT CASE WHEN COUNT(pcri) > 0 THEN true ELSE false END " +
            "FROM ProductCrustRecipeItem pcri " +
            "WHERE pcri.stockItem.id = :stockItemId AND pcri.productCrust.active = true")
    boolean existsActiveCrustUsingStockItem(@Param("stockItemId") UUID stockItemId);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM ProductCrustRecipeItem pcri WHERE pcri.productCrust.id = :crustId")
    void deleteAllByProductCrustId(@Param("crustId") UUID crustId);
}