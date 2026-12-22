package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.stock.StockItemRepository;
import com.rmtekton.foodcore.domain.stock.StockPoolRepository;
import com.rmtekton.foodcore.domain.store.StoreRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductRecipeItemRepository productRecipeItemRepository;
    @Mock
    private ProductBaseRepository productBaseRepository;
    @Mock
    private ProductBaseItemRepository productBaseItemRepository;
    @Mock
    private StockPoolRepository stockPoolRepository;
    @Mock
    private StockItemRepository stockItemRepository;
    @Mock
    private StoreRepository storeRepository;

    @InjectMocks
    private ProductService productService;

    @Nested
    @DisplayName("Cenários Padrão e Pausa Manual do ProductService")
    class StandardScenarios {

        @Test
        @DisplayName("Deve pausar e despausar a disponibilidade de um produto ativo sem desativá-lo")
        void shouldToggleAvailabilityWithoutSoftDeletingProduct() {
            UUID poolId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            Product product = Product.builder()
                    .id(productId)
                    .name("Pizza Calabresa")
                    .sku("PIZ-CAL")
                    .category(ProductCategory.SAVORY_PIZZA)
                    .price(new BigDecimal("49.90"))
                    .available(true)
                    .active(true)
                    .build();

            when(productRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(productId, poolId))
                    .thenReturn(Optional.of(product));
            when(productRepository.save(product)).thenReturn(product);

            Product paused = productService.updateAvailability(poolId, productId, false);
            assertThat(paused.isAvailable()).isFalse();
            assertThat(paused.isActive()).isTrue();

            Product resumed = productService.updateAvailability(poolId, productId, true);
            assertThat(resumed.isAvailable()).isTrue();
            verify(productRepository, org.mockito.Mockito.times(2)).save(product);
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros do ProductService")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve bloquear produto sem ficha técnica, meio-a-meio sem base, preço inválido e imageUrl XSS (javascript:)")
        void shouldBlockMissingRecipeHalfWithoutBaseInvalidPriceAndMaliciousImageUrl() {
            UUID poolId = UUID.randomUUID();
            UUID baseId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            List<RecipeIngredientInput> validRecipe = List.of(
                    RecipeIngredientInput.builder().stockItemId(itemId).quantity(new BigDecimal("0.130")).build()
            );

            // Sem ficha técnica
            assertThatThrownBy(() -> productService.create(
                    poolId, baseId, "Pizza Calabresa", "PIZ-CAL", ProductCategory.SAVORY_PIZZA,
                    "Clássica", null, new BigDecimal("49.90"), true, List.of()))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("ficha técnica");

            // Meio-a-meio sem ProductBase
            assertThatThrownBy(() -> productService.create(
                    poolId, null, "Coca 2L", "COCA-2L", ProductCategory.DRINK,
                    null, null, new BigDecimal("14.00"), true, validRecipe))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("base estrutural");

            // Preço negativo ou com 3 casas
            assertThatThrownBy(() -> productService.create(
                    poolId, baseId, "Pizza", "PIZ-1", ProductCategory.SAVORY_PIZZA,
                    null, null, new BigDecimal("-10.00"), true, validRecipe))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("negativo");

            assertThatThrownBy(() -> productService.create(
                    poolId, baseId, "Pizza", "PIZ-1", ProductCategory.SAVORY_PIZZA,
                    null, null, new BigDecimal("49.995"), true, validRecipe))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("2 casas decimais");

            // URL maliciosa (javascript:alert(1))
            assertThatThrownBy(() -> productService.create(
                    poolId, baseId, "Pizza", "PIZ-1", ProductCategory.SAVORY_PIZZA,
                    null, "javascript:alert(1)", new BigDecimal("49.90"), true, validRecipe))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("http:// ou https://");
        }
    }
}