package com.rmtekton.foodcore.api.stock;

import com.rmtekton.foodcore.api.stock.dto.StockItemResponseDTO;
import com.rmtekton.foodcore.api.stock.dto.StockMovementResponseDTO;
import com.rmtekton.foodcore.api.stock.dto.StockPoolResponseDTO;
import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockMovement;
import com.rmtekton.foodcore.domain.stock.StockMovementType;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class StockConverter {

    public StockPoolResponseDTO toPoolResponse(StockPool pool) {
        return StockPoolResponseDTO.builder()
                .id(pool.getId())
                .name(pool.getName())
                .description(pool.getDescription())
                .active(pool.isActive())
                .createdAt(pool.getCreatedAt())
                .updatedAt(pool.getUpdatedAt())
                .build();
    }

    public StockItemResponseDTO toItemResponse(StockItem item) {
        return StockItemResponseDTO.builder()
                .id(item.getId())
                .stockPoolId(item.getStockPoolId())
                .name(item.getName())
                .sku(item.getSku())
                .unitOfMeasure(item.getUnitOfMeasure())
                .currentQuantity(item.getCurrentQuantity())
                .minimumQuantity(item.getMinimumQuantity())
                .packageQuantity(item.getPackageQuantity())
                .belowMinimum(item.isBelowMinimum())
                .healthStatus(item.getHealthStatus())
                .active(item.isActive())
                .createdAt(item.getCreatedAt())
                .updatedAt(item.getUpdatedAt())
                .build();
    }

    public StockMovementResponseDTO toMovementResponse(StockMovement movement) {
        return StockMovementResponseDTO.builder()
                .id(movement.getId())
                .stockPoolId(movement.getStockPoolId())
                .stockItemId(movement.getStockItemId())
                .storeId(movement.getStoreId())
                .orderId(movement.getOrderId())
                .performedByUserId(movement.getPerformedByUserId())
                .stockItemNameSnapshot(movement.getStockItemNameSnapshot())
                .unitOfMeasureSnapshot(movement.getUnitOfMeasureSnapshot())
                .movementType(movement.getMovementType())
                .quantityDelta(movement.getQuantityDelta())
                .balanceBefore(movement.getBalanceBefore())
                .balanceAfter(movement.getBalanceAfter())
                .reason(movement.getReason())
                .createdAt(movement.getCreatedAt())
                .build();
    }

    public StockUnitOfMeasure parseUnitOfMeasure(String rawUnit) {
        if (rawUnit == null || rawUnit.isBlank()) {
            throw new BusinessRuleException("A unidade de medida é obrigatória");
        }
        try {
            return StockUnitOfMeasure.valueOf(rawUnit.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("Unidade de medida inválida. Valores aceitos: KG, G, L, ML, UNIT");
        }
    }

    public StockMovementType parseMovementType(String rawType) {
        if (rawType == null || rawType.isBlank()) {
            throw new BusinessRuleException("O tipo de movimentação é obrigatório");
        }
        try {
            return StockMovementType.valueOf(rawType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException(
                    "Tipo de movimentação inválido. Valores aceitos: RESTOCK, SALE_DEDUCTION, WASTE_OR_LOSS, INVENTORY_ADJUSTMENT, COURTESY"
            );
        }
    }
}