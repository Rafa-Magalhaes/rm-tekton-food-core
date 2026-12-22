package com.rmtekton.foodcore.domain.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface ProductBaseItemRepository extends JpaRepository<ProductBaseItem, UUID> {

    @Query("SELECT pbi FROM ProductBaseItem pbi JOIN FETCH pbi.stockItem WHERE pbi.productBase.id = :baseId ORDER BY pbi.stockItem.name ASC")
    List<ProductBaseItem> findAllWithStockItemByBaseId(@Param("baseId") UUID baseId);

    @Query("SELECT pbi FROM ProductBaseItem pbi JOIN FETCH pbi.stockItem WHERE pbi.productBase.id IN :baseIds ORDER BY pbi.stockItem.name ASC")
    List<ProductBaseItem> findAllWithStockItemByBaseIds(@Param("baseIds") List<UUID> baseIds);

    @Query("SELECT CASE WHEN COUNT(pbi) > 0 THEN true ELSE false END " +
            "FROM ProductBaseItem pbi " +
            "WHERE pbi.stockItem.id = :stockItemId AND pbi.productBase.active = true")
    boolean existsActiveBaseUsingStockItem(@Param("stockItemId") UUID stockItemId);

    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM ProductBaseItem pbi WHERE pbi.productBase.id = :baseId")
    void deleteAllByProductBaseId(@Param("baseId") UUID baseId);
}