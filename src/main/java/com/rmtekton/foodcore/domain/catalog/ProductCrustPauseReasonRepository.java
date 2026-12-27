package com.rmtekton.foodcore.domain.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ProductCrustPauseReasonRepository extends JpaRepository<ProductCrustPauseReason, UUID> {

    @Query("SELECT pcpr FROM ProductCrustPauseReason pcpr " +
            "LEFT JOIN FETCH pcpr.stockItem " +
            "WHERE pcpr.productCrust.id = :crustId " +
            "ORDER BY pcpr.createdAt ASC")
    List<ProductCrustPauseReason> findAllWithStockItemByCrustId(@Param("crustId") UUID crustId);

    @Query("SELECT pcpr FROM ProductCrustPauseReason pcpr " +
            "LEFT JOIN FETCH pcpr.stockItem " +
            "WHERE pcpr.productCrust.id IN :crustIds " +
            "ORDER BY pcpr.createdAt ASC")
    List<ProductCrustPauseReason> findAllWithStockItemByCrustIds(@Param("crustIds") List<UUID> crustIds);

    boolean existsByProductCrustIdAndReasonType(UUID productCrustId, PauseReasonType reasonType);

    boolean existsByProductCrustIdAndStockItemId(UUID productCrustId, UUID stockItemId);

    boolean existsByProductCrustId(UUID productCrustId);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM ProductCrustPauseReason pcpr WHERE pcpr.productCrust.id = :crustId")
    void deleteAllByProductCrustId(@Param("crustId") UUID crustId);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM ProductCrustPauseReason pcpr " +
            "WHERE pcpr.productCrust.id = :crustId AND pcpr.stockItem.id = :stockItemId")
    void deleteByProductCrustIdAndStockItemId(
            @Param("crustId") UUID crustId,
            @Param("stockItemId") UUID stockItemId
    );
}