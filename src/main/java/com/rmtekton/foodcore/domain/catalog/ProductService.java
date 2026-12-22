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
public class ProductService {

    private static final String POOL_NOT_FOUND_MESSAGE = "Centro de estoque não encontrado";
    private static final String BASE_NOT_FOUND_MESSAGE = "Base estrutural não encontrada neste centro de estoque";
    private static final String PRODUCT_NOT_FOUND_MESSAGE = "Produto não encontrado neste centro de estoque";
    private static final String STORE_NOT_FOUND_MESSAGE = "Loja não encontrada";
    private static final String SKU_CONFLICT_MESSAGE = "Já existe um produto ativo com este SKU neste centro de estoque";
    private static final BigDecimal MAX_QUANTITY = new BigDecimal("999999999.999");
    private static final BigDecimal MAX_PRICE = new BigDecimal("99999999.99");

    private final ProductRepository productRepository;
    private final ProductRecipeItemRepository productRecipeItemRepository;
    private final ProductBaseRepository productBaseRepository;
    private final ProductBaseItemRepository productBaseItemRepository;
    private final StockPoolRepository stockPoolRepository;
    private final StockItemRepository stockItemRepository;
    private final StoreRepository storeRepository;

    @Transactional
    public ProductDetails create(
            UUID stockPoolId,
            UUID productBaseId,
            String rawName,
            String rawSku,
            ProductCategory category,
            String rawDescription,
            String rawImageUrl,
            BigDecimal rawPrice,
            boolean allowHalfAndHalf,
            List<RecipeIngredientInput> rawRecipeItems
    ) {
        if (stockPoolId == null) {
            throw new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE);
        }
        String sanitizedName = sanitizeRequiredText(rawName, "O nome do produto é obrigatório");
        String normalizedSku = normalizeSku(rawSku);
        if (category == null) {
            throw new IllegalArgumentException("A categoria do produto é obrigatória");
        }
        String sanitizedDescription = sanitizeOptionalText(rawDescription);
        String sanitizedImageUrl = sanitizeOptionalImageUrl(rawImageUrl);
        BigDecimal normalizedPrice = normalizePrice(rawPrice);

        if (allowHalfAndHalf && productBaseId == null) {
            throw new BusinessRuleException("Produtos que permitem meio-a-meio devem estar vinculados a uma base estrutural");
        }

        Map<UUID, BigDecimal> validatedRecipeItems = validateAndNormalizeIngredients(rawRecipeItems);

        StockPool activePool = stockPoolRepository.findByIdAndActiveTrueForUpdate(stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE));

        ProductBase activeBase = null;
        if (productBaseId != null) {
            activeBase = productBaseRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(productBaseId, activePool.getId())
                    .orElseThrow(() -> new ResourceNotFoundException(BASE_NOT_FOUND_MESSAGE));
        }

        if (productRepository.existsByStockPoolIdAndSkuAndActiveTrue(activePool.getId(), normalizedSku)) {
            throw new ConflictException(SKU_CONFLICT_MESSAGE);
        }

        Map<UUID, StockItem> lockedStockItems = lockAndValidateStockItems(activePool.getId(), validatedRecipeItems.keySet());

        Product product = Product.builder()
                .stockPool(activePool)
                .productBase(activeBase)
                .name(sanitizedName)
                .sku(normalizedSku)
                .category(category)
                .description(sanitizedDescription)
                .imageUrl(sanitizedImageUrl)
                .price(normalizedPrice)
                .allowHalfAndHalf(allowHalfAndHalf)
                .available(true)
                .active(true)
                .build();

        Product savedProduct;
        try {
            savedProduct = productRepository.saveAndFlush(product);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(SKU_CONFLICT_MESSAGE);
        }

        List<ProductRecipeItem> persistedRecipe = persistRecipeItems(savedProduct, validatedRecipeItems, lockedStockItems);
        List<ProductBaseItem> baseItems = activeBase != null
                ? productBaseItemRepository.findAllWithStockItemByBaseId(activeBase.getId())
                : List.of();

        return ProductDetails.builder()
                .product(savedProduct)
                .baseItems(baseItems)
                .recipeItems(persistedRecipe)
                .build();
    }

    @Transactional(readOnly = true)
    public List<ProductDetails> findAllActiveByPool(UUID stockPoolId) {
        ensurePoolExists(stockPoolId);
        List<Product> products = productRepository.findAllByStockPoolIdAndActiveTrueOrderByCategoryAscNameAsc(stockPoolId);
        if (products.isEmpty()) {
            return List.of();
        }

        List<UUID> productIds = products.stream().map(Product::getId).toList();
        Map<UUID, List<ProductRecipeItem>> recipesByProduct = new HashMap<>();
        for (ProductRecipeItem item : productRecipeItemRepository.findAllWithStockItemByProductIds(productIds)) {
            recipesByProduct.computeIfAbsent(item.getProductId(), ignored -> new ArrayList<>()).add(item);
        }

        List<UUID> baseIds = products.stream()
                .map(Product::getProductBaseId)
                .filter(id -> id != null)
                .distinct()
                .toList();

        Map<UUID, List<ProductBaseItem>> baseItemsByBase = new HashMap<>();
        if (!baseIds.isEmpty()) {
            for (ProductBaseItem baseItem : productBaseItemRepository.findAllWithStockItemByBaseIds(baseIds)) {
                baseItemsByBase.computeIfAbsent(baseItem.getProductBaseId(), ignored -> new ArrayList<>()).add(baseItem);
            }
        }

        return products.stream()
                .map(product -> ProductDetails.builder()
                        .product(product)
                        .baseItems(product.getProductBaseId() != null
                                ? baseItemsByBase.getOrDefault(product.getProductBaseId(), List.of())
                                : List.of())
                        .recipeItems(recipesByProduct.getOrDefault(product.getId(), List.of()))
                        .build())
                .toList();
    }

    @Transactional(readOnly = true)
    public ProductDetails findActiveByIdAndPool(UUID stockPoolId, UUID productId) {
        if (stockPoolId == null || productId == null) {
            throw new ResourceNotFoundException(PRODUCT_NOT_FOUND_MESSAGE);
        }
        Product product = productRepository.findByIdAndStockPoolIdAndActiveTrue(productId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(PRODUCT_NOT_FOUND_MESSAGE));

        List<ProductRecipeItem> recipeItems = productRecipeItemRepository.findAllWithStockItemByProductId(product.getId());
        List<ProductBaseItem> baseItems = product.getProductBaseId() != null
                ? productBaseItemRepository.findAllWithStockItemByBaseId(product.getProductBaseId())
                : List.of();

        return ProductDetails.builder()
                .product(product)
                .baseItems(baseItems)
                .recipeItems(recipeItems)
                .build();
    }

    @Transactional(readOnly = true)
    public List<Product> findPublicMenuByStoreCode(String rawStoreCode) {
        if (rawStoreCode == null || rawStoreCode.isBlank()) {
            throw new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE);
        }
        String normalizedCode = rawStoreCode.trim().toUpperCase(Locale.ROOT);
        Store store = storeRepository.findAllByActiveTrueOrderByNameAsc().stream()
                .filter(s -> normalizedCode.equals(s.getCode()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE));

        return productRepository.findAllByStockPoolIdAndActiveTrueAndAvailableTrueOrderByCategoryAscNameAsc(
                store.getStockPoolId()
        );
    }

    @Transactional
    public ProductDetails update(
            UUID stockPoolId,
            UUID productId,
            UUID productBaseId,
            String rawName,
            String rawSku,
            ProductCategory category,
            String rawDescription,
            String rawImageUrl,
            BigDecimal rawPrice,
            boolean allowHalfAndHalf,
            List<RecipeIngredientInput> rawRecipeItems
    ) {
        if (stockPoolId == null || productId == null) {
            throw new ResourceNotFoundException(PRODUCT_NOT_FOUND_MESSAGE);
        }
        String sanitizedName = sanitizeRequiredText(rawName, "O nome do produto é obrigatório");
        String normalizedSku = normalizeSku(rawSku);
        if (category == null) {
            throw new IllegalArgumentException("A categoria do produto é obrigatória");
        }
        String sanitizedDescription = sanitizeOptionalText(rawDescription);
        String sanitizedImageUrl = sanitizeOptionalImageUrl(rawImageUrl);
        BigDecimal normalizedPrice = normalizePrice(rawPrice);

        if (allowHalfAndHalf && productBaseId == null) {
            throw new BusinessRuleException("Produtos que permitem meio-a-meio devem estar vinculados a uma base estrutural");
        }

        Map<UUID, BigDecimal> validatedRecipeItems = validateAndNormalizeIngredients(rawRecipeItems);

        Product lockedProduct = productRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(productId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(PRODUCT_NOT_FOUND_MESSAGE));

        ProductBase activeBase = null;
        if (productBaseId != null) {
            activeBase = productBaseRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(productBaseId, stockPoolId)
                    .orElseThrow(() -> new ResourceNotFoundException(BASE_NOT_FOUND_MESSAGE));
        }

        if (productRepository.existsAnotherActiveByPoolAndSku(stockPoolId, normalizedSku, lockedProduct.getId())) {
            throw new ConflictException(SKU_CONFLICT_MESSAGE);
        }

        Map<UUID, StockItem> lockedStockItems = lockAndValidateStockItems(stockPoolId, validatedRecipeItems.keySet());

        lockedProduct.updateDetails(
                activeBase,
                sanitizedName,
                normalizedSku,
                category,
                sanitizedDescription,
                sanitizedImageUrl,
                normalizedPrice,
                allowHalfAndHalf
        );

        try {
            productRepository.saveAndFlush(lockedProduct);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(SKU_CONFLICT_MESSAGE);
        }

        productRecipeItemRepository.deleteAllByProductId(lockedProduct.getId());
        List<ProductRecipeItem> persistedRecipe = persistRecipeItems(lockedProduct, validatedRecipeItems, lockedStockItems);
        List<ProductBaseItem> baseItems = activeBase != null
                ? productBaseItemRepository.findAllWithStockItemByBaseId(activeBase.getId())
                : List.of();

        return ProductDetails.builder()
                .product(lockedProduct)
                .baseItems(baseItems)
                .recipeItems(persistedRecipe)
                .build();
    }

    @Transactional
    public Product updateAvailability(UUID stockPoolId, UUID productId, boolean available) {
        if (stockPoolId == null || productId == null) {
            throw new ResourceNotFoundException(PRODUCT_NOT_FOUND_MESSAGE);
        }
        Product lockedProduct = productRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(productId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(PRODUCT_NOT_FOUND_MESSAGE));

        lockedProduct.changeAvailability(available);
        return productRepository.save(lockedProduct);
    }

    @Transactional
    public void deactivate(UUID stockPoolId, UUID productId) {
        if (stockPoolId == null || productId == null) {
            throw new ResourceNotFoundException(PRODUCT_NOT_FOUND_MESSAGE);
        }
        Product lockedProduct = productRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(productId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(PRODUCT_NOT_FOUND_MESSAGE));

        lockedProduct.deactivate();
        productRepository.save(lockedProduct);
    }

    private List<ProductRecipeItem> persistRecipeItems(
            Product product,
            Map<UUID, BigDecimal> validatedRecipeItems,
            Map<UUID, StockItem> lockedStockItems
    ) {
        List<ProductRecipeItem> entities = validatedRecipeItems.entrySet().stream()
                .map(entry -> ProductRecipeItem.builder()
                        .product(product)
                        .stockItem(lockedStockItems.get(entry.getKey()))
                        .quantity(entry.getValue())
                        .build())
                .toList();

        List<ProductRecipeItem> saved = productRecipeItemRepository.saveAllAndFlush(entities);
        return saved.stream()
                .sorted(Comparator.comparing(item -> item.getStockItem().getName(), String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private Map<UUID, StockItem> lockAndValidateStockItems(UUID stockPoolId, Set<UUID> stockItemIds) {
        // Ordenação determinística por UUID evita deadlocks sob criação/atualização concorrente de receitas
        List<UUID> sortedIds = stockItemIds.stream().sorted().toList();
        Map<UUID, StockItem> lockedMap = new LinkedHashMap<>();
        for (UUID stockItemId : sortedIds) {
            StockItem item = stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(stockItemId, stockPoolId)
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Insumo informado na ficha técnica não foi encontrado ou está inativo neste centro de estoque"
                    ));
            lockedMap.put(item.getId(), item);
        }
        return lockedMap;
    }

    private Map<UUID, BigDecimal> validateAndNormalizeIngredients(List<RecipeIngredientInput> rawItems) {
        if (rawItems == null || rawItems.isEmpty()) {
            throw new BusinessRuleException("Todo produto deve possuir obrigatoriamente uma ficha técnica com pelo menos um insumo");
        }

        Map<UUID, BigDecimal> normalized = new LinkedHashMap<>();
        Set<UUID> seenIds = new HashSet<>();

        for (RecipeIngredientInput input : rawItems) {
            if (input == null || input.getStockItemId() == null) {
                throw new BusinessRuleException("Todos os itens da ficha técnica devem informar um stockItemId válido");
            }
            if (!seenIds.add(input.getStockItemId())) {
                throw new BusinessRuleException("Não é permitido informar o mesmo insumo mais de uma vez na ficha técnica");
            }
            BigDecimal qty = normalizePositiveQuantity(input.getQuantity());
            normalized.put(input.getStockItemId(), qty);
        }
        return normalized;
    }

    private BigDecimal normalizePositiveQuantity(BigDecimal rawQuantity) {
        if (rawQuantity == null) {
            throw new BusinessRuleException("A quantidade de cada insumo na ficha técnica é obrigatória");
        }
        if (rawQuantity.stripTrailingZeros().scale() > 3) {
            throw new BusinessRuleException("A quantidade do insumo aceita no máximo 3 casas decimais");
        }
        if (rawQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException("A quantidade de cada insumo na ficha técnica deve ser maior que zero");
        }
        if (rawQuantity.compareTo(MAX_QUANTITY) > 0) {
            throw new BusinessRuleException("A quantidade do insumo excede o limite suportado");
        }
        return rawQuantity.setScale(3, RoundingMode.UNNECESSARY);
    }

    private BigDecimal normalizePrice(BigDecimal rawPrice) {
        if (rawPrice == null) {
            throw new BusinessRuleException("O preço de venda do produto é obrigatório");
        }
        if (rawPrice.stripTrailingZeros().scale() > 2) {
            throw new BusinessRuleException("O preço de venda aceita no máximo 2 casas decimais");
        }
        if (rawPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("O preço de venda não pode ser negativo");
        }
        if (rawPrice.compareTo(MAX_PRICE) > 0) {
            throw new BusinessRuleException("O preço de venda excede o limite suportado");
        }
        return rawPrice.setScale(2, RoundingMode.UNNECESSARY);
    }

    private String sanitizeOptionalImageUrl(String rawImageUrl) {
        if (rawImageUrl == null || rawImageUrl.isBlank()) {
            return null;
        }
        String trimmed = rawImageUrl.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            throw new BusinessRuleException("A URL da imagem deve iniciar com http:// ou https://");
        }
        return trimmed;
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
            throw new IllegalArgumentException("O SKU do produto é obrigatório");
        }
        return rawSku.trim().toUpperCase(Locale.ROOT);
    }
}