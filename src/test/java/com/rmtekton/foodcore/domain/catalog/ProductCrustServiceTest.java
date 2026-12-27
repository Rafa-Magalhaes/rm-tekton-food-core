package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ConflictException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemRepository;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolRepository;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import com.rmtekton.foodcore.domain.store.Store;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductCrustServiceTest {

    @Mock
    private ProductCrustRepository productCrustRepository;

    @Mock
    private ProductCrustRecipeItemRepository productCrustRecipeItemRepository;

    @Mock
    private ProductCrustPauseReasonRepository productCrustPauseReasonRepository;

    @Mock
    private ProductBaseRepository productBaseRepository;

    @Mock
    private StockPoolRepository stockPoolRepository;

    @Mock
    private StockItemRepository stockItemRepository;

    @Mock
    private StoreRepository storeRepository;

    @InjectMocks
    private ProductCrustService productCrustService;

    @Nested
    @DisplayName("Cenários Padrão do ProductCrustService")
    class StandardScenarios {

        @Test
        @DisplayName("Deve criar borda recheada com ficha técnica obrigatória aceitando preço 0.00 (borda cortesia) e normalizando SKU")
        void shouldCreateCrustWithRecipeAndAllowCourtesyZeroPrice() {
            UUID poolId = UUID.randomUUID();
            UUID baseId = UUID.randomUUID();
            UUID catupiryId = UUID.randomUUID();

            StockPool pool = StockPool.builder().id(poolId).name("Cozinha Central").active(true).build();
            ProductBase pizzaGBase = ProductBase.builder()
                    .id(baseId).stockPool(pool).name("Pizza G").code("PIZZA-G").allowCrust(true).active(true).build();
            StockItem catupiry = StockItem.builder()
                    .id(catupiryId).stockPool(pool).name("Catupiry").sku("CAT-01")
                    .unitOfMeasure(StockUnitOfMeasure.KG).active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(productBaseRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(baseId, poolId))
                    .thenReturn(Optional.of(pizzaGBase));
            when(productCrustRepository.existsByStockPoolIdAndSkuAndActiveTrue(poolId, "BORDA-CORTESIA"))
                    .thenReturn(false);
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(catupiryId, poolId))
                    .thenReturn(Optional.of(catupiry));
            when(productCrustRepository.saveAndFlush(any(ProductCrust.class))).thenAnswer(inv -> inv.getArgument(0));
            when(productCrustRecipeItemRepository.saveAllAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

            ProductCrustDetails created = productCrustService.create(
                    poolId,
                    baseId,
                    "  Borda Cortesia Catupiry  ",
                    "  borda-cortesia ",
                    "  Borda promocional sem custo adicional  ",
                    BigDecimal.ZERO,
                    List.of(RecipeIngredientInput.builder()
                            .stockItemId(catupiryId)
                            .quantity(new BigDecimal("0.150"))
                            .build())
            );

            assertThat(created.getCrust().getName()).isEqualTo("Borda Cortesia Catupiry");
            assertThat(created.getCrust().getSku()).isEqualTo("BORDA-CORTESIA");
            assertThat(created.getCrust().getDescription()).isEqualTo("Borda promocional sem custo adicional");
            assertThat(created.getCrust().getPrice()).isEqualTo(new BigDecimal("0.00"));
            assertThat(created.getCrust().isAvailable()).isTrue();
            assertThat(created.getCrust().isActive()).isTrue();
            assertThat(created.getRecipeItems()).hasSize(1);
            assertThat(created.getPauseReasons()).isEmpty();
        }

        @Test
        @DisplayName("Deve gravar trava MANUAL na pausa individual e limpar todas as travas na despausa individual soberana da borda")
        void shouldToggleIndividualAvailabilityRecordingManualLockAndSovereignUnpause() {
            UUID poolId = UUID.randomUUID();
            UUID crustId = UUID.randomUUID();
            ProductCrust crust = ProductCrust.builder()
                    .id(crustId)
                    .stockPoolId(poolId)
                    .name("Borda de Chocolate")
                    .sku("BORDA-CHOC")
                    .price(new BigDecimal("14.00"))
                    .available(true)
                    .active(true)
                    .build();

            when(productCrustRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(crustId, poolId))
                    .thenReturn(Optional.of(crust));
            when(productCrustPauseReasonRepository.existsByProductCrustIdAndReasonType(crustId, PauseReasonType.MANUAL))
                    .thenReturn(false);
            when(productCrustRepository.saveAndFlush(crust)).thenReturn(crust);
            when(productCrustRecipeItemRepository.findAllWithStockItemByCrustId(crustId)).thenReturn(List.of());
            when(productCrustPauseReasonRepository.findAllWithStockItemByCrustId(crustId))
                    .thenReturn(List.of(ProductCrustPauseReason.builder()
                            .productCrust(crust)
                            .reasonType(PauseReasonType.MANUAL)
                            .build()))
                    .thenReturn(List.of());

            ProductCrustDetails paused = productCrustService.updateAvailability(poolId, crustId, false);
            assertThat(paused.getCrust().isAvailable()).isFalse();
            assertThat(paused.getPauseReasons()).hasSize(1);

            ArgumentCaptor<ProductCrustPauseReason> captor = ArgumentCaptor.forClass(ProductCrustPauseReason.class);
            verify(productCrustPauseReasonRepository).saveAndFlush(captor.capture());
            assertThat(captor.getValue().getReasonType()).isEqualTo(PauseReasonType.MANUAL);
            assertThat(captor.getValue().getStockItem()).isNull();

            ProductCrustDetails resumed = productCrustService.updateAvailability(poolId, crustId, true);
            assertThat(resumed.getCrust().isAvailable()).isTrue();
            assertThat(resumed.getPauseReasons()).isEmpty();
            verify(productCrustPauseReasonRepository).deleteAllByProductCrustId(crustId);
            verify(productCrustRepository, times(2)).saveAndFlush(crust);
        }

        @Test
        @DisplayName("Deve consultar bordas públicas da loja normalizando storeCode e executar Soft Delete limpando travas sem DELETE físico")
        void shouldListPublicCrustsByStoreCodeAndDeactivateWithoutPhysicalDelete() {
            UUID poolId = UUID.randomUUID();
            UUID crustId = UUID.randomUUID();
            Store store = Store.builder().id(UUID.randomUUID()).stockPoolId(poolId).code("BELLA-PIZZA").active(true).build();
            ProductCrust crust = ProductCrust.builder()
                    .id(crustId).stockPoolId(poolId).name("Borda Cheddar").sku("BORDA-CHED")
                    .price(new BigDecimal("12.00")).available(true).active(true).build();

            when(storeRepository.findByCodeAndActiveTrue("BELLA-PIZZA")).thenReturn(Optional.of(store));
            when(productCrustRepository.findAllByStockPoolIdAndActiveTrueAndAvailableTrueOrderByNameAsc(poolId))
                    .thenReturn(List.of(crust));

            List<ProductCrust> publicCrusts = productCrustService.findPublicCrustsByStoreCode("  bella-pizza ");
            assertThat(publicCrusts).containsExactly(crust);

            when(productCrustRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(crustId, poolId))
                    .thenReturn(Optional.of(crust));

            productCrustService.deactivate(poolId, crustId);

            assertThat(crust.isActive()).isFalse();
            assertThat(crust.isAvailable()).isFalse();
            verify(productCrustPauseReasonRepository).deleteAllByProductCrustId(crustId);
            verify(productCrustRepository).save(crust);
            verify(productCrustRepository, never()).delete(any());
            verify(productCrustRepository, never()).deleteById(any());
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros do ProductCrustService")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve bloquear cadastro de borda em base que não permite bordas (ex.: Brotinho com allowCrust=false)")
        void shouldBlockCrustCreationOnBaseWithAllowCrustFalse() {
            UUID poolId = UUID.randomUUID();
            UUID brotinhoBaseId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();

            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            ProductBase brotinho = ProductBase.builder()
                    .id(brotinhoBaseId).stockPool(pool).name("Brotinho").code("BROTINHO").allowCrust(false).active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(productBaseRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(brotinhoBaseId, poolId))
                    .thenReturn(Optional.of(brotinho));

            assertThatThrownBy(() -> productCrustService.create(
                    poolId,
                    brotinhoBaseId,
                    "Borda Chocolate",
                    "BORDA-BROT-CHOC",
                    null,
                    new BigDecimal("8.00"),
                    List.of(RecipeIngredientInput.builder().stockItemId(itemId).quantity(new BigDecimal("0.080")).build())
            ))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("não permite bordas recheadas");

            verify(productCrustRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("Deve rejeitar borda sem base, sem ficha técnica, com insumo duplicado ou com preço negativo/3 casas")
        void shouldRejectMissingBaseEmptyOrDuplicateRecipeAndInvalidPrice() {
            UUID poolId = UUID.randomUUID();
            UUID baseId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            List<RecipeIngredientInput> validRecipe = List.of(
                    RecipeIngredientInput.builder().stockItemId(itemId).quantity(new BigDecimal("0.150")).build()
            );

            assertThatThrownBy(() -> productCrustService.create(
                    poolId, null, "Borda Catupiry", "B-CAT", null, new BigDecimal("12.00"), validRecipe))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("base estrutural");

            assertThatThrownBy(() -> productCrustService.create(
                    poolId, baseId, "Borda Catupiry", "B-CAT", null, new BigDecimal("12.00"), List.of()))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("ficha técnica");

            assertThatThrownBy(() -> productCrustService.create(
                    poolId, baseId, "Borda Catupiry", "B-CAT", null, new BigDecimal("12.00"), List.of(
                            RecipeIngredientInput.builder().stockItemId(itemId).quantity(new BigDecimal("0.100")).build(),
                            RecipeIngredientInput.builder().stockItemId(itemId).quantity(new BigDecimal("0.050")).build()
                    )))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("mais de uma vez");

            assertThatThrownBy(() -> productCrustService.create(
                    poolId, baseId, "Borda Catupiry", "B-CAT", null, new BigDecimal("-1.00"), validRecipe))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("negativo");

            assertThatThrownBy(() -> productCrustService.create(
                    poolId, baseId, "Borda Catupiry", "B-CAT", null, new BigDecimal("12.995"), validRecipe))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("2 casas decimais");
        }

        @Test
        @DisplayName("Deve lançar ConflictException em SKU duplicado e ResourceNotFoundException para insumo de outro pool")
        void shouldThrowConflictOnDuplicateSkuAndNotFoundForCrossPoolStockItem() {
            UUID poolId = UUID.randomUUID();
            UUID baseId = UUID.randomUUID();
            UUID foreignItemId = UUID.randomUUID();

            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            ProductBase pizzaG = ProductBase.builder()
                    .id(baseId).stockPool(pool).name("Pizza G").code("PIZZA-G").allowCrust(true).active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(productBaseRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(baseId, poolId))
                    .thenReturn(Optional.of(pizzaG));
            when(productCrustRepository.existsByStockPoolIdAndSkuAndActiveTrue(poolId, "BORDA-CAT")).thenReturn(true);

            assertThatThrownBy(() -> productCrustService.create(
                    poolId, baseId, "Borda Catupiry", "borda-cat", null, new BigDecimal("12.00"),
                    List.of(RecipeIngredientInput.builder().stockItemId(foreignItemId).quantity(new BigDecimal("0.150")).build())
            )).isInstanceOf(ConflictException.class);

            when(productCrustRepository.existsByStockPoolIdAndSkuAndActiveTrue(poolId, "BORDA-CHED")).thenReturn(false);
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(foreignItemId, poolId))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> productCrustService.create(
                    poolId, baseId, "Borda Cheddar", "borda-ched", null, new BigDecimal("12.00"),
                    List.of(RecipeIngredientInput.builder().stockItemId(foreignItemId).quantity(new BigDecimal("0.150")).build())
            )).isInstanceOf(ResourceNotFoundException.class);
        }
    }
}