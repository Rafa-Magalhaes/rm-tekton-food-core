package com.rmtekton.foodcore.domain.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ProductPauseReasonRepository extends JpaRepository<ProductPauseReason, UUID> {

    @Query("SELECT ppr FROM ProductPauseReason ppr " +
            "LEFT JOIN FETCH ppr.stockItem " +
            "WHERE ppr.product.id = :productId " +
            "ORDER BY ppr.createdAt ASC")
    List<ProductPauseReason> findAllWithStockItemByProductId(@Param("productId") UUID productId);

    @Query("SELECT ppr FROM ProductPauseReason ppr " +
            "LEFT JOIN FETCH ppr.stockItem " +
            "WHERE ppr.product.id IN :productIds " +
            "ORDER BY ppr.createdAt ASC")
    List<ProductPauseReason> findAllWithStockItemByProductIds(@Param("productIds") List<UUID> productIds);

    boolean existsByProductIdAndReasonType(UUID productId, PauseReasonType reasonType);

    boolean existsByProductIdAndStockItemId(UUID productId, UUID stockItemId);

    boolean existsByProductId(UUID productId);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM ProductPauseReason ppr WHERE ppr.product.id = :productId")
    void deleteAllByProductId(@Param("productId") UUID productId);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM ProductPauseReason ppr " +
            "WHERE ppr.product.id = :productId AND ppr.stockItem.id = :stockItemId")
    void deleteByProductIdAndStockItemId(
            @Param("productId") UUID productId,
            @Param("stockItemId") UUID stockItemId
    );
}