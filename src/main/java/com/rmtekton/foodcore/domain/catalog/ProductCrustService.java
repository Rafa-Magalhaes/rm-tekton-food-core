package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ConflictException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemRepository;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolRepository;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.domain.store.StoreRepository;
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
public class ProductCrustService {

    private static final String POOL_NOT_FOUND_MESSAGE = "Centro de estoque não encontrado";
    private static final String BASE_NOT_FOUND_MESSAGE = "Base estrutural não encontrada neste centro de estoque";
    private static final String CRUST_NOT_FOUND_MESSAGE = "Borda recheada não encontrada neste centro de estoque";
    private static final String SKU_CONFLICT_MESSAGE = "Já existe uma borda ativa com este SKU neste centro de estoque";
    private static final String STORE_NOT_FOUND_MESSAGE = "Loja não encontrada";
    private static final BigDecimal MAX_PRICE = new BigDecimal("99999999.99");
    private static final BigDecimal MAX_QUANTITY = new BigDecimal("999999999.999");

    private final ProductCrustRepository productCrustRepository;
    private final ProductCrustRecipeItemRepository productCrustRecipeItemRepository;
    private final ProductCrustPauseReasonRepository productCrustPauseReasonRepository;
    private final ProductBaseRepository productBaseRepository;
    private final StockPoolRepository stockPoolRepository;
    private final StockItemRepository stockItemRepository;
    private final StoreRepository storeRepository;

    @Transactional
    public ProductCrustDetails create(
            UUID stockPoolId,
            UUID productBaseId,
            String rawName,
            String rawSku,
            String rawDescription,
            BigDecimal rawPrice,
            List<RecipeIngredientInput> rawRecipeItems
    ) {
        if (stockPoolId == null) {
            throw new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE);
        }
        if (productBaseId == null) {
            throw new BusinessRuleException("A borda recheada deve estar vinculada a uma base estrutural");
        }

        String sanitizedName = sanitizeRequiredText(rawName, "O nome da borda recheada é obrigatório");
        String normalizedSku = normalizeSku(rawSku);
        String sanitizedDescription = sanitizeOptionalText(rawDescription);
        BigDecimal price = normalizePrice(rawPrice);
        Map<UUID, BigDecimal> validatedRecipeItems = validateAndNormalizeIngredients(rawRecipeItems);

        StockPool activePool = stockPoolRepository.findByIdAndActiveTrueForUpdate(stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE));

        ProductBase lockedBase = productBaseRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(productBaseId, activePool.getId())
                .orElseThrow(() -> new ResourceNotFoundException(BASE_NOT_FOUND_MESSAGE));

        if (!lockedBase.isAllowCrust()) {
            throw new BusinessRuleException("A base estrutural selecionada não permite bordas recheadas");
        }

        if (productCrustRepository.existsByStockPoolIdAndSkuAndActiveTrue(activePool.getId(), normalizedSku)) {
            throw new ConflictException(SKU_CONFLICT_MESSAGE);
        }

        Map<UUID, StockItem> lockedStockItems = lockAndValidateStockItems(activePool.getId(), validatedRecipeItems.keySet());

        ProductCrust crust = ProductCrust.builder()
                .stockPool(activePool)
                .productBase(lockedBase)
                .name(sanitizedName)
                .sku(normalizedSku)
                .description(sanitizedDescription)
                .price(price)
                .available(true)
                .active(true)
                .build();

        ProductCrust savedCrust;
        try {
            savedCrust = productCrustRepository.saveAndFlush(crust);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(SKU_CONFLICT_MESSAGE);
        }

        List<ProductCrustRecipeItem> persistedRecipe = persistRecipeItems(savedCrust, validatedRecipeItems, lockedStockItems);

        return ProductCrustDetails.builder()
                .crust(savedCrust)
                .recipeItems(persistedRecipe)
                .pauseReasons(List.of())
                .build();
    }

    @Transactional(readOnly = true)
    public List<ProductCrustDetails> findAllActiveByPool(UUID stockPoolId) {
        ensurePoolExists(stockPoolId);
        List<ProductCrust> crusts = productCrustRepository.findAllByStockPoolIdAndActiveTrueOrderByNameAsc(stockPoolId);
        if (crusts.isEmpty()) {
            return List.of();
        }

        List<UUID> crustIds = crusts.stream().map(ProductCrust::getId).toList();

        Map<UUID, List<ProductCrustRecipeItem>> recipesByCrust = new HashMap<>();
        for (ProductCrustRecipeItem item : productCrustRecipeItemRepository.findAllWithStockItemByCrustIds(crustIds)) {
            recipesByCrust.computeIfAbsent(item.getProductCrustId(), ignored -> new ArrayList<>()).add(item);
        }

        Map<UUID, List<ProductCrustPauseReason>> reasonsByCrust = new HashMap<>();
        for (ProductCrustPauseReason reason : productCrustPauseReasonRepository.findAllWithStockItemByCrustIds(crustIds)) {
            reasonsByCrust.computeIfAbsent(reason.getProductCrustId(), ignored -> new ArrayList<>()).add(reason);
        }

        return crusts.stream()
                .map(crust -> ProductCrustDetails.builder()
                        .crust(crust)
                        .recipeItems(recipesByCrust.getOrDefault(crust.getId(), List.of()))
                        .pauseReasons(reasonsByCrust.getOrDefault(crust.getId(), List.of()))
                        .build())
                .toList();
    }

    @Transactional(readOnly = true)
    public ProductCrustDetails findActiveByIdAndPool(UUID stockPoolId, UUID crustId) {
        if (stockPoolId == null || crustId == null) {
            throw new ResourceNotFoundException(CRUST_NOT_FOUND_MESSAGE);
        }
        ProductCrust crust = productCrustRepository.findByIdAndStockPoolIdAndActiveTrue(crustId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(CRUST_NOT_FOUND_MESSAGE));

        List<ProductCrustRecipeItem> recipeItems = productCrustRecipeItemRepository.findAllWithStockItemByCrustId(crust.getId());
        List<ProductCrustPauseReason> pauseReasons = productCrustPauseReasonRepository.findAllWithStockItemByCrustId(crust.getId());

        return ProductCrustDetails.builder()
                .crust(crust)
                .recipeItems(recipeItems)
                .pauseReasons(pauseReasons)
                .build();
    }

    @Transactional(readOnly = true)
    public List<ProductCrust> findPublicCrustsByStoreCode(String rawStoreCode) {
        if (rawStoreCode == null || rawStoreCode.isBlank()) {
            throw new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE);
        }
        String normalizedCode = rawStoreCode.trim().toUpperCase(Locale.ROOT);
        Store store = storeRepository.findByCodeAndActiveTrue(normalizedCode)
                .orElseThrow(() -> new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE));

        return productCrustRepository.findAllByStockPoolIdAndActiveTrueAndAvailableTrueOrderByNameAsc(store.getStockPoolId());
    }

    @Transactional
    public ProductCrustDetails update(
            UUID stockPoolId,
            UUID crustId,
            UUID productBaseId,
            String rawName,
            String rawSku,
            String rawDescription,
            BigDecimal rawPrice,
            List<RecipeIngredientInput> rawRecipeItems
    ) {
        if (stockPoolId == null || crustId == null) {
            throw new ResourceNotFoundException(CRUST_NOT_FOUND_MESSAGE);
        }
        if (productBaseId == null) {
            throw new BusinessRuleException("A borda recheada deve estar vinculada a uma base estrutural");
        }

        String sanitizedName = sanitizeRequiredText(rawName, "O nome da borda recheada é obrigatório");
        String normalizedSku = normalizeSku(rawSku);
        String sanitizedDescription = sanitizeOptionalText(rawDescription);
        BigDecimal price = normalizePrice(rawPrice);
        Map<UUID, BigDecimal> validatedRecipeItems = validateAndNormalizeIngredients(rawRecipeItems);

        ProductCrust lockedCrust = productCrustRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(crustId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(CRUST_NOT_FOUND_MESSAGE));

        ProductBase lockedBase = productBaseRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(productBaseId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(BASE_NOT_FOUND_MESSAGE));

        if (!lockedBase.isAllowCrust()) {
            throw new BusinessRuleException("A base estrutural selecionada não permite bordas recheadas");
        }

        if (productCrustRepository.existsAnotherActiveByPoolAndSku(stockPoolId, normalizedSku, lockedCrust.getId())) {
            throw new ConflictException(SKU_CONFLICT_MESSAGE);
        }

        Map<UUID, StockItem> lockedStockItems = lockAndValidateStockItems(stockPoolId, validatedRecipeItems.keySet());

        lockedCrust.updateDetails(lockedBase, sanitizedName, normalizedSku, sanitizedDescription, price);
        try {
            productCrustRepository.saveAndFlush(lockedCrust);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(SKU_CONFLICT_MESSAGE);
        }

        productCrustRecipeItemRepository.deleteAllByProductCrustId(lockedCrust.getId());
        List<ProductCrustRecipeItem> persistedRecipe = persistRecipeItems(lockedCrust, validatedRecipeItems, lockedStockItems);
        List<ProductCrustPauseReason> pauseReasons = productCrustPauseReasonRepository.findAllWithStockItemByCrustId(lockedCrust.getId());

        return ProductCrustDetails.builder()
                .crust(lockedCrust)
                .recipeItems(persistedRecipe)
                .pauseReasons(pauseReasons)
                .build();
    }

    @Transactional
    public ProductCrustDetails updateAvailability(UUID stockPoolId, UUID crustId, boolean available) {
        if (stockPoolId == null || crustId == null) {
            throw new ResourceNotFoundException(CRUST_NOT_FOUND_MESSAGE);
        }
        ProductCrust lockedCrust = productCrustRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(crustId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(CRUST_NOT_FOUND_MESSAGE));

        if (!available) {
            if (!productCrustPauseReasonRepository.existsByProductCrustIdAndReasonType(lockedCrust.getId(), PauseReasonType.MANUAL)) {
                ProductCrustPauseReason manualReason = ProductCrustPauseReason.builder()
                        .productCrust(lockedCrust)
                        .reasonType(PauseReasonType.MANUAL)
                        .stockItem(null)
                        .build();
                productCrustPauseReasonRepository.saveAndFlush(manualReason);
            }
            lockedCrust.changeAvailability(false);
        } else {
            // Despausa individual é soberana: limpa todas as travas apenas desta borda
            productCrustPauseReasonRepository.deleteAllByProductCrustId(lockedCrust.getId());
            lockedCrust.changeAvailability(true);
        }

        productCrustRepository.saveAndFlush(lockedCrust);

        List<ProductCrustRecipeItem> recipeItems = productCrustRecipeItemRepository.findAllWithStockItemByCrustId(lockedCrust.getId());
        List<ProductCrustPauseReason> pauseReasons = productCrustPauseReasonRepository.findAllWithStockItemByCrustId(lockedCrust.getId());

        return ProductCrustDetails.builder()
                .crust(lockedCrust)
                .recipeItems(recipeItems)
                .pauseReasons(pauseReasons)
                .build();
    }

    @Transactional
    public void deactivate(UUID stockPoolId, UUID crustId) {
        if (stockPoolId == null || crustId == null) {
            throw new ResourceNotFoundException(CRUST_NOT_FOUND_MESSAGE);
        }
        ProductCrust lockedCrust = productCrustRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(crustId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(CRUST_NOT_FOUND_MESSAGE));

        productCrustPauseReasonRepository.deleteAllByProductCrustId(lockedCrust.getId());
        lockedCrust.deactivate();
        productCrustRepository.save(lockedCrust);
    }

    private List<ProductCrustRecipeItem> persistRecipeItems(
            ProductCrust crust,
            Map<UUID, BigDecimal> validatedItems,
            Map<UUID, StockItem> lockedStockItems
    ) {
        List<ProductCrustRecipeItem> entities = validatedItems.entrySet().stream()
                .map(entry -> ProductCrustRecipeItem.builder()
                        .productCrust(crust)
                        .stockItem(lockedStockItems.get(entry.getKey()))
                        .quantity(entry.getValue())
                        .build())
                .toList();

        List<ProductCrustRecipeItem> saved = productCrustRecipeItemRepository.saveAllAndFlush(entities);
        return saved.stream()
                .sorted(Comparator.comparing(item -> item.getStockItem().getName(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private Map<UUID, StockItem> lockAndValidateStockItems(UUID stockPoolId, Set<UUID> stockItemIds) {
        List<UUID> sortedIds = stockItemIds.stream().sorted().toList();
        Map<UUID, StockItem> lockedMap = new LinkedHashMap<>();
        for (UUID stockItemId : sortedIds) {
            StockItem item = stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(stockItemId, stockPoolId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Insumo informado na ficha técnica da borda não foi encontrado ou está inativo neste centro de estoque"
                    ));
            lockedMap.put(item.getId(), item);
        }
        return lockedMap;
    }

    private Map<UUID, BigDecimal> validateAndNormalizeIngredients(List<RecipeIngredientInput> rawItems) {
        if (rawItems == null || rawItems.isEmpty()) {
            throw new BusinessRuleException("Toda borda recheada deve possuir obrigatoriamente uma ficha técnica com pelo menos um insumo");
        }

        Map<UUID, BigDecimal> normalized = new LinkedHashMap<>();
        Set<UUID> seenIds = new HashSet<>();

        for (RecipeIngredientInput input : rawItems) {
            if (input == null || input.getStockItemId() == null) {
                throw new BusinessRuleException("Todos os insumos da ficha técnica da borda devem informar um stockItemId válido");
            }
            if (!seenIds.add(input.getStockItemId())) {
                throw new BusinessRuleException("Não é permitido informar o mesmo insumo mais de uma vez na ficha técnica da borda");
            }
            BigDecimal qty = normalizePositiveQuantity(input.getQuantity());
            normalized.put(input.getStockItemId(), qty);
        }
        return normalized;
    }

    private BigDecimal normalizePrice(BigDecimal rawPrice) {
        if (rawPrice == null) {
            throw new BusinessRuleException("O preço da borda recheada é obrigatório");
        }
        if (rawPrice.stripTrailingZeros().scale() > 2) {
            throw new BusinessRuleException("O preço da borda aceita no máximo 2 casas decimais");
        }
        if (rawPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("O preço da borda não pode ser negativo");
        }
        if (rawPrice.compareTo(MAX_PRICE) > 0) {
            throw new BusinessRuleException("O preço da borda excede o limite suportado");
        }
        return rawPrice.setScale(2, RoundingMode.UNNECESSARY);
    }

    private BigDecimal normalizePositiveQuantity(BigDecimal rawQuantity) {
        if (rawQuantity == null) {
            throw new BusinessRuleException("A quantidade de cada insumo na ficha técnica da borda é obrigatória");
        }
        if (rawQuantity.stripTrailingZeros().scale() > 3) {
            throw new BusinessRuleException("A quantidade do insumo aceita no máximo 3 casas decimais");
        }
        if (rawQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("A quantidade de cada insumo na ficha técnica da borda deve ser maior que zero");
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

    private String sanitizeOptionalText(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return null;
        }
        return rawValue.trim();
    }

    private String normalizeSku(String rawSku) {
        if (rawSku == null || rawSku.isBlank()) {
            throw new IllegalArgumentException("O SKU da borda recheada é obrigatório");
        }
        return rawSku.trim().toUpperCase(Locale.ROOT);
    }
}