package com.rmtekton.foodcore.domain.stock;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.domain.store.StoreRepository;
import com.rmtekton.foodcore.domain.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StockMovementService {

    private static final String ITEM_NOT_FOUND_MESSAGE = "Insumo não encontrado neste centro de estoque";
    private static final String STORE_NOT_FOUND_MESSAGE = "Loja não encontrada";
    private static final String USER_NOT_FOUND_MESSAGE = "Usuário responsável pela movimentação não encontrado";
    private static final BigDecimal MAX_MAGNITUDE = new BigDecimal("999999999.999");

    private final StockItemRepository stockItemRepository;
    private final StockMovementRepository stockMovementRepository;
    private final StoreRepository storeRepository;
    private final UserRepository userRepository;

    @Transactional
    public StockMovement registerMovement(
            UUID stockPoolId,
            UUID stockItemId,
            UUID storeId,
            UUID performedByUserId,
            StockMovementType movementType,
            BigDecimal rawQuantity,
            String rawReason
    ) {
        if (stockPoolId == null || stockItemId == null) {
            throw new ResourceNotFoundException(ITEM_NOT_FOUND_MESSAGE);
        }
        if (movementType == null) {
            throw new IllegalArgumentException("O tipo de movimentação é obrigatório");
        }
        String sanitizedReason = sanitizeRequiredReason(rawReason);
        BigDecimal signedDelta = resolveSignedDelta(movementType, rawQuantity);

        if (performedByUserId == null || userRepository.findByIdAndActiveTrue(performedByUserId).isEmpty()) {
            throw new ResourceNotFoundException(USER_NOT_FOUND_MESSAGE);
        }

        UUID validatedStoreId = validateStoreAssociation(stockPoolId, storeId, movementType);

        StockItem lockedItem = stockItemRepository
                .findByIdAndStockPoolIdAndActiveTrueForUpdate(stockItemId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(ITEM_NOT_FOUND_MESSAGE));

        BigDecimal balanceBefore = lockedItem.getCurrentQuantity().setScale(3, RoundingMode.UNNECESSARY);
        BigDecimal balanceAfter = balanceBefore.add(signedDelta).setScale(3, RoundingMode.UNNECESSARY);

        if (balanceAfter.abs().compareTo(MAX_MAGNITUDE) > 0) {
            throw new BusinessRuleException("O saldo resultante excede o limite numérico suportado");
        }

        lockedItem.applyBalance(balanceAfter);
        stockItemRepository.save(lockedItem);

        StockMovement movement = StockMovement.builder()
                .stockPoolId(stockPoolId)
                .stockItemId(lockedItem.getId())
                .storeId(validatedStoreId)
                .performedByUserId(performedByUserId)
                .stockItemNameSnapshot(lockedItem.getName())
                .unitOfMeasureSnapshot(lockedItem.getUnitOfMeasure())
                .movementType(movementType)
                .quantityDelta(signedDelta)
                .balanceBefore(balanceBefore)
                .balanceAfter(balanceAfter)
                .reason(sanitizedReason)
                .build();

        return stockMovementRepository.save(movement);
    }

    @Transactional
    public StockMovement deductForSale(
            UUID storeId,
            UUID stockItemId,
            UUID performedByUserId,
            BigDecimal rawQuantity,
            String rawReason
    ) {
        if (storeId == null) {
            throw new BusinessRuleException("A loja é obrigatória para registrar baixa por venda");
        }
        Store activeStore = storeRepository.findByIdAndActiveTrue(storeId)
                .orElseThrow(() -> new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE));

        return registerMovement(
                activeStore.getStockPool().getId(),
                stockItemId,
                activeStore.getId(),
                performedByUserId,
                StockMovementType.SALE_DEDUCTION,
                rawQuantity,
                rawReason
        );
    }

    @Transactional(readOnly = true)
    public List<StockMovement> findItemHistory(UUID stockPoolId, UUID stockItemId) {
        if (stockPoolId == null || stockItemId == null) {
            throw new ResourceNotFoundException(ITEM_NOT_FOUND_MESSAGE);
        }
        if (stockItemRepository.findByIdAndStockPoolIdAndActiveTrue(stockItemId, stockPoolId).isEmpty()) {
            throw new ResourceNotFoundException(ITEM_NOT_FOUND_MESSAGE);
        }
        return stockMovementRepository.findAllByStockItemIdAndStockPoolIdOrderByCreatedAtDesc(stockItemId, stockPoolId);
    }

    private UUID validateStoreAssociation(UUID stockPoolId, UUID storeId, StockMovementType movementType) {
        if (movementType == StockMovementType.SALE_DEDUCTION && storeId == null) {
            throw new BusinessRuleException("A loja é obrigatória para movimentações de baixa por venda");
        }
        if (storeId == null) {
            return null;
        }
        Store activeStore = storeRepository.findByIdAndActiveTrue(storeId)
                .orElseThrow(() -> new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE));

        if (!activeStore.getStockPool().getId().equals(stockPoolId)) {
            throw new BusinessRuleException("A loja informada não pertence ao centro de estoque deste insumo");
        }
        return activeStore.getId();
    }

    private BigDecimal resolveSignedDelta(StockMovementType movementType, BigDecimal rawQuantity) {
        if (rawQuantity == null) {
            throw new IllegalArgumentException("A quantidade da movimentação é obrigatória");
        }
        if (rawQuantity.stripTrailingZeros().scale() > 3) {
            throw new BusinessRuleException("A quantidade aceita no máximo 3 casas decimais");
        }
        if (rawQuantity.compareTo(BigDecimal.ZERO) == 0) {
            throw new BusinessRuleException("A quantidade da movimentação não pode ser zero");
        }
        if (rawQuantity.abs().compareTo(MAX_MAGNITUDE) > 0) {
            throw new BusinessRuleException("A quantidade informada excede o limite suportado");
        }

        BigDecimal scaled = rawQuantity.setScale(3, RoundingMode.UNNECESSARY);

        return switch (movementType) {
            case RESTOCK -> {
                if (scaled.compareTo(BigDecimal.ZERO) < 0) {
                    throw new BusinessRuleException("A quantidade de reposição deve ser maior que zero");
                }
                yield scaled;
            }
            case SALE_DEDUCTION, WASTE_OR_LOSS -> {
                if (scaled.compareTo(BigDecimal.ZERO) < 0) {
                    throw new BusinessRuleException("Informe um valor positivo para saídas ou perdas de estoque");
                }
                yield scaled.negate();
            }
            case INVENTORY_ADJUSTMENT -> scaled;
        };
    }

    private String sanitizeRequiredReason(String rawReason) {
        if (rawReason == null || rawReason.isBlank()) {
            throw new IllegalArgumentException("O motivo da movimentação é obrigatório");
        }
        return rawReason.trim();
    }
}