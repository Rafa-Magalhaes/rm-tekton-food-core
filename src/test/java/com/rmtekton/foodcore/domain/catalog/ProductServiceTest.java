package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemRepository;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolRepository;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import com.rmtekton.foodcore.domain.store.StoreRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductRecipeItemRepository productRecipeItemRepository;
    @Mock
    private ProductPauseReasonRepository productPauseReasonRepository;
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
    @DisplayName("Cenários Padrão, Combo Promocional e Pausa/Despausa Individual do ProductService")
    class StandardScenarios {

        @Test
        @DisplayName("Deve gravar trava MANUAL na pausa individual e limpar todas as travas na despausa individual soberana")
        void shouldRecordManualPauseReasonAndClearAllReasonsOnIndividualUnpause() {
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
            when(productPauseReasonRepository.existsByProductIdAndReasonType(productId, PauseReasonType.MANUAL))
                    .thenReturn(false);
            when(productRepository.saveAndFlush(product)).thenReturn(product);

            Product paused = productService.updateAvailability(poolId, productId, false);
            assertThat(paused.isAvailable()).isFalse();
            assertThat(paused.isActive()).isTrue();

            ArgumentCaptor<ProductPauseReason> reasonCaptor = ArgumentCaptor.forClass(ProductPauseReason.class);
            verify(productPauseReasonRepository).saveAndFlush(reasonCaptor.capture());
            assertThat(reasonCaptor.getValue().getReasonType()).isEqualTo(PauseReasonType.MANUAL);
            assertThat(reasonCaptor.getValue().getStockItem()).isNull();

            Product resumed = productService.updateAvailability(poolId, productId, true);
            assertThat(resumed.isAvailable()).isTrue();
            verify(productPauseReasonRepository).deleteAllByProductId(productId);
            verify(productRepository, times(2)).saveAndFlush(product);
        }

        @Test
        @DisplayName("Deve criar COMBO promocional com ficha fixa (sem base e allowHalfAndHalf=false)")
        void shouldCreatePromotionalComboWithoutBase() {
            UUID poolId = UUID.randomUUID();
            UUID sodaId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            StockItem soda = StockItem.builder().id(sodaId).name("Guaraná 2L").unitOfMeasure(StockUnitOfMeasure.UNIT).active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(productRepository.existsByStockPoolIdAndSkuAndActiveTrue(poolId, "COMBO-TERCA")).thenReturn(false);
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(sodaId, poolId)).thenReturn(Optional.of(soda));
            when(productRepository.saveAndFlush(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
            when(productRecipeItemRepository.saveAllAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

            ProductDetails created = productService.create(
                    poolId, null, "Combo Terça Maluca", "combo-terca", ProductCategory.COMBO,
                    "2 Pizzas + Refri", null, new BigDecimal("79.90"), false, true,
                    List.of(RecipeIngredientInput.builder().stockItemId(sodaId).quantity(BigDecimal.ONE).build())
            );

            assertThat(created.getProduct().getCategory()).isEqualTo(ProductCategory.COMBO);
            assertThat(created.getProduct().isPromotional()).isTrue();
            assertThat(created.getProduct().isAllowHalfAndHalf()).isFalse();
            assertThat(created.getPauseReasons()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros do ProductService")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve bloquear promocional meio-a-meio, COMBO meio-a-meio, produto sem ficha técnica, meio-a-meio sem base, preço inválido e imageUrl maliciosa")
        void shouldBlockPromotionalHalfAndHalfMissingRecipeHalfWithoutBaseInvalidPriceAndMaliciousImageUrl() {
            UUID poolId = UUID.randomUUID();
            UUID baseId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            List<RecipeIngredientInput> validRecipe = List.of(
                    RecipeIngredientInput.builder().stockItemId(itemId).quantity(new BigDecimal("0.130")).build()
            );

            // Pizza promocional tentando ativar meio-a-meio -> 422
            assertThatThrownBy(() -> productService.create(
                    poolId, baseId, "Pizza Promo Calabresa", "PIZ-PROMO", ProductCategory.SAVORY_PIZZA,
                    "Promoção", null, new BigDecimal("35.00"), true, true, validRecipe))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("promocionais não permitem montagem meio-a-meio");

            // COMBO tentando ativar meio-a-meio -> 422
            assertThatThrownBy(() -> productService.create(
                    poolId, baseId, "Combo Meio a Meio", "COMBO-MM", ProductCategory.COMBO,
                    null, null, new BigDecimal("89.90"), true, false, validRecipe))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("Apenas pizzas");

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