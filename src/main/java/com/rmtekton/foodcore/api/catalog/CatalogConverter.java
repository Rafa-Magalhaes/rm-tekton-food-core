package com.rmtekton.foodcore.api.catalog;

import com.rmtekton.foodcore.api.catalog.dto.BatchIngredientProjectionResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.BatchSimulationItemRequestDTO;
import com.rmtekton.foodcore.api.catalog.dto.BatchSimulationResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.IngredientConsumptionResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.ProductBaseResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.ProductCapacityResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.ProductResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.PublicMenuProductResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.RecipeIngredientRequestDTO;
import com.rmtekton.foodcore.api.catalog.dto.RecipeIngredientResponseDTO;
import com.rmtekton.foodcore.domain.catalog.BatchIngredientProjection;
import com.rmtekton.foodcore.domain.catalog.BatchSimulationItemInput;
import com.rmtekton.foodcore.domain.catalog.BatchSimulationResult;
import com.rmtekton.foodcore.domain.catalog.IngredientConsumption;
import com.rmtekton.foodcore.domain.catalog.Product;
import com.rmtekton.foodcore.domain.catalog.ProductBase;
import com.rmtekton.foodcore.domain.catalog.ProductBaseDetails;
import com.rmtekton.foodcore.domain.catalog.ProductBaseItem;
import com.rmtekton.foodcore.domain.catalog.ProductCapacityResult;
import com.rmtekton.foodcore.domain.catalog.ProductCategory;
import com.rmtekton.foodcore.domain.catalog.ProductDetails;
import com.rmtekton.foodcore.domain.catalog.ProductRecipeItem;
import com.rmtekton.foodcore.domain.catalog.RecipeIngredientInput;
import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.stock.StockItem;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Component
public class CatalogConverter {

    public ProductCategory parseCategory(String rawCategory) {
        if (rawCategory == null || rawCategory.isBlank()) {
            throw new BusinessRuleException("A categoria do produto é obrigatória");
        }
        try {
            return ProductCategory.valueOf(rawCategory.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException(
                    "Categoria inválida. Valores aceitos: SAVORY_PIZZA, SWEET_PIZZA, DRINK, SIDE, OTHER"
            );
        }
    }

    public List<RecipeIngredientInput> toIngredientInputs(List<RecipeIngredientRequestDTO> requests) {
        if (requests == null) {
            return List.of();
        }
        return requests.stream()
                .filter(Objects::nonNull)
                .map(item -> RecipeIngredientInput.builder()
                        .stockItemId(item.getStockItemId())
                        .quantity(item.getQuantity())
                        .build())
                .toList();
    }

    public List<BatchSimulationItemInput> toBatchSimulationInputs(List<BatchSimulationItemRequestDTO> requests) {
        if (requests == null) {
            return List.of();
        }
        return requests.stream()
                .filter(Objects::nonNull)
                .map(item -> BatchSimulationItemInput.builder()
                        .primaryProductId(item.getPrimaryProductId())
                        .secondHalfProductId(item.getSecondHalfProductId())
                        .quantity(item.getQuantity() != null ? item.getQuantity() : 0)
                        .build())
                .toList();
    }

    public ProductBaseResponseDTO toBaseResponse(ProductBaseDetails details) {
        ProductBase base = details.getBase();
        List<RecipeIngredientResponseDTO> items = details.getItems().stream()
                .map(this::toBaseIngredientResponse)
                .toList();

        return ProductBaseResponseDTO.builder()
                .id(base.getId())
                .stockPoolId(base.getStockPoolId())
                .name(base.getName())
                .code(base.getCode())
                .active(base.isActive())
                .items(items)
                .createdAt(base.getCreatedAt())
                .updatedAt(base.getUpdatedAt())
                .build();
    }

    public ProductResponseDTO toProductResponse(ProductDetails details) {
        Product product = details.getProduct();
        List<RecipeIngredientResponseDTO> baseItems = details.getBaseItems().stream()
                .map(this::toBaseIngredientResponse)
                .toList();
        List<RecipeIngredientResponseDTO> recipeItems = details.getRecipeItems().stream()
                .map(this::toRecipeIngredientResponse)
                .toList();

        return ProductResponseDTO.builder()
                .id(product.getId())
                .stockPoolId(product.getStockPoolId())
                .productBaseId(product.getProductBaseId())
                .name(product.getName())
                .sku(product.getSku())
                .category(product.getCategory())
                .description(product.getDescription())
                .imageUrl(product.getImageUrl())
                .price(product.getPrice())
                .allowHalfAndHalf(product.isAllowHalfAndHalf())
                .available(product.isAvailable())
                .active(product.isActive())
                .baseItems(baseItems)
                .recipeItems(recipeItems)
                .createdAt(product.getCreatedAt())
                .updatedAt(product.getUpdatedAt())
                .build();
    }

    public PublicMenuProductResponseDTO toPublicMenuResponse(Product product) {
        return PublicMenuProductResponseDTO.builder()
                .id(product.getId())
                .productBaseId(product.getProductBaseId())
                .name(product.getName())
                .category(product.getCategory())
                .description(product.getDescription())
                .imageUrl(product.getImageUrl())
                .price(product.getPrice())
                .allowHalfAndHalf(product.isAllowHalfAndHalf())
                .build();
    }

    public ProductCapacityResponseDTO toCapacityResponse(ProductCapacityResult result) {
        List<IngredientConsumptionResponseDTO> ingredients = result.getIngredients().stream()
                .map(this::toIngredientConsumptionResponse)
                .toList();

        return ProductCapacityResponseDTO.builder()
                .stockPoolId(result.getStockPoolId())
                .primaryProductId(result.getPrimaryProductId())
                .primaryProductName(result.getPrimaryProductName())
                .secondHalfProductId(result.getSecondHalfProductId())
                .secondHalfProductName(result.getSecondHalfProductName())
                .halfAndHalf(result.isHalfAndHalf())
                .maxProducibleUnits(result.getMaxProducibleUnits())
                .bottleneckStockItemIds(result.getBottleneckStockItemIds())
                .ingredients(ingredients)
                .build();
    }

    public BatchSimulationResponseDTO toBatchSimulationResponse(BatchSimulationResult result) {
        List<BatchIngredientProjectionResponseDTO> projections = result.getIngredients().stream()
                .map(this::toBatchProjectionResponse)
                .toList();

        return BatchSimulationResponseDTO.builder()
                .stockPoolId(result.getStockPoolId())
                .allSufficient(result.isAllSufficient())
                .ingredients(projections)
                .build();
    }

    private RecipeIngredientResponseDTO toBaseIngredientResponse(ProductBaseItem item) {
        StockItem stockItem = item.getStockItem();
        return RecipeIngredientResponseDTO.builder()
                .stockItemId(item.getStockItemId())
                .stockItemName(stockItem.getName())
                .stockItemSku(stockItem.getSku())
                .unitOfMeasure(stockItem.getUnitOfMeasure())
                .quantity(item.getQuantity())
                .currentStockQuantity(stockItem.getCurrentQuantity())
                .stockHealthStatus(stockItem.getHealthStatus())
                .build();
    }

    private RecipeIngredientResponseDTO toRecipeIngredientResponse(ProductRecipeItem item) {
        StockItem stockItem = item.getStockItem();
        return RecipeIngredientResponseDTO.builder()
                .stockItemId(item.getStockItemId())
                .stockItemName(stockItem.getName())
                .stockItemSku(stockItem.getSku())
                .unitOfMeasure(stockItem.getUnitOfMeasure())
                .quantity(item.getQuantity())
                .currentStockQuantity(stockItem.getCurrentQuantity())
                .stockHealthStatus(stockItem.getHealthStatus())
                .build();
    }

    private IngredientConsumptionResponseDTO toIngredientConsumptionResponse(IngredientConsumption item) {
        return IngredientConsumptionResponseDTO.builder()
                .stockItemId(item.getStockItemId())
                .stockItemName(item.getStockItemName())
                .stockItemSku(item.getStockItemSku())
                .unitOfMeasure(item.getUnitOfMeasure())
                .requiredQuantity(item.getRequiredQuantity())
                .currentQuantity(item.getCurrentQuantity())
                .minimumQuantity(item.getMinimumQuantity())
                .currentHealthStatus(item.getCurrentHealthStatus())
                .maxUnitsSupported(item.getMaxUnitsSupported())
                .build();
    }

    private BatchIngredientProjectionResponseDTO toBatchProjectionResponse(BatchIngredientProjection item) {
        return BatchIngredientProjectionResponseDTO.builder()
                .stockItemId(item.getStockItemId())
                .stockItemName(item.getStockItemName())
                .stockItemSku(item.getStockItemSku())
                .unitOfMeasure(item.getUnitOfMeasure())
                .requiredQuantity(item.getRequiredQuantity())
                .currentQuantity(item.getCurrentQuantity())
                .projectedBalance(item.getProjectedBalance())
                .shortage(item.getShortage())
                .sufficient(item.isSufficient())
                .currentHealthStatus(item.getCurrentHealthStatus())
                .projectedHealthStatus(item.getProjectedHealthStatus())
                .build();
    }
}