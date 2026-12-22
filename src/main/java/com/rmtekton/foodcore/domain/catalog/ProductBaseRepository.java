package com.rmtekton.foodcore.domain.catalog;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductBaseRepository extends JpaRepository<ProductBase, UUID> {

    boolean existsByStockPoolIdAndCodeAndActiveTrue(UUID stockPoolId, String code);

    @Query("SELECT CASE WHEN COUNT(pb) > 0 THEN true ELSE false END " +
            "FROM ProductBase pb " +
            "WHERE pb.stockPool.id = :poolId AND pb.code = :code AND pb.active = true AND pb.id <> :excludeId")
    boolean existsAnotherActiveByPoolAndCode(
            @Param("poolId") UUID poolId,
            @Param("code") String code,
            @Param("excludeId") UUID excludeId
    );

    List<ProductBase> findAllByStockPoolIdAndActiveTrueOrderByNameAsc(UUID stockPoolId);

    Optional<ProductBase> findByIdAndStockPoolIdAndActiveTrue(UUID id, UUID stockPoolId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pb FROM ProductBase pb " +
            "WHERE pb.id = :baseId AND pb.stockPool.id = :poolId AND pb.active = true")
    Optional<ProductBase> findByIdAndStockPoolIdAndActiveTrueForUpdate(
            @Param("baseId") UUID baseId,
            @Param("poolId") UUID poolId
    );
}