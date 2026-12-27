package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ConflictException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemRepository;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProductBaseService {

    private static final String POOL_NOT_FOUND_MESSAGE = "Centro de estoque não encontrado";
    private static final String BASE_NOT_FOUND_MESSAGE = "Base estrutural não encontrada neste centro de estoque";
    private static final String BASE_CODE_CONFLICT_MESSAGE = "Já existe uma base estrutural ativa com este código neste centro de estoque";
    private static final BigDecimal MAX_QUANTITY = new BigDecimal("999999999.999");

    private final ProductBaseRepository productBaseRepository;
    private final ProductBaseItemRepository productBaseItemRepository;
    private final ProductRepository productRepository;
    private final ProductCrustRepository productCrustRepository;
    private final StockPoolRepository stockPoolRepository;
    private final StockItemRepository stockItemRepository;

    @Transactional
    public ProductBaseDetails create(
            UUID stockPoolId,
            String rawName,
            String rawCode,
            List<RecipeIngredientInput> rawItems
    ) {
        return create(stockPoolId, rawName, rawCode, false, rawItems);
    }

    @Transactional
    public ProductBaseDetails create(
            UUID stockPoolId,
            String rawName,
            String rawCode,
            boolean allowCrust,
            List<RecipeIngredientInput> rawItems
    ) {
        if (stockPoolId == null) {
            throw new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE);
        }
        String sanitizedName = sanitizeRequiredText(rawName, "O nome da base estrutural é obrigatório");
        String normalizedCode = normalizeCode(rawCode);
        Map<UUID, BigDecimal> validatedItems = validateAndNormalizeIngredients(rawItems);

        StockPool activePool = stockPoolRepository.findByIdAndActiveTrueForUpdate(stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE));

        if (productBaseRepository.existsByStockPoolIdAndCodeAndActiveTrue(activePool.getId(), normalizedCode)) {
            throw new ConflictException(BASE_CODE_CONFLICT_MESSAGE);
        }

        Map<UUID, StockItem> lockedStockItems = lockAndValidateStockItems(activePool.getId(), validatedItems.keySet());

        ProductBase base = ProductBase.builder()
                .stockPool(activePool)
                .name(sanitizedName)
                .code(normalizedCode)
                .allowCrust(allowCrust)
                .active(true)
                .build();

        ProductBase savedBase;
        try {
            savedBase = productBaseRepository.saveAndFlush(base);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(BASE_CODE_CONFLICT_MESSAGE);
        }

        List<ProductBaseItem> persistedItems = persistBaseItems(savedBase, validatedItems, lockedStockItems);
        return ProductBaseDetails.builder()
                .base(savedBase)
                .items(persistedItems)
                .build();
    }

    @Transactional(readOnly = true)
    public List<ProductBaseDetails> findAllActiveByPool(UUID stockPoolId) {
        ensurePoolExists(stockPoolId);
        List<ProductBase> bases = productBaseRepository.findAllByStockPoolIdAndActiveTrueOrderByNameAsc(stockPoolId);
        if (bases.isEmpty()) {
            return List.of();
        }

        List<UUID> baseIds = bases.stream().map(ProductBase::getId).toList();
        Map<UUID, List<ProductBaseItem>> itemsByBase = new HashMap<>();
        for (ProductBaseItem item : productBaseItemRepository.findAllWithStockItemByBaseIds(baseIds)) {
            itemsByBase.computeIfAbsent(item.getProductBaseId(), ignored -> new ArrayList<>()).add(item);
        }

        return bases.stream()
                .map(base -> ProductBaseDetails.builder()
                        .base(base)
                        .items(itemsByBase.getOrDefault(base.getId(), List.of()))
                        .build())
                .toList();
    }

    @Transactional(readOnly = true)
    public ProductBaseDetails findActiveByIdAndPool(UUID stockPoolId, UUID baseId) {
        if (stockPoolId == null || baseId == null) {
            throw new ResourceNotFoundException(BASE_NOT_FOUND_MESSAGE);
        }
        ProductBase base = productBaseRepository.findByIdAndStockPoolIdAndActiveTrue(baseId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(BASE_NOT_FOUND_MESSAGE));

        List<ProductBaseItem> items = productBaseItemRepository.findAllWithStockItemByBaseId(base.getId());
        return ProductBaseDetails.builder()
                .base(base)
                .items(items)
                .build();
    }

    @Transactional
    public ProductBaseDetails update(
            UUID stockPoolId,
            UUID baseId,
            String rawName,
            String rawCode,
            List<RecipeIngredientInput> rawItems
    ) {
        return update(stockPoolId, baseId, rawName, rawCode, false, rawItems);
    }

    @Transactional
    public ProductBaseDetails update(
            UUID stockPoolId,
            UUID baseId,
            String rawName,
            String rawCode,
            boolean allowCrust,
            List<RecipeIngredientInput> rawItems
    ) {
        if (stockPoolId == null || baseId == null) {
            throw new ResourceNotFoundException(BASE_NOT_FOUND_MESSAGE);
        }
        String sanitizedName = sanitizeRequiredText(rawName, "O nome da base estrutural é obrigatório");
        String normalizedCode = normalizeCode(rawCode);
        Map<UUID, BigDecimal> validatedItems = validateAndNormalizeIngredients(rawItems);

        ProductBase lockedBase = productBaseRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(baseId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(BASE_NOT_FOUND_MESSAGE));

        if (productBaseRepository.existsAnotherActiveByPoolAndCode(stockPoolId, normalizedCode, lockedBase.getId())) {
            throw new ConflictException(BASE_CODE_CONFLICT_MESSAGE);
        }

        if (!allowCrust && productCrustRepository.existsByProductBaseIdAndActiveTrue(lockedBase.getId())) {
            throw new BusinessRuleException("Não é possível desabilitar bordas nesta base estrutural pois existem bordas ativas vinculadas");
        }

        Map<UUID, StockItem> lockedStockItems = lockAndValidateStockItems(stockPoolId, validatedItems.keySet());

        lockedBase.updateDetails(sanitizedName, normalizedCode, allowCrust);
        try {
            productBaseRepository.saveAndFlush(lockedBase);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(BASE_CODE_CONFLICT_MESSAGE);
        }

        productBaseItemRepository.deleteAllByProductBaseId(lockedBase.getId());
        List<ProductBaseItem> persistedItems = persistBaseItems(lockedBase, validatedItems, lockedStockItems);

        return ProductBaseDetails.builder()
                .base(lockedBase)
                .items(persistedItems)
                .build();
    }

    @Transactional
    public void deactivate(UUID stockPoolId, UUID baseId) {
        if (stockPoolId == null || baseId == null) {
            throw new ResourceNotFoundException(BASE_NOT_FOUND_MESSAGE);
        }
        ProductBase lockedBase = productBaseRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(baseId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(BASE_NOT_FOUND_MESSAGE));

        if (productRepository.existsByProductBaseIdAndActiveTrue(lockedBase.getId())) {
            throw new BusinessRuleException("Não é possível desativar uma base estrutural que possui produtos ativos vinculados");
        }

        if (productCrustRepository.existsByProductBaseIdAndActiveTrue(lockedBase.getId())) {
            throw new BusinessRuleException("Não é possível desativar uma base estrutural que possui bordas ativas vinculadas");
        }

        lockedBase.deactivate();
        productBaseRepository.save(lockedBase);
    }

    private List<ProductBaseItem> persistBaseItems(
            ProductBase base,
            Map<UUID, BigDecimal> validatedItems,
            Map<UUID, StockItem> lockedStockItems
    ) {
        List<ProductBaseItem> entities = validatedItems.entrySet().stream()
                .map(entry -> ProductBaseItem.builder()
                        .productBase(base)
                        .stockItem(lockedStockItems.get(entry.getKey()))
                        .quantity(entry.getValue())
                        .build())
                .toList();

        List<ProductBaseItem> saved = productBaseItemRepository.saveAllAndFlush(entities);
        return saved.stream()
                .sorted(Comparator.comparing(item -> item.getStockItem().getName(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private Map<UUID, StockItem> lockAndValidateStockItems(UUID stockPoolId, Set<UUID> stockItemIds) {
        // Ordenação determinística por UUID para eliminar qualquer risco de deadlock entre transações concorrentes
        List<UUID> sortedIds = stockItemIds.stream().sorted().toList();
        Map<UUID, StockItem> lockedMap = new LinkedHashMap<>();
        for (UUID stockItemId : sortedIds) {
            StockItem item = stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(stockItemId, stockPoolId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Insumo informado na base estrutural não foi encontrado ou está inativo neste centro de estoque"
                    ));
            lockedMap.put(item.getId(), item);
        }
        return lockedMap;
    }

    private Map<UUID, BigDecimal> validateAndNormalizeIngredients(List<RecipeIngredientInput> rawItems) {
        if (rawItems == null || rawItems.isEmpty()) {
            throw new BusinessRuleException("A base estrutural deve possuir pelo menos um insumo vinculado");
        }

        Map<UUID, BigDecimal> normalized = new LinkedHashMap<>();
        Set<UUID> seenIds = new HashSet<>();

        for (RecipeIngredientInput input : rawItems) {
            if (input == null || input.getStockItemId() == null) {
                throw new BusinessRuleException("Todos os insumos da base estrutural devem informar um stockItemId válido");
            }
            if (!seenIds.add(input.getStockItemId())) {
                throw new BusinessRuleException("Não é permitido informar o mesmo insumo mais de uma vez na base estrutural");
            }
            BigDecimal qty = normalizePositiveQuantity(input.getQuantity());
            normalized.put(input.getStockItemId(), qty);
        }
        return normalized;
    }

    private BigDecimal normalizePositiveQuantity(BigDecimal rawQuantity) {
        if (rawQuantity == null) {
            throw new BusinessRuleException("A quantidade de cada insumo na base estrutural é obrigatória");
        }
        if (rawQuantity.stripTrailingZeros().scale() > 3) {
            throw new BusinessRuleException("A quantidade do insumo aceita no máximo 3 casas decimais");
        }
        if (rawQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("A quantidade de cada insumo na base estrutural deve ser maior que zero");
        }
        if (rawQuantity.compareTo(MAX_QUANTITY) > 0) {
            throw new BusinessRuleException("A quantidade do insumo excede o limite suportado");
        }
        return rawQuantity.setScale(3, RoundingMode.UNNECESSARY);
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

    private String normalizeCode(String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            throw new IllegalArgumentException("O código da base estrutural é obrigatório");
        }
        return rawCode.trim().toUpperCase(Locale.ROOT);
    }
}