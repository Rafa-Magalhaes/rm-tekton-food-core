package com.rmtekton.foodcore.api.catalog;

import com.rmtekton.foodcore.api.catalog.dto.BatchSimulationItemRequestDTO;
import com.rmtekton.foodcore.api.catalog.dto.ProductCrustResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.ProductResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.PublicMenuCrustResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.PublicMenuProductResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.RecipeIngredientRequestDTO;
import com.rmtekton.foodcore.domain.catalog.BatchSimulationItemInput;
import com.rmtekton.foodcore.domain.catalog.PauseReasonType;
import com.rmtekton.foodcore.domain.catalog.Product;
import com.rmtekton.foodcore.domain.catalog.ProductBaseItem;
import com.rmtekton.foodcore.domain.catalog.ProductCategory;
import com.rmtekton.foodcore.domain.catalog.ProductCrust;
import com.rmtekton.foodcore.domain.catalog.ProductCrustDetails;
import com.rmtekton.foodcore.domain.catalog.ProductCrustPauseReason;
import com.rmtekton.foodcore.domain.catalog.ProductCrustRecipeItem;
import com.rmtekton.foodcore.domain.catalog.ProductDetails;
import com.rmtekton.foodcore.domain.catalog.ProductPauseReason;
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
    @DisplayName("Deve aceitar as 4 categorias oficiais (incluindo COMBO) e rejeitar categorias removidas (SIDE/OTHER) ou inválidas")
    void shouldParseValidCategoriesAndRejectRemovedOrInvalidValues() {
        assertThat(converter.parseCategory("  savory_pizza ")).isEqualTo(ProductCategory.SAVORY_PIZZA);
        assertThat(converter.parseCategory("sweet_pizza")).isEqualTo(ProductCategory.SWEET_PIZZA);
        assertThat(converter.parseCategory("drink")).isEqualTo(ProductCategory.DRINK);
        assertThat(converter.parseCategory("COMBO")).isEqualTo(ProductCategory.COMBO);

        assertThatThrownBy(() -> converter.parseCategory(null))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("obrigatória");

        assertThatThrownBy(() -> converter.parseCategory("   "))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("obrigatória");

        assertThatThrownBy(() -> converter.parseCategory("SIDE"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("SAVORY_PIZZA, SWEET_PIZZA, DRINK, COMBO");

        assertThatThrownBy(() -> converter.parseCategory("OTHER"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Categoria inválida");
    }

    @Test
    @DisplayName("Deve descartar elementos nulos ao converter listas de ingredientes e itens de simulação preservando productCrustId")
    void shouldFilterOutNullElementsWhenConvertingInputLists() {
        UUID stockItemId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID crustId = UUID.randomUUID();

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
                        .productCrustId(crustId)
                        .quantity(3)
                        .build()
        );

        List<BatchSimulationItemInput> parsedSimulation = converter.toBatchSimulationInputs(rawSimulation);
        assertThat(parsedSimulation).hasSize(1);
        assertThat(parsedSimulation.getFirst().getPrimaryProductId()).isEqualTo(productId);
        assertThat(parsedSimulation.getFirst().getProductCrustId()).isEqualTo(crustId);
        assertThat(parsedSimulation.getFirst().getQuantity()).isEqualTo(3);
        assertThat(converter.toBatchSimulationInputs(null)).isEmpty();
    }

    @Test
    @DisplayName("Deve mapear ProductDetails e ProductCrustDetails com pauseReasons (MANUAL e MISSING_STOCK_ITEM) e gerar DTOs públicos enxutos")
    void shouldMapProductAndCrustDetailsWithPauseReasonsAndSlimPublicResponses() {
        UUID poolId = UUID.randomUUID();
        UUID baseId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID crustId = UUID.randomUUID();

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

        StockItem catupiry = StockItem.builder()
                .id(UUID.randomUUID())
                .name("Catupiry")
                .sku("CAT-01")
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
                .name("Frango c/ Catupiry G")
                .sku("PIZ-FCAT-G")
                .category(ProductCategory.SAVORY_PIZZA)
                .description("Frango desfiado e catupiry")
                .imageUrl("https://cdn.rmtekton.com/fcat.jpg")
                .price(new BigDecimal("55.90"))
                .allowHalfAndHalf(false)
                .promotional(true)
                .available(false)
                .active(true)
                .build();

        ProductDetails details = ProductDetails.builder()
                .product(product)
                .baseItems(List.of(ProductBaseItem.builder()
                        .id(UUID.randomUUID()).stockItem(box).stockItemId(box.getId()).quantity(new BigDecimal("1.000")).build()))
                .recipeItems(List.of(ProductRecipeItem.builder()
                        .id(UUID.randomUUID()).stockItem(catupiry).stockItemId(catupiry.getId()).quantity(new BigDecimal("0.150")).build()))
                .pauseReasons(List.of(
                        ProductPauseReason.builder().reasonType(PauseReasonType.MANUAL).stockItem(null).build(),
                        ProductPauseReason.builder().reasonType(PauseReasonType.MISSING_STOCK_ITEM).stockItem(catupiry).stockItemId(catupiry.getId()).build()
                ))
                .build();

        ProductResponseDTO internalDto = converter.toProductResponse(details);
        assertThat(internalDto.isPromotional()).isTrue();
        assertThat(internalDto.getBaseItems().getFirst().getStockHealthStatus()).isEqualTo(StockHealthStatus.OK);
        assertThat(internalDto.getRecipeItems().getFirst().getStockHealthStatus()).isEqualTo(StockHealthStatus.BELOW_MINIMUM);
        assertThat(internalDto.getPauseReasons()).hasSize(2);
        assertThat(internalDto.getPauseReasons().get(0).getReasonType()).isEqualTo(PauseReasonType.MANUAL);
        assertThat(internalDto.getPauseReasons().get(0).getStockItemName()).isNull();
        assertThat(internalDto.getPauseReasons().get(1).getReasonType()).isEqualTo(PauseReasonType.MISSING_STOCK_ITEM);
        assertThat(internalDto.getPauseReasons().get(1).getStockItemName()).isEqualTo("Catupiry");

        PublicMenuProductResponseDTO publicDto = converter.toPublicMenuResponse(product);
        assertThat(publicDto.getId()).isEqualTo(productId);
        assertThat(publicDto.isPromotional()).isTrue();
        assertThat(publicDto.isAllowHalfAndHalf()).isFalse();

        ProductCrust crust = ProductCrust.builder()
                .id(crustId)
                .stockPoolId(poolId)
                .productBaseId(baseId)
                .name("Borda de Catupiry")
                .sku("BORDA-CAT")
                .description("Requeijão cremoso")
                .price(new BigDecimal("12.00"))
                .available(false)
                .active(true)
                .build();

        ProductCrustDetails crustDetails = ProductCrustDetails.builder()
                .crust(crust)
                .recipeItems(List.of(ProductCrustRecipeItem.builder()
                        .id(UUID.randomUUID()).stockItem(catupiry).stockItemId(catupiry.getId()).quantity(new BigDecimal("0.150")).build()))
                .pauseReasons(List.of(ProductCrustPauseReason.builder()
                        .reasonType(PauseReasonType.MISSING_STOCK_ITEM).stockItem(catupiry).stockItemId(catupiry.getId()).build()))
                .build();

        ProductCrustResponseDTO crustDto = converter.toCrustResponse(crustDetails);
        assertThat(crustDto.getId()).isEqualTo(crustId);
        assertThat(crustDto.getRecipeItems()).hasSize(1);
        assertThat(crustDto.getPauseReasons()).hasSize(1);
        assertThat(crustDto.getPauseReasons().getFirst().getStockItemName()).isEqualTo("Catupiry");

        PublicMenuCrustResponseDTO publicCrustDto = converter.toPublicCrustResponse(crust);
        assertThat(publicCrustDto.getId()).isEqualTo(crustId);
        assertThat(publicCrustDto.getProductBaseId()).isEqualTo(baseId);
        assertThat(publicCrustDto.getPrice()).isEqualTo(new BigDecimal("12.00"));
    }
}