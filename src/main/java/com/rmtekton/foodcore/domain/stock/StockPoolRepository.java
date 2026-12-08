package com.rmtekton.foodcore.domain.stock;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StockPoolRepository extends JpaRepository<StockPool, UUID> {

    boolean existsByNameIgnoreCaseAndActiveTrue(String name);

    @Query("SELECT CASE WHEN COUNT(sp) > 0 THEN true ELSE false END " +
            "FROM StockPool sp " +
            "WHERE LOWER(sp.name) = LOWER(:name) AND sp.active = true AND sp.id <> :excludeId")
    boolean existsAnotherActiveByNameIgnoreCase(
            @Param("name") String name,
            @Param("excludeId") UUID excludeId
    );

    List<StockPool> findAllByActiveTrueOrderByNameAsc();

    Optional<StockPool> findByIdAndActiveTrue(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sp FROM StockPool sp WHERE sp.id = :id AND sp.active = true")
    Optional<StockPool> findByIdAndActiveTrueForUpdate(@Param("id") UUID id);
}