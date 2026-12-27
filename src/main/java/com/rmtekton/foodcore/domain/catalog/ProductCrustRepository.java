package com.rmtekton.foodcore.domain.catalog;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductCrustRepository extends JpaRepository<ProductCrust, UUID> {

    boolean existsByStockPoolIdAndSkuAndActiveTrue(UUID stockPoolId, String sku);

    @Query("SELECT CASE WHEN COUNT(pc) > 0 THEN true ELSE false END " +
            "FROM ProductCrust pc " +
            "WHERE pc.stockPool.id = :poolId AND pc.sku = :sku AND pc.active = true AND pc.id <> :excludeId")
    boolean existsAnotherActiveByPoolAndSku(
            @Param("poolId") UUID poolId,
            @Param("sku") String sku,
            @Param("excludeId") UUID excludeId
    );

    boolean existsByProductBaseIdAndActiveTrue(UUID productBaseId);

    List<ProductCrust> findAllByStockPoolIdAndActiveTrueOrderByNameAsc(UUID stockPoolId);

    List<ProductCrust> findAllByStockPoolIdAndActiveTrueAndAvailableTrueOrderByNameAsc(UUID stockPoolId);

    Optional<ProductCrust> findByIdAndStockPoolIdAndActiveTrue(UUID id, UUID stockPoolId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pc FROM ProductCrust pc " +
            "WHERE pc.id = :crustId AND pc.stockPool.id = :poolId AND pc.active = true")
    Optional<ProductCrust> findByIdAndStockPoolIdAndActiveTrueForUpdate(
            @Param("crustId") UUID crustId,
            @Param("poolId") UUID poolId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pc FROM ProductCrust pc " +
            "WHERE pc.stockPoolId = :poolId AND pc.active = true " +
            "AND EXISTS (" +
            "  SELECT 1 FROM ProductCrustRecipeItem pcri " +
            "  WHERE pcri.productCrustId = pc.id AND pcri.stockItemId = :stockItemId" +
            ") " +
            "ORDER BY pc.id ASC")
    List<ProductCrust> findAllActiveUsingStockItemForUpdate(
            @Param("poolId") UUID poolId,
            @Param("stockItemId") UUID stockItemId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pc FROM ProductCrust pc " +
            "WHERE pc.stockPoolId = :poolId AND pc.active = true " +
            "AND EXISTS (" +
            "  SELECT 1 FROM ProductCrustPauseReason pcpr " +
            "  WHERE pcpr.productCrustId = pc.id AND pcpr.stockItemId = :stockItemId" +
            ") " +
            "ORDER BY pc.id ASC")
    List<ProductCrust> findAllActivePausedByStockItemForUpdate(
            @Param("poolId") UUID poolId,
            @Param("stockItemId") UUID stockItemId
    );
}