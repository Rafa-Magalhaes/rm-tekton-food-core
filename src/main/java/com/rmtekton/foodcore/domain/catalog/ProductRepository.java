package com.rmtekton.foodcore.domain.catalog;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    boolean existsByStockPoolIdAndSkuAndActiveTrue(UUID stockPoolId, String sku);

    @Query("SELECT CASE WHEN COUNT(p) > 0 THEN true ELSE false END " +
            "FROM Product p " +
            "WHERE p.stockPool.id = :poolId AND p.sku = :sku AND p.active = true AND p.id <> :excludeId")
    boolean existsAnotherActiveByPoolAndSku(
            @Param("poolId") UUID poolId,
            @Param("sku") String sku,
            @Param("excludeId") UUID excludeId
    );

    boolean existsByProductBaseIdAndActiveTrue(UUID productBaseId);

    List<Product> findAllByStockPoolIdAndActiveTrueOrderByCategoryAscNameAsc(UUID stockPoolId);

    List<Product> findAllByStockPoolIdAndActiveTrueAndAvailableTrueOrderByCategoryAscNameAsc(UUID stockPoolId);

    Optional<Product> findByIdAndStockPoolIdAndActiveTrue(UUID id, UUID stockPoolId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p " +
            "WHERE p.id = :productId AND p.stockPool.id = :poolId AND p.active = true")
    Optional<Product> findByIdAndStockPoolIdAndActiveTrueForUpdate(
            @Param("productId") UUID productId,
            @Param("poolId") UUID poolId
    );
}