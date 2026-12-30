package com.rmtekton.foodcore.domain.stock;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface StockMovementRepository extends JpaRepository<StockMovement, UUID> {

    List<StockMovement> findAllByStockItemIdAndStockPoolIdOrderByCreatedAtDesc(UUID stockItemId, UUID stockPoolId);

    List<StockMovement> findAllByStockPoolIdOrderByCreatedAtDesc(UUID stockPoolId);

    List<StockMovement> findAllByStockPoolIdAndStoreIdOrderByCreatedAtDesc(UUID stockPoolId, UUID storeId);

    List<StockMovement> findAllByOrderIdOrderByCreatedAtAsc(UUID orderId);
}