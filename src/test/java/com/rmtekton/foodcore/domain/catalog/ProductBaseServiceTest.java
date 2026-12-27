package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ConflictException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemRepository;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolRepository;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductBaseServiceTest {

    @Mock
    private ProductBaseRepository productBaseRepository;

    @Mock
    private ProductBaseItemRepository productBaseItemRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ProductCrustRepository productCrustRepository;

    @Mock
    private StockPoolRepository stockPoolRepository;

    @Mock
    private StockItemRepository stockItemRepository;

    @InjectMocks
    private ProductBaseService productBaseService;

    @Nested
    @DisplayName("Cenários Padrão do ProductBaseService")
    class StandardScenarios {

        @Test
        @DisplayName("Deve criar base estrutural Pizza G com allowCrust=true, Massa e Caixa e normalizar código em maiúsculas")
        void shouldCreateStructuralProductBaseWithIngredientsAndAllowCrust() {
            UUID poolId = UUID.randomUUID();
            UUID doughId = UUID.randomUUID();
            UUID boxId = UUID.randomUUID();

            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            StockItem dough = StockItem.builder().id(doughId).name("Massa G").unitOfMeasure(StockUnitOfMeasure.UNIT).active(true).build();
            StockItem box = StockItem.builder().id(boxId).name("Caixa G").unitOfMeasure(StockUnitOfMeasure.UNIT).active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(productBaseRepository.existsByStockPoolIdAndCodeAndActiveTrue(poolId, "PIZZA-G")).thenReturn(false);
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(doughId, poolId)).thenReturn(Optional.of(dough));
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(boxId, poolId)).thenReturn(Optional.of(box));
            when(productBaseRepository.saveAndFlush(any(ProductBase.class))).thenAnswer(inv -> inv.getArgument(0));
            when(productBaseItemRepository.saveAllAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

            ProductBaseDetails details = productBaseService.create(
                    poolId,
                    "  Pizza Grande  ",
                    "  pizza-g ",
                    true,
                    List.of(
                            RecipeIngredientInput.builder().stockItemId(doughId).quantity(BigDecimal.ONE).build(),
                            RecipeIngredientInput.builder().stockItemId(boxId).quantity(BigDecimal.ONE).build()
                    )
            );

            assertThat(details.getBase().getName()).isEqualTo("Pizza Grande");
            assertThat(details.getBase().getCode()).isEqualTo("PIZZA-G");
            assertThat(details.getBase().isAllowCrust()).isTrue();
            assertThat(details.getItems()).hasSize(2);
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros do ProductBaseService")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve rejeitar base sem insumos, com insumos duplicados ou com quantidade zero/negativa")
        void shouldRejectEmptyDuplicateOrNonPositiveIngredients() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();

            assertThatThrownBy(() -> productBaseService.create(poolId, "Pizza G", "PIZZA-G", List.of()))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("pelo menos um insumo");

            assertThatThrownBy(() -> productBaseService.create(poolId, "Pizza G", "PIZZA-G", List.of(
                    RecipeIngredientInput.builder().stockItemId(itemId).quantity(BigDecimal.ONE).build(),
                    RecipeIngredientInput.builder().stockItemId(itemId).quantity(BigDecimal.ONE).build()
            ))).isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("mais de uma vez");

            assertThatThrownBy(() -> productBaseService.create(poolId, "Pizza G", "PIZZA-G", List.of(
                    RecipeIngredientInput.builder().stockItemId(itemId).quantity(BigDecimal.ZERO).build()
            ))).isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("maior que zero");
        }

        @Test
        @DisplayName("Deve bloquear Soft Delete de base com produtos ativos ou bordas ativas e bloquear desabilitar allowCrust com bordas ativas")
        void shouldBlockDeactivationOrDisablingCrustWhenActiveProductsOrCrustsAreLinked() {
            UUID poolId = UUID.randomUUID();
            UUID baseId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            ProductBase base = ProductBase.builder().id(baseId).name("Pizza G").code("PIZZA-G").allowCrust(true).active(true).build();

            when(productBaseRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(baseId, poolId))
                    .thenReturn(Optional.of(base));
            when(productRepository.existsByProductBaseIdAndActiveTrue(baseId)).thenReturn(true);

            assertThatThrownBy(() -> productBaseService.deactivate(poolId, baseId))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("produtos ativos vinculados");

            when(productRepository.existsByProductBaseIdAndActiveTrue(baseId)).thenReturn(false);
            when(productCrustRepository.existsByProductBaseIdAndActiveTrue(baseId)).thenReturn(true);

            assertThatThrownBy(() -> productBaseService.deactivate(poolId, baseId))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("bordas ativas vinculadas");

            when(productBaseRepository.existsAnotherActiveByPoolAndCode(poolId, "PIZZA-G", baseId)).thenReturn(false);

            assertThatThrownBy(() -> productBaseService.update(
                    poolId,
                    baseId,
                    "Pizza G",
                    "PIZZA-G",
                    false,
                    List.of(RecipeIngredientInput.builder().stockItemId(itemId).quantity(BigDecimal.ONE).build())
            ))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("desabilitar bordas");

            assertThat(base.isActive()).isTrue();
            assertThat(base.isAllowCrust()).isTrue();
            verify(productBaseRepository, never()).save(any());
        }

        @Test
        @DisplayName("Deve lançar ConflictException em código duplicado e ResourceNotFoundException para insumo de outro pool")
        void shouldRejectDuplicateCodeAndCrossPoolStockItem() {
            UUID poolId = UUID.randomUUID();
            UUID foreignItemId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(productBaseRepository.existsByStockPoolIdAndCodeAndActiveTrue(poolId, "PIZZA-G")).thenReturn(true);

            assertThatThrownBy(() -> productBaseService.create(poolId, "Pizza G", "pizza-g", List.of(
                    RecipeIngredientInput.builder().stockItemId(foreignItemId).quantity(BigDecimal.ONE).build()
            ))).isInstanceOf(ConflictException.class);

            when(productBaseRepository.existsByStockPoolIdAndCodeAndActiveTrue(poolId, "PIZZA-M")).thenReturn(false);
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(foreignItemId, poolId))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> productBaseService.create(poolId, "Pizza M", "pizza-m", List.of(
                    RecipeIngredientInput.builder().stockItemId(foreignItemId).quantity(BigDecimal.ONE).build()
            ))).isInstanceOf(ResourceNotFoundException.class);
        }
    }
}