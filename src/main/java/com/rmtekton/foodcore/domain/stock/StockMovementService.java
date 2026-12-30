package com.rmtekton.foodcore.domain.stock;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.domain.store.StoreRepository;
import com.rmtekton.foodcore.domain.user.UserRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StockMovementService {

    private static final String ITEM_NOT_FOUND_MESSAGE = "Insumo não encontrado neste centro de estoque";
    private static final String STORE_NOT_FOUND_MESSAGE = "Loja não encontrada";
    private static final String USER_NOT_FOUND_MESSAGE = "Usuário responsável pela movimentação não encontrado";
    private static final BigDecimal MAX_MAGNITUDE = new BigDecimal("999999999.999");
    private static final int MAX_REASON_LENGTH = 255;

    private final StockItemRepository stockItemRepository;
    private final StockMovementRepository stockMovementRepository;
    private final StoreRepository storeRepository;
    private final UserRepository userRepository;
    private final EntityManager entityManager;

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
        return registerMovement(
                stockPoolId,
                stockItemId,
                storeId,
                performedByUserId,
                movementType,
                rawQuantity,
                null,
                null,
                rawReason
        );
    }

    @Transactional
    public StockMovement registerMovement(
            UUID stockPoolId,
            UUID stockItemId,
            UUID storeId,
            UUID performedByUserId,
            StockMovementType movementType,
            BigDecimal rawQuantity,
            Integer packageCount,
            BigDecimal overridePackageQuantity,
            String rawReason
    ) {
        if (stockPoolId == null || stockItemId == null) {
            throw new ResourceNotFoundException(ITEM_NOT_FOUND_MESSAGE);
        }
        if (movementType == null) {
            throw new BusinessRuleException("O tipo de movimentação é obrigatório");
        }
        String sanitizedReason = sanitizeRequiredReason(rawReason);

        boolean packagingMode = (packageCount != null || overridePackageQuantity != null);
        BigDecimal precomputedDirectDelta = null;
        BigDecimal validatedOverridePkgQty = null;

        if (packagingMode) {
            validatedOverridePkgQty = validatePackagingInputs(movementType, rawQuantity, packageCount, overridePackageQuantity);
        } else {
            precomputedDirectDelta = resolveSignedDelta(movementType, rawQuantity);
        }

        if (performedByUserId == null || userRepository.findByIdAndActiveTrue(performedByUserId).isEmpty()) {
            throw new ResourceNotFoundException(USER_NOT_FOUND_MESSAGE);
        }

        UUID validatedStoreId = validateStoreAssociation(stockPoolId, storeId, movementType);

        StockItem lockedItem = lockAndRefreshStockItem(stockPoolId, stockItemId);

        BigDecimal signedDelta;
        String finalReason = sanitizedReason;

        if (packagingMode) {
            BigDecimal effectivePackageQty = validatedOverridePkgQty != null
                    ? validatedOverridePkgQty
                    : lockedItem.getPackageQuantity();

            if (effectivePackageQty == null) {
                throw new BusinessRuleException(
                        "Este insumo não possui medida de embalagem padrão cadastrada. Informe a quantidade direta ou a medida da embalagem nesta entrada."
                );
            }

            BigDecimal scaledPackageQty = effectivePackageQty.setScale(3, RoundingMode.UNNECESSARY);
            BigDecimal computedRestockQty = scaledPackageQty
                    .multiply(BigDecimal.valueOf(packageCount))
                    .setScale(3, RoundingMode.UNNECESSARY);

            if (computedRestockQty.compareTo(MAX_MAGNITUDE) > 0) {
                throw new BusinessRuleException("A quantidade calculada pelas embalagens excede o limite suportado");
            }

            signedDelta = computedRestockQty;
            finalReason = appendPackagingAuditSuffix(
                    sanitizedReason,
                    packageCount,
                    scaledPackageQty,
                    lockedItem.getUnitOfMeasure()
            );
        } else {
            signedDelta = precomputedDirectDelta;
        }

        return applyAndSaveMovement(
                lockedItem,
                stockPoolId,
                validatedStoreId,
                null,
                performedByUserId,
                movementType,
                signedDelta,
                finalReason
        );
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
                activeStore.getStockPoolId(),
                stockItemId,
                activeStore.getId(),
                performedByUserId,
                StockMovementType.SALE_DEDUCTION,
                rawQuantity,
                rawReason
        );
    }

    @Transactional
    public List<StockMovement> deductConsolidatedForOrder(
            UUID stockPoolId,
            UUID storeId,
            UUID orderId,
            UUID performedByUserId,
            StockMovementType movementType,
            Map<UUID, BigDecimal> consolidatedQuantitiesByStockItemId,
            String rawReason
    ) {
        if (stockPoolId == null || storeId == null || orderId == null) {
            throw new BusinessRuleException("Centro de estoque, loja e pedido são obrigatórios para baixa consolidada");
        }
        if (movementType != StockMovementType.SALE_DEDUCTION && movementType != StockMovementType.COURTESY) {
            throw new BusinessRuleException("Baixa consolidada de pedido aceita apenas SALE_DEDUCTION ou COURTESY");
        }
        if (consolidatedQuantitiesByStockItemId == null || consolidatedQuantitiesByStockItemId.isEmpty()) {
            throw new BusinessRuleException("Informe ao menos um insumo para efetuar a baixa consolidada do pedido");
        }

        String sanitizedReason = sanitizeRequiredReason(rawReason);

        for (Map.Entry<UUID, BigDecimal> entry : consolidatedQuantitiesByStockItemId.entrySet()) {
            if (entry.getKey() == null) {
                throw new BusinessRuleException("Todos os insumos da baixa consolidada devem informar um identificador válido");
            }
            resolveSignedDelta(movementType, entry.getValue());
        }

        if (performedByUserId == null || userRepository.findByIdAndActiveTrue(performedByUserId).isEmpty()) {
            throw new ResourceNotFoundException(USER_NOT_FOUND_MESSAGE);
        }

        UUID validatedStoreId = validateStoreAssociation(stockPoolId, storeId, movementType);

        // Ordenação determinística por UUID antes de adquirir PESSIMISTIC_WRITE: elimina risco de deadlock
        List<UUID> sortedStockItemIds = consolidatedQuantitiesByStockItemId.keySet().stream()
                .sorted()
                .toList();

        List<StockMovement> movements = new ArrayList<>(sortedStockItemIds.size());
        for (UUID stockItemId : sortedStockItemIds) {
            BigDecimal signedDelta = resolveSignedDelta(movementType, consolidatedQuantitiesByStockItemId.get(stockItemId));
            StockItem lockedItem = lockAndRefreshStockItem(stockPoolId, stockItemId);

            StockMovement saved = applyAndSaveMovement(
                    lockedItem,
                    stockPoolId,
                    validatedStoreId,
                    orderId,
                    performedByUserId,
                    movementType,
                    signedDelta,
                    sanitizedReason
            );
            movements.add(saved);
        }
        return movements;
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

    private StockItem lockAndRefreshStockItem(UUID stockPoolId, UUID stockItemId) {
        StockItem lockedItem = stockItemRepository
                .findByIdAndStockPoolIdAndActiveTrueForUpdate(stockItemId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(ITEM_NOT_FOUND_MESSAGE));
        // Recarrega o saldo real confirmado no PostgreSQL após adquirir FOR UPDATE,
        // eliminando leitura obsoleta do cache L1 do Hibernate quando o insumo já foi lido na mesma transação
        entityManager.refresh(lockedItem);
        return lockedItem;
    }

    private StockMovement applyAndSaveMovement(
            StockItem lockedItem,
            UUID stockPoolId,
            UUID validatedStoreId,
            UUID orderId,
            UUID performedByUserId,
            StockMovementType movementType,
            BigDecimal signedDelta,
            String finalReason
    ) {
        BigDecimal balanceBefore = lockedItem.getCurrentQuantity().setScale(3, RoundingMode.UNNECESSARY);
        BigDecimal balanceAfter = balanceBefore.add(signedDelta).setScale(3, RoundingMode.UNNECESSARY);

        if (balanceAfter.abs().compareTo(MAX_MAGNITUDE) > 0) {
            throw new BusinessRuleException("O saldo resultante excede o limite numérico suportado");
        }

        lockedItem.applyBalance(balanceAfter);
        stockItemRepository.saveAndFlush(lockedItem);

        StockMovement movement = StockMovement.builder()
                .stockPoolId(stockPoolId)
                .stockItemId(lockedItem.getId())
                .storeId(validatedStoreId)
                .orderId(orderId)
                .performedByUserId(performedByUserId)
                .stockItemNameSnapshot(lockedItem.getName())
                .unitOfMeasureSnapshot(lockedItem.getUnitOfMeasure())
                .movementType(movementType)
                .quantityDelta(signedDelta)
                .balanceBefore(balanceBefore)
                .balanceAfter(balanceAfter)
                .reason(finalReason)
                .build();

        return stockMovementRepository.save(movement);
    }

    private BigDecimal validatePackagingInputs(
            StockMovementType movementType,
            BigDecimal rawQuantity,
            Integer packageCount,
            BigDecimal overridePackageQuantity
    ) {
        if (movementType != StockMovementType.RESTOCK) {
            throw new BusinessRuleException("O lançamento por embalagens é permitido apenas em movimentações de reposição (RESTOCK)");
        }
        if (rawQuantity != null) {
            throw new BusinessRuleException("Informe ou a quantidade direta ou a quantidade de embalagens, nunca ambos simultaneamente");
        }
        if (packageCount == null || packageCount < 1) {
            throw new BusinessRuleException("A quantidade de embalagens deve ser um número inteiro maior ou igual a 1");
        }
        if (overridePackageQuantity == null) {
            return null;
        }
        if (overridePackageQuantity.stripTrailingZeros().scale() > 3) {
            throw new BusinessRuleException("A medida da embalagem aceita no máximo 3 casas decimais");
        }
        if (overridePackageQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("A medida da embalagem deve ser maior que zero");
        }
        if (overridePackageQuantity.compareTo(MAX_MAGNITUDE) > 0) {
            throw new BusinessRuleException("A medida da embalagem excede o limite suportado");
        }
        return overridePackageQuantity.setScale(3, RoundingMode.UNNECESSARY);
    }

    private String appendPackagingAuditSuffix(
            String baseReason,
            Integer packageCount,
            BigDecimal packageQty,
            StockUnitOfMeasure unit
    ) {
        String suffix = " (" + packageCount + "x " + packageQty.toPlainString() + " " + unit.name() + ")";
        if (baseReason.length() + suffix.length() <= MAX_REASON_LENGTH) {
            return baseReason + suffix;
        }
        int allowedBaseLength = Math.max(0, MAX_REASON_LENGTH - suffix.length());
        return baseReason.substring(0, allowedBaseLength).trim() + suffix;
    }

    private UUID validateStoreAssociation(UUID stockPoolId, UUID storeId, StockMovementType movementType) {
        if ((movementType == StockMovementType.SALE_DEDUCTION || movementType == StockMovementType.COURTESY)
                && storeId == null) {
            throw new BusinessRuleException("A loja é obrigatória para movimentações de baixa por venda ou cortesia");
        }
        if (storeId == null) {
            return null;
        }
        Store activeStore = storeRepository.findByIdAndActiveTrue(storeId)
                .orElseThrow(() -> new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE));

        if (!activeStore.getStockPoolId().equals(stockPoolId)) {
            throw new BusinessRuleException("A loja informada não pertence ao centro de estoque deste insumo");
        }
        return activeStore.getId();
    }

    private BigDecimal resolveSignedDelta(StockMovementType movementType, BigDecimal rawQuantity) {
        if (rawQuantity == null) {
            throw new BusinessRuleException("A quantidade da movimentação é obrigatória");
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
            case SALE_DEDUCTION, WASTE_OR_LOSS, COURTESY -> {
                if (scaled.compareTo(BigDecimal.ZERO) < 0) {
                    throw new BusinessRuleException("Informe um valor positivo para saídas, perdas ou cortesias de estoque");
                }
                yield scaled.negate();
            }
            case INVENTORY_ADJUSTMENT -> scaled;
        };
    }

    private String sanitizeRequiredReason(String rawReason) {
        if (rawReason == null || rawReason.isBlank()) {
            throw new BusinessRuleException("O motivo da movimentação é obrigatório");
        }
        return rawReason.trim();
    }
}