package com.rmtekton.foodcore.domain.stock;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StockItemRepository extends JpaRepository<StockItem, UUID> {

    boolean existsByStockPoolIdAndSkuAndActiveTrue(UUID stockPoolId, String sku);

    @Query("SELECT CASE WHEN COUNT(si) > 0 THEN true ELSE false END " +
            "FROM StockItem si " +
            "WHERE si.stockPool.id = :poolId AND si.sku = :sku AND si.active = true AND si.id <> :excludeId")
    boolean existsAnotherActiveByPoolAndSku(
            @Param("poolId") UUID poolId,
            @Param("sku") String sku,
            @Param("excludeId") UUID excludeId
    );

    boolean existsByStockPoolIdAndActiveTrue(UUID stockPoolId);

    List<StockItem> findAllByStockPoolIdAndActiveTrueOrderByNameAsc(UUID stockPoolId);

    Optional<StockItem> findByIdAndStockPoolIdAndActiveTrue(UUID id, UUID stockPoolId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT si FROM StockItem si " +
            "WHERE si.id = :itemId AND si.stockPool.id = :poolId AND si.active = true")
    Optional<StockItem> findByIdAndStockPoolIdAndActiveTrueForUpdate(
            @Param("itemId") UUID itemId,
            @Param("poolId") UUID poolId
    );
}