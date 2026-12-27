package com.rmtekton.foodcore.domain.store;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StoreRepository extends JpaRepository<Store, UUID> {

    boolean existsByCodeAndActiveTrue(String code);

    @Query("SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END " +
            "FROM Store s " +
            "WHERE s.code = :code AND s.active = true AND s.id <> :excludeId")
    boolean existsAnotherActiveByCode(
            @Param("code") String code,
            @Param("excludeId") UUID excludeId
    );

    boolean existsByStockPoolIdAndActiveTrue(UUID stockPoolId);

    List<Store> findAllByActiveTrueOrderByNameAsc();

    List<Store> findAllByStockPoolIdAndActiveTrueOrderByNameAsc(UUID stockPoolId);

    Optional<Store> findByIdAndActiveTrue(UUID id);

    Optional<Store> findByCodeAndActiveTrue(String code);
}