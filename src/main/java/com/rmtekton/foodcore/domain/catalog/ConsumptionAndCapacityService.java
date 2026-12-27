package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.stock.StockHealthStatus;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockPoolRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ConsumptionAndCapacityService {

    private static final String POOL_NOT_FOUND_MESSAGE = "Centro de estoque não encontrado";
    private static final String PRODUCT_NOT_FOUND_MESSAGE = "Produto não encontrado neste centro de estoque";
    private static final String CRUST_NOT_FOUND_MESSAGE = "Borda recheada não encontrada neste centro de estoque";
    private static final BigDecimal ZERO_SCALE_3 = BigDecimal.ZERO.setScale(3, RoundingMode.UNNECESSARY);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final int MAX_SIMULATION_QUANTITY = 10_000;

    private final StockPoolRepository stockPoolRepository;
    private final ProductRepository productRepository;
    private final ProductBaseRepository productBaseRepository;
    private final ProductBaseItemRepository productBaseItemRepository;
    private final ProductRecipeItemRepository productRecipeItemRepository;
    private final ProductCrustRepository productCrustRepository;
    private final ProductCrustRecipeItemRepository productCrustRecipeItemRepository;

    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> calculateOrderItemConsumption(
            UUID stockPoolId,
            UUID primaryProductId,
            UUID secondHalfProductId,
            int quantity
    ) {
        return calculateOrderItemConsumption(stockPoolId, primaryProductId, secondHalfProductId, null, quantity);
    }

    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> calculateOrderItemConsumption(
            UUID stockPoolId,
            UUID primaryProductId,
            UUID secondHalfProductId,
            UUID productCrustId,
            int quantity
    ) {
        if (quantity < 1 || quantity > MAX_SIMULATION_QUANTITY) {
            throw new BusinessRuleException("A quantidade deve estar entre 1 e " + MAX_SIMULATION_QUANTITY);
        }
        UnitConsumptionBreakdown breakdown = computeUnitBreakdown(
                stockPoolId,
                primaryProductId,
                secondHalfProductId,
                productCrustId
        );
        BigDecimal multiplier = BigDecimal.valueOf(quantity);

        Map<UUID, BigDecimal> totalByStockItem = new LinkedHashMap<>();
        for (Map.Entry<UUID, BigDecimal> entry : breakdown.unitQuantityByStockItem().entrySet()) {
            totalByStockItem.put(
                    entry.getKey(),
                    entry.getValue().multiply(multiplier).setScale(3, RoundingMode.UNNECESSARY)
            );
        }
        return totalByStockItem;
    }

    @Transactional(readOnly = true)
    public ProductCapacityResult calculateCapacity(
            UUID stockPoolId,
            UUID primaryProductId,
            UUID secondHalfProductId
    ) {
        return calculateCapacity(stockPoolId, primaryProductId, secondHalfProductId, null);
    }

    @Transactional(readOnly = true)
    public ProductCapacityResult calculateCapacity(
            UUID stockPoolId,
            UUID primaryProductId,
            UUID secondHalfProductId,
            UUID productCrustId
    ) {
        UnitConsumptionBreakdown breakdown = computeUnitBreakdown(
                stockPoolId,
                primaryProductId,
                secondHalfProductId,
                productCrustId
        );

        long minCapacity = Long.MAX_VALUE;
        List<IngredientConsumption> ingredientResults = new ArrayList<>();

        for (Map.Entry<UUID, BigDecimal> entry : breakdown.unitQuantityByStockItem().entrySet()) {
            UUID stockItemId = entry.getKey();
            BigDecimal requiredPerUnit = entry.getValue();
            StockItem stockItem = breakdown.stockItemById().get(stockItemId);

            long supportedUnits = computeSupportedUnits(stockItem.getCurrentQuantity(), requiredPerUnit);
            if (supportedUnits < minCapacity) {
                minCapacity = supportedUnits;
            }

            ingredientResults.add(IngredientConsumption.builder()
                    .stockItemId(stockItemId)
                    .stockItemName(stockItem.getName())
                    .stockItemSku(stockItem.getSku())
                    .unitOfMeasure(stockItem.getUnitOfMeasure())
                    .requiredQuantity(requiredPerUnit)
                    .currentQuantity(stockItem.getCurrentQuantity())
                    .minimumQuantity(stockItem.getMinimumQuantity())
                    .currentHealthStatus(stockItem.getHealthStatus())
                    .maxUnitsSupported(supportedUnits)
                    .build());
        }

        ingredientResults.sort(Comparator.comparing(IngredientConsumption::getStockItemName, String.CASE_INSENSITIVE_ORDER));

        final long finalMaxCapacity = (minCapacity == Long.MAX_VALUE) ? 0L : minCapacity;
        List<UUID> bottlenecks = ingredientResults.stream()
                .filter(i -> i.getMaxUnitsSupported() == finalMaxCapacity)
                .map(IngredientConsumption::getStockItemId)
                .toList();

        return ProductCapacityResult.builder()
                .stockPoolId(stockPoolId)
                .primaryProductId(breakdown.primaryProduct().getId())
                .primaryProductName(breakdown.primaryProduct().getName())
                .secondHalfProductId(breakdown.secondHalfProduct() != null ? breakdown.secondHalfProduct().getId() : null)
                .secondHalfProductName(breakdown.secondHalfProduct() != null ? breakdown.secondHalfProduct().getName() : null)
                .productCrustId(breakdown.productCrust() != null ? breakdown.productCrust().getId() : null)
                .productCrustName(breakdown.productCrust() != null ? breakdown.productCrust().getName() : null)
                .halfAndHalf(breakdown.secondHalfProduct() != null)
                .maxProducibleUnits(finalMaxCapacity)
                .bottleneckStockItemIds(bottlenecks)
                .ingredients(ingredientResults)
                .build();
    }

    @Transactional(readOnly = true)
    public BatchSimulationResult simulateBatch(UUID stockPoolId, List<BatchSimulationItemInput> items) {
        if (stockPoolId == null || stockPoolRepository.findByIdAndActiveTrue(stockPoolId).isEmpty()) {
            throw new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE);
        }
        if (items == null || items.isEmpty()) {
            throw new BusinessRuleException("Informe pelo menos um item para simular o consumo teórico");
        }

        Map<UUID, BigDecimal> accumulatedRequired = new HashMap<>();
        Map<UUID, StockItem> stockItemsById = new HashMap<>();

        for (BatchSimulationItemInput item : items) {
            if (item == null || item.getPrimaryProductId() == null) {
                throw new BusinessRuleException("Todos os itens da simulação devem informar um produto válido");
            }
            if (item.getQuantity() < 1 || item.getQuantity() > MAX_SIMULATION_QUANTITY) {
                throw new BusinessRuleException("A quantidade de cada item na simulação deve estar entre 1 e " + MAX_SIMULATION_QUANTITY);
            }

            UnitConsumptionBreakdown breakdown = computeUnitBreakdown(
                    stockPoolId,
                    item.getPrimaryProductId(),
                    item.getSecondHalfProductId(),
                    item.getProductCrustId()
            );
            BigDecimal multiplier = BigDecimal.valueOf(item.getQuantity());

            for (Map.Entry<UUID, BigDecimal> entry : breakdown.unitQuantityByStockItem().entrySet()) {
                UUID stockItemId = entry.getKey();
                BigDecimal itemRequired = entry.getValue().multiply(multiplier).setScale(3, RoundingMode.UNNECESSARY);
                accumulatedRequired.merge(stockItemId, itemRequired, BigDecimal::add);
                stockItemsById.putIfAbsent(stockItemId, breakdown.stockItemById().get(stockItemId));
            }
        }

        List<BatchIngredientProjection> projections = new ArrayList<>();
        boolean allSufficient = true;

        for (Map.Entry<UUID, BigDecimal> entry : accumulatedRequired.entrySet()) {
            StockItem stockItem = stockItemsById.get(entry.getKey());
            BigDecimal required = entry.getValue().setScale(3, RoundingMode.UNNECESSARY);
            BigDecimal current = stockItem.getCurrentQuantity().setScale(3, RoundingMode.UNNECESSARY);
            BigDecimal projectedBalance = current.subtract(required).setScale(3, RoundingMode.UNNECESSARY);
            boolean sufficient = projectedBalance.compareTo(BigDecimal.ZERO) >= 0;
            BigDecimal shortage = sufficient ? ZERO_SCALE_3 : projectedBalance.negate().setScale(3, RoundingMode.UNNECESSARY);

            if (!sufficient) {
                allSufficient = false;
            }

            StockHealthStatus projectedStatus = StockHealthStatus.evaluate(
                    projectedBalance,
                    stockItem.getMinimumQuantity(),
                    stockItem.resolveAlertStep()
            );

            projections.add(BatchIngredientProjection.builder()
                    .stockItemId(stockItem.getId())
                    .stockItemName(stockItem.getName())
                    .stockItemSku(stockItem.getSku())
                    .unitOfMeasure(stockItem.getUnitOfMeasure())
                    .requiredQuantity(required)
                    .currentQuantity(current)
                    .projectedBalance(projectedBalance)
                    .shortage(shortage)
                    .sufficient(sufficient)
                    .currentHealthStatus(stockItem.getHealthStatus())
                    .projectedHealthStatus(projectedStatus)
                    .build());
        }

        projections.sort(Comparator.comparing(BatchIngredientProjection::getStockItemName, String.CASE_INSENSITIVE_ORDER));

        return BatchSimulationResult.builder()
                .stockPoolId(stockPoolId)
                .allSufficient(allSufficient)
                .ingredients(projections)
                .build();
    }

    private UnitConsumptionBreakdown computeUnitBreakdown(
            UUID stockPoolId,
            UUID primaryProductId,
            UUID secondHalfProductId,
            UUID productCrustId
    ) {
        if (stockPoolId == null || primaryProductId == null) {
            throw new ResourceNotFoundException(PRODUCT_NOT_FOUND_MESSAGE);
        }

        Product primaryProduct = productRepository.findByIdAndStockPoolIdAndActiveTrue(primaryProductId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(PRODUCT_NOT_FOUND_MESSAGE));

        Product secondHalfProduct = null;
        if (secondHalfProductId != null) {
            if (primaryProduct.getId().equals(secondHalfProductId)) {
                // Mesmo sabor escolhido nas duas metades (ex.: 1/2 Mussarela + 1/2 Mussarela):
                // valida se o produto aceita meio-a-meio e normaliza diretamente para 1 pizza inteira
                validateHalfAndHalfCompatibility(primaryProduct, primaryProduct);
            } else {
                secondHalfProduct = productRepository.findByIdAndStockPoolIdAndActiveTrue(secondHalfProductId, stockPoolId)
                        .orElseThrow(() -> new ResourceNotFoundException("Segundo sabor não encontrado neste centro de estoque"));

                validateHalfAndHalfCompatibility(primaryProduct, secondHalfProduct);
            }
        }

        ProductCrust productCrust = null;
        if (productCrustId != null) {
            productCrust = validateAndLoadCrust(stockPoolId, primaryProduct, secondHalfProduct, productCrustId);
        }

        // Acumulador em escala 4: divisão por 2 de números de 3 casas decimais é sempre exata na 4ª casa
        Map<UUID, BigDecimal> scale4Totals = new LinkedHashMap<>();
        Map<UUID, StockItem> stockItemById = new HashMap<>();

        // 1) Base estrutural: entra UMA ÚNICA VEZ (100%), tanto em pizza inteira quanto em meio-a-meio
        if (primaryProduct.getProductBaseId() != null) {
            List<ProductBaseItem> baseItems = productBaseItemRepository.findAllWithStockItemByBaseId(
                    primaryProduct.getProductBaseId()
            );
            for (ProductBaseItem baseItem : baseItems) {
                BigDecimal baseQtyScale4 = baseItem.getQuantity().setScale(4, RoundingMode.UNNECESSARY);
                scale4Totals.merge(baseItem.getStockItemId(), baseQtyScale4, BigDecimal::add);
                stockItemById.putIfAbsent(baseItem.getStockItemId(), baseItem.getStockItem());
            }
        }

        // 2) Receita do produto primário (100% se inteira ou se as duas metades forem idênticas; 50% de cada se meio-a-meio)
        List<ProductRecipeItem> primaryRecipe = productRecipeItemRepository.findAllWithStockItemByProductId(primaryProduct.getId());
        if (secondHalfProduct == null) {
            for (ProductRecipeItem recipeItem : primaryRecipe) {
                BigDecimal qtyScale4 = recipeItem.getQuantity().setScale(4, RoundingMode.UNNECESSARY);
                scale4Totals.merge(recipeItem.getStockItemId(), qtyScale4, BigDecimal::add);
                stockItemById.putIfAbsent(recipeItem.getStockItemId(), recipeItem.getStockItem());
            }
        } else {
            addHalfRecipe(primaryRecipe, scale4Totals, stockItemById);
            List<ProductRecipeItem> secondRecipe = productRecipeItemRepository.findAllWithStockItemByProductId(secondHalfProduct.getId());
            addHalfRecipe(secondRecipe, scale4Totals, stockItemById);
        }

        // 3) Borda recheada (100% da ficha técnica da borda somada no MESMO acumulador antes de arredondar)
        if (productCrust != null) {
            List<ProductCrustRecipeItem> crustRecipe = productCrustRecipeItemRepository.findAllWithStockItemByCrustId(
                    productCrust.getId()
            );
            if (crustRecipe.isEmpty()) {
                throw new BusinessRuleException("A borda selecionada não possui ficha técnica configurada para cálculo de consumo");
            }
            for (ProductCrustRecipeItem crustItem : crustRecipe) {
                BigDecimal qtyScale4 = crustItem.getQuantity().setScale(4, RoundingMode.UNNECESSARY);
                scale4Totals.merge(crustItem.getStockItemId(), qtyScale4, BigDecimal::add);
                stockItemById.putIfAbsent(crustItem.getStockItemId(), crustItem.getStockItem());
            }
        }

        if (scale4Totals.isEmpty()) {
            throw new BusinessRuleException("Este produto não possui ficha técnica configurada para cálculo de consumo");
        }

        // 4) Consolidação para 3 casas decimais com arredondamento conservador para cima (CEILING) apenas no total final por insumo
        Map<UUID, BigDecimal> finalScale3Totals = new LinkedHashMap<>();
        for (Map.Entry<UUID, BigDecimal> entry : scale4Totals.entrySet()) {
            BigDecimal consolidated = entry.getValue().setScale(3, RoundingMode.CEILING);
            finalScale3Totals.put(entry.getKey(), consolidated);
        }

        return new UnitConsumptionBreakdown(primaryProduct, secondHalfProduct, productCrust, finalScale3Totals, stockItemById);
    }

    private ProductCrust validateAndLoadCrust(
            UUID stockPoolId,
            Product primaryProduct,
            Product secondHalfProduct,
            UUID productCrustId
    ) {
        if (!primaryProduct.isPizzaCategory()
                || (secondHalfProduct != null && !secondHalfProduct.isPizzaCategory())) {
            throw new BusinessRuleException("Apenas pizzas podem receber borda recheada");
        }
        if (primaryProduct.isPromotional()
                || (secondHalfProduct != null && secondHalfProduct.isPromotional())) {
            throw new BusinessRuleException("Produtos promocionais não permitem adição de borda recheada");
        }
        if (primaryProduct.getProductBaseId() == null) {
            throw new BusinessRuleException("Apenas pizzas vinculadas a uma base estrutural que aceita borda podem receber borda recheada");
        }

        ProductBase base = productBaseRepository.findByIdAndStockPoolIdAndActiveTrue(
                        primaryProduct.getProductBaseId(),
                        stockPoolId
                )
                .orElseThrow(() -> new ResourceNotFoundException("Base estrutural do produto não encontrada neste centro de estoque"));

        if (!base.isAllowCrust()) {
            throw new BusinessRuleException("A base estrutural desta pizza não permite adição de borda recheada");
        }

        ProductCrust crust = productCrustRepository.findByIdAndStockPoolIdAndActiveTrue(productCrustId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(CRUST_NOT_FOUND_MESSAGE));

        if (!base.getId().equals(crust.getProductBaseId())) {
            throw new BusinessRuleException("A borda selecionada não é compatível com a base estrutural (tamanho) desta pizza");
        }

        return crust;
    }

    private void validateHalfAndHalfCompatibility(Product primary, Product secondHalf) {
        if (primary.isPromotional() || secondHalf.isPromotional()) {
            throw new BusinessRuleException("Produtos promocionais não permitem montagem meio-a-meio");
        }
        if (!primary.isAllowHalfAndHalf() || !secondHalf.isAllowHalfAndHalf()) {
            throw new BusinessRuleException("Ambos os sabores selecionados precisam permitir montagem meio-a-meio");
        }
        if (primary.getProductBaseId() == null || secondHalf.getProductBaseId() == null) {
            throw new BusinessRuleException("Produtos meio-a-meio precisam estar vinculados a uma base estrutural");
        }
        if (!primary.getProductBaseId().equals(secondHalf.getProductBaseId())) {
            throw new BusinessRuleException("Os dois sabores da pizza meio-a-meio devem pertencer à mesma base estrutural (tamanho)");
        }
    }

    private void addHalfRecipe(
            List<ProductRecipeItem> recipeItems,
            Map<UUID, BigDecimal> scale4Totals,
            Map<UUID, StockItem> stockItemById
    ) {
        for (ProductRecipeItem item : recipeItems) {
            BigDecimal halfExact = item.getQuantity()
                    .setScale(4, RoundingMode.UNNECESSARY)
                    .divide(TWO, 4, RoundingMode.UNNECESSARY);
            scale4Totals.merge(item.getStockItemId(), halfExact, BigDecimal::add);
            stockItemById.putIfAbsent(item.getStockItemId(), item.getStockItem());
        }
    }

    private long computeSupportedUnits(BigDecimal currentQuantity, BigDecimal requiredPerUnit) {
        if (currentQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            return 0L;
        }
        return currentQuantity.divideToIntegralValue(requiredPerUnit).longValue();
    }

    private record UnitConsumptionBreakdown(
            Product primaryProduct,
            Product secondHalfProduct,
            ProductCrust productCrust,
            Map<UUID, BigDecimal> unitQuantityByStockItem,
            Map<UUID, StockItem> stockItemById
    ) {
    }
}