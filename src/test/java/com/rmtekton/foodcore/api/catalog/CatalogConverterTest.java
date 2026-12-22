package com.rmtekton.foodcore.api.catalog;

import com.rmtekton.foodcore.api.catalog.dto.BatchSimulationItemRequestDTO;
import com.rmtekton.foodcore.api.catalog.dto.ProductResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.PublicMenuProductResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.RecipeIngredientRequestDTO;
import com.rmtekton.foodcore.domain.catalog.BatchSimulationItemInput;
import com.rmtekton.foodcore.domain.catalog.Product;
import com.rmtekton.foodcore.domain.catalog.ProductBaseItem;
import com.rmtekton.foodcore.domain.catalog.ProductCategory;
import com.rmtekton.foodcore.domain.catalog.ProductDetails;
import com.rmtekton.foodcore.domain.catalog.ProductRecipeItem;
import com.rmtekton.foodcore.domain.catalog.RecipeIngredientInput;
import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.stock.StockHealthStatus;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogConverterTest {

    private final CatalogConverter converter = new CatalogConverter();

    @Test
    @DisplayName("Deve normalizar espaços e minúsculas em parseCategory e rejeitar categoria inexistente ou em branco")
    void shouldParseValidCategoryAndRejectInvalidOrBlankValues() {
        assertThat(converter.parseCategory("  savory_pizza ")).isEqualTo(ProductCategory.SAVORY_PIZZA);
        assertThat(converter.parseCategory("sweet_pizza")).isEqualTo(ProductCategory.SWEET_PIZZA);

        assertThatThrownBy(() -> converter.parseCategory(null))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("obrigatória");

        assertThatThrownBy(() -> converter.parseCategory("   "))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("obrigatória");

        assertThatThrownBy(() -> converter.parseCategory("PIZZA_GIGANTE"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Categoria inválida");
    }

    @Test
    @DisplayName("Deve descartar elementos nulos ao converter listas de ingredientes e itens de simulação sem lançar NullPointerException")
    void shouldFilterOutNullElementsWhenConvertingInputLists() {
        UUID stockItemId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();

        List<RecipeIngredientRequestDTO> rawIngredients = Arrays.asList(
                null,
                RecipeIngredientRequestDTO.builder()
                        .stockItemId(stockItemId)
                        .quantity(new BigDecimal("0.130"))
                        .build(),
                null
        );

        List<RecipeIngredientInput> parsedIngredients = converter.toIngredientInputs(rawIngredients);
        assertThat(parsedIngredients).hasSize(1);
        assertThat(parsedIngredients.getFirst().getStockItemId()).isEqualTo(stockItemId);
        assertThat(parsedIngredients.getFirst().getQuantity()).isEqualTo(new BigDecimal("0.130"));
        assertThat(converter.toIngredientInputs(null)).isEmpty();

        List<BatchSimulationItemRequestDTO> rawSimulation = Arrays.asList(
                null,
                BatchSimulationItemRequestDTO.builder()
                        .primaryProductId(productId)
                        .quantity(3)
                        .build()
        );

        List<BatchSimulationItemInput> parsedSimulation = converter.toBatchSimulationInputs(rawSimulation);
        assertThat(parsedSimulation).hasSize(1);
        assertThat(parsedSimulation.getFirst().getPrimaryProductId()).isEqualTo(productId);
        assertThat(parsedSimulation.getFirst().getQuantity()).isEqualTo(3);
        assertThat(converter.toBatchSimulationInputs(null)).isEmpty();
    }

    @Test
    @DisplayName("Deve mapear ProductDetails com baseItems, recipeItems e status de saúde e gerar PublicMenuProductResponseDTO enxuto")
    void shouldMapProductDetailsWithStockHealthAndSlimPublicMenuResponse() {
        UUID poolId = UUID.randomUUID();
        UUID baseId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();

        StockItem box = StockItem.builder()
                .id(UUID.randomUUID())
                .name("Caixa G")
                .sku("CX-G")
                .unitOfMeasure(StockUnitOfMeasure.UNIT)
                .currentQuantity(new BigDecimal("10.000"))
                .minimumQuantity(new BigDecimal("2.000"))
                .packageQuantity(new BigDecimal("1.000"))
                .active(true)
                .build();

        StockItem cheese = StockItem.builder()
                .id(UUID.randomUUID())
                .name("Mussarela")
                .sku("MUSS-01")
                .unitOfMeasure(StockUnitOfMeasure.KG)
                .currentQuantity(new BigDecimal("1.500"))
                .minimumQuantity(new BigDecimal("2.000"))
                .packageQuantity(new BigDecimal("4.000"))
                .active(true)
                .build();

        Product product = Product.builder()
                .id(productId)
                .stockPoolId(poolId)
                .productBaseId(baseId)
                .name("Mussarela G")
                .sku("PIZ-MUSS-G")
                .category(ProductCategory.SAVORY_PIZZA)
                .description("Mussarela e orégano")
                .imageUrl("https://cdn.rmtekton.com/mussarela.jpg")
                .price(new BigDecimal("49.90"))
                .allowHalfAndHalf(true)
                .available(true)
                .active(true)
                .build();

        ProductDetails details = ProductDetails.builder()
                .product(product)
                .baseItems(List.of(ProductBaseItem.builder()
                        .id(UUID.randomUUID())
                        .stockItem(box)
                        .stockItemId(box.getId())
                        .quantity(new BigDecimal("1.000"))
                        .build()))
                .recipeItems(List.of(ProductRecipeItem.builder()
                        .id(UUID.randomUUID())
                        .stockItem(cheese)
                        .stockItemId(cheese.getId())
                        .quantity(new BigDecimal("0.130"))
                        .build()))
                .build();

        ProductResponseDTO internalDto = converter.toProductResponse(details);
        assertThat(internalDto.getId()).isEqualTo(productId);
        assertThat(internalDto.getBaseItems()).hasSize(1);
        assertThat(internalDto.getBaseItems().getFirst().getStockHealthStatus()).isEqualTo(StockHealthStatus.OK);
        assertThat(internalDto.getRecipeItems()).hasSize(1);
        assertThat(internalDto.getRecipeItems().getFirst().getCurrentStockQuantity()).isEqualTo(new BigDecimal("1.500"));
        assertThat(internalDto.getRecipeItems().getFirst().getStockHealthStatus()).isEqualTo(StockHealthStatus.BELOW_MINIMUM);

        PublicMenuProductResponseDTO publicDto = converter.toPublicMenuResponse(product);
        assertThat(publicDto.getId()).isEqualTo(productId);
        assertThat(publicDto.getProductBaseId()).isEqualTo(baseId);
        assertThat(publicDto.getName()).isEqualTo("Mussarela G");
        assertThat(publicDto.getCategory()).isEqualTo(ProductCategory.SAVORY_PIZZA);
        assertThat(publicDto.getPrice()).isEqualTo(new BigDecimal("49.90"));
        assertThat(publicDto.isAllowHalfAndHalf()).isTrue();
    }
}