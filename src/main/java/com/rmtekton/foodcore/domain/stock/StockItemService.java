package com.rmtekton.foodcore.domain.stock;

import com.rmtekton.foodcore.domain.catalog.ProductBaseItemRepository;
import com.rmtekton.foodcore.domain.catalog.ProductCrustRecipeItemRepository;
import com.rmtekton.foodcore.domain.catalog.ProductRecipeItemRepository;
import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ConflictException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StockItemService {

    private static final String POOL_NOT_FOUND_MESSAGE = "Centro de estoque não encontrado";
    private static final String ITEM_NOT_FOUND_MESSAGE = "Insumo não encontrado neste centro de estoque";
    private static final String SKU_CONFLICT_MESSAGE = "Já existe um insumo ativo com este SKU neste centro de estoque";
    private static final BigDecimal ZERO_SCALED = BigDecimal.ZERO.setScale(3, RoundingMode.UNNECESSARY);
    private static final BigDecimal MAX_QUANTITY = new BigDecimal("999999999.999");

    private final StockItemRepository stockItemRepository;
    private final StockPoolRepository stockPoolRepository;
    private final ProductBaseItemRepository productBaseItemRepository;
    private final ProductRecipeItemRepository productRecipeItemRepository;
    private final ProductCrustRecipeItemRepository productCrustRecipeItemRepository;

    @Transactional
    public StockItem create(
            UUID stockPoolId,
            String rawName,
            String rawSku,
            StockUnitOfMeasure unitOfMeasure,
            BigDecimal rawMinimumQuantity
    ) {
        return create(stockPoolId, rawName, rawSku, unitOfMeasure, rawMinimumQuantity, null);
    }

    @Transactional
    public StockItem create(
            UUID stockPoolId,
            String rawName,
            String rawSku,
            StockUnitOfMeasure unitOfMeasure,
            BigDecimal rawMinimumQuantity,
            BigDecimal rawPackageQuantity
    ) {
        if (stockPoolId == null) {
            throw new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE);
        }
        String sanitizedName = sanitizeRequiredText(rawName, "O nome do insumo é obrigatório");
        String normalizedSku = normalizeSku(rawSku);
        if (unitOfMeasure == null) {
            throw new IllegalArgumentException("A unidade de medida é obrigatória");
        }
        BigDecimal minimumQuantity = normalizeMinimumQuantity(rawMinimumQuantity);
        BigDecimal packageQuantity = normalizeOptionalPackageQuantity(rawPackageQuantity);

        StockPool activePool = stockPoolRepository.findByIdAndActiveTrueForUpdate(stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE));

        if (stockItemRepository.existsByStockPoolIdAndSkuAndActiveTrue(activePool.getId(), normalizedSku)) {
            throw new ConflictException(SKU_CONFLICT_MESSAGE);
        }

        StockItem item = StockItem.builder()
                .stockPool(activePool)
                .name(sanitizedName)
                .sku(normalizedSku)
                .unitOfMeasure(unitOfMeasure)
                .currentQuantity(ZERO_SCALED)
                .minimumQuantity(minimumQuantity)
                .packageQuantity(packageQuantity)
                .active(true)
                .build();

        try {
            return stockItemRepository.saveAndFlush(item);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(SKU_CONFLICT_MESSAGE);
        }
    }

    @Transactional(readOnly = true)
    public List<StockItem> findAllActiveByPool(UUID stockPoolId) {
        ensurePoolExists(stockPoolId);
        return stockItemRepository.findAllByStockPoolIdAndActiveTrueOrderByNameAsc(stockPoolId);
    }

    @Transactional(readOnly = true)
    public StockItem findActiveByIdAndPool(UUID stockPoolId, UUID itemId) {
        if (stockPoolId == null || itemId == null) {
            throw new ResourceNotFoundException(ITEM_NOT_FOUND_MESSAGE);
        }
        return stockItemRepository.findByIdAndStockPoolIdAndActiveTrue(itemId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(ITEM_NOT_FOUND_MESSAGE));
    }

    @Transactional
    public StockItem update(
            UUID stockPoolId,
            UUID itemId,
            String rawName,
            String rawSku,
            StockUnitOfMeasure unitOfMeasure,
            BigDecimal rawMinimumQuantity
    ) {
        return update(stockPoolId, itemId, rawName, rawSku, unitOfMeasure, rawMinimumQuantity, null);
    }

    @Transactional
    public StockItem update(
            UUID stockPoolId,
            UUID itemId,
            String rawName,
            String rawSku,
            StockUnitOfMeasure unitOfMeasure,
            BigDecimal rawMinimumQuantity,
            BigDecimal rawPackageQuantity
    ) {
        if (stockPoolId == null || itemId == null) {
            throw new ResourceNotFoundException(ITEM_NOT_FOUND_MESSAGE);
        }
        String sanitizedName = sanitizeRequiredText(rawName, "O nome do insumo é obrigatório");
        String normalizedSku = normalizeSku(rawSku);
        if (unitOfMeasure == null) {
            throw new IllegalArgumentException("A unidade de medida é obrigatória");
        }
        BigDecimal minimumQuantity = normalizeMinimumQuantity(rawMinimumQuantity);
        BigDecimal packageQuantity = normalizeOptionalPackageQuantity(rawPackageQuantity);

        StockItem lockedItem = stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(ITEM_NOT_FOUND_MESSAGE));

        if (stockItemRepository.existsAnotherActiveByPoolAndSku(stockPoolId, normalizedSku, lockedItem.getId())) {
            throw new ConflictException(SKU_CONFLICT_MESSAGE);
        }

        // Alterar a medida da embalagem padrão (packageQuantity) nunca modifica o saldo atual já existente em estoque
        lockedItem.updateDetails(sanitizedName, normalizedSku, unitOfMeasure, minimumQuantity, packageQuantity);

        try {
            return stockItemRepository.saveAndFlush(lockedItem);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(SKU_CONFLICT_MESSAGE);
        }
    }

    @Transactional
    public void deactivate(UUID stockPoolId, UUID itemId) {
        if (stockPoolId == null || itemId == null) {
            throw new ResourceNotFoundException(ITEM_NOT_FOUND_MESSAGE);
        }
        StockItem lockedItem = stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(ITEM_NOT_FOUND_MESSAGE));

        if (productBaseItemRepository.existsActiveBaseUsingStockItem(lockedItem.getId())) {
            throw new BusinessRuleException("Não é possível desativar este insumo pois ele está vinculado a uma base estrutural ativa");
        }

        if (productRecipeItemRepository.existsActiveProductUsingStockItem(lockedItem.getId())) {
            throw new BusinessRuleException("Não é possível desativar este insumo pois ele está vinculado à ficha técnica de produtos ativos");
        }

        if (productCrustRecipeItemRepository.existsActiveCrustUsingStockItem(lockedItem.getId())) {
            throw new BusinessRuleException("Não é possível desativar este insumo pois ele está vinculado à ficha técnica de bordas ativas");
        }

        lockedItem.deactivate();
        stockItemRepository.save(lockedItem);
    }

    private void ensurePoolExists(UUID stockPoolId) {
        if (stockPoolId == null || stockPoolRepository.findByIdAndActiveTrue(stockPoolId).isEmpty()) {
            throw new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE);
        }
    }

    private String sanitizeRequiredText(String rawValue, String errorMessage) {
        if (rawValue == null || rawValue.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return rawValue.trim();
    }

    private String normalizeSku(String rawSku) {
        if (rawSku == null || rawSku.isBlank()) {
            throw new IllegalArgumentException("O SKU do insumo é obrigatório");
        }
        return rawSku.trim().toUpperCase(Locale.ROOT);
    }

    private BigDecimal normalizeMinimumQuantity(BigDecimal rawMinimumQuantity) {
        if (rawMinimumQuantity == null) {
            return ZERO_SCALED;
        }
        if (rawMinimumQuantity.stripTrailingZeros().scale() > 3) {
            throw new BusinessRuleException("A quantidade mínima aceita no máximo 3 casas decimais");
        }
        if (rawMinimumQuantity.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("A quantidade mínima não pode ser negativa");
        }
        if (rawMinimumQuantity.compareTo(MAX_QUANTITY) > 0) {
            throw new BusinessRuleException("A quantidade mínima excede o limite suportado");
        }
        return rawMinimumQuantity.setScale(3, RoundingMode.UNNECESSARY);
    }

    private BigDecimal normalizeOptionalPackageQuantity(BigDecimal rawPackageQuantity) {
        if (rawPackageQuantity == null) {
            return null;
        }
        if (rawPackageQuantity.stripTrailingZeros().scale() > 3) {
            throw new BusinessRuleException("A medida da embalagem aceita no máximo 3 casas decimais");
        }
        if (rawPackageQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("A medida da embalagem deve ser maior que zero");
        }
        if (rawPackageQuantity.compareTo(MAX_QUANTITY) > 0) {
            throw new BusinessRuleException("A medida da embalagem excede o limite suportado");
        }
        return rawPackageQuantity.setScale(3, RoundingMode.UNNECESSARY);
    }
}