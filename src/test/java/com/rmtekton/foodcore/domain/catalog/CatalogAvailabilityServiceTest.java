package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemRepository;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogAvailabilityServiceTest {

    @Mock
    private StockItemRepository stockItemRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ProductCrustRepository productCrustRepository;

    @Mock
    private ProductPauseReasonRepository productPauseReasonRepository;

    @Mock
    private ProductCrustPauseReasonRepository productCrustPauseReasonRepository;

    @InjectMocks
    private CatalogAvailabilityService catalogAvailabilityService;

    @Nested
    @DisplayName("Cenários Padrão de Pausa/Despausa em Lote com Múltiplas Travas")
    class StandardScenarios {

        @Test
        @DisplayName("Pausa em lote por Catupiry: acumula segunda trava em produto já pausado, pausa borda de Catupiry e evita duplicação idempotente")
        void shouldPauseAffectedProductsAndCrustsAccumulatingReasonsIdempotently() {
            UUID poolId = UUID.randomUUID();
            UUID catupiryId = UUID.randomUUID();
            UUID frangoCatId = UUID.randomUUID();
            UUID quatroQueijosId = UUID.randomUUID();
            UUID bordaCatId = UUID.randomUUID();

            StockItem catupiry = StockItem.builder()
                    .id(catupiryId).stockPoolId(poolId).name("Catupiry").sku("CAT-01")
                    .unitOfMeasure(StockUnitOfMeasure.KG).active(true).build();

            // Frango c/ Catupiry já estava pausada por Frango -> deve receber segunda trava (Catupiry) sem duplicar
            Product frangoCat = Product.builder()
                    .id(frangoCatId).stockPoolId(poolId).name("Frango c/ Catupiry")
                    .category(ProductCategory.SAVORY_PIZZA).price(new BigDecimal("54.90"))
                    .available(false).active(true).build();

            // Quatro Queijos já tinha a trava de Catupiry (teste de idempotência)
            Product quatroQueijos = Product.builder()
                    .id(quatroQueijosId).stockPoolId(poolId).name("Quatro Queijos")
                    .category(ProductCategory.SAVORY_PIZZA).price(new BigDecimal("52.90"))
                    .available(false).active(true).build();

            ProductCrust bordaCat = ProductCrust.builder()
                    .id(bordaCatId).stockPoolId(poolId).name("Borda de Catupiry")
                    .price(new BigDecimal("12.00")).available(true).active(true).build();

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrue(catupiryId, poolId))
                    .thenReturn(Optional.of(catupiry));
            when(productRepository.findAllActiveUsingStockItemForUpdate(poolId, catupiryId))
                    .thenReturn(List.of(frangoCat, quatroQueijos));
            when(productPauseReasonRepository.existsByProductIdAndStockItemId(frangoCatId, catupiryId))
                    .thenReturn(false);
            when(productPauseReasonRepository.existsByProductIdAndStockItemId(quatroQueijosId, catupiryId))
                    .thenReturn(true);

            when(productCrustRepository.findAllActiveUsingStockItemForUpdate(poolId, catupiryId))
                    .thenReturn(List.of(bordaCat));
            when(productCrustPauseReasonRepository.existsByProductCrustIdAndStockItemId(bordaCatId, catupiryId))
                    .thenReturn(false);

            StockItemAvailabilityBatchResult result = catalogAvailabilityService.updateAvailabilityByStockItem(
                    poolId,
                    catupiryId,
                    false
            );

            assertThat(result.isAvailable()).isFalse();
            assertThat(result.getStockItemName()).isEqualTo("Catupiry");
            assertThat(result.getAffectedProductIds()).containsExactly(frangoCatId, quatroQueijosId);
            assertThat(result.getAffectedCrustIds()).containsExactly(bordaCatId);
            assertThat(result.getStillPausedProductIds()).isEmpty();
            assertThat(result.getStillPausedCrustIds()).isEmpty();

            assertThat(bordaCat.isAvailable()).isFalse();
            verify(productCrustRepository).saveAndFlush(bordaCat);
            verify(productRepository, never()).saveAndFlush(frangoCat);
            verify(productRepository, never()).saveAndFlush(quatroQueijos);

            ArgumentCaptor<ProductPauseReason> prodReasonCaptor = ArgumentCaptor.forClass(ProductPauseReason.class);
            verify(productPauseReasonRepository).saveAndFlush(prodReasonCaptor.capture());
            assertThat(prodReasonCaptor.getValue().getProduct().getId()).isEqualTo(frangoCatId);
            assertThat(prodReasonCaptor.getValue().getReasonType()).isEqualTo(PauseReasonType.MISSING_STOCK_ITEM);
            assertThat(prodReasonCaptor.getValue().getStockItem().getId()).isEqualTo(catupiryId);

            ArgumentCaptor<ProductCrustPauseReason> crustReasonCaptor = ArgumentCaptor.forClass(ProductCrustPauseReason.class);
            verify(productCrustPauseReasonRepository).saveAndFlush(crustReasonCaptor.capture());
            assertThat(crustReasonCaptor.getValue().getProductCrust().getId()).isEqualTo(bordaCatId);
            assertThat(crustReasonCaptor.getValue().getReasonType()).isEqualTo(PauseReasonType.MISSING_STOCK_ITEM);
        }

        @Test
        @DisplayName("Despausa em lote por Catupiry: destrava apenas itens sem outras travas e mantém Frango c/ Catupiry em stillPausedProductIds")
        void shouldUnpauseOnlyItemsWithZeroRemainingLocksAndReportStillPausedItems() {
            UUID poolId = UUID.randomUUID();
            UUID catupiryId = UUID.randomUUID();
            UUID frangoCatId = UUID.randomUUID();
            UUID quatroQueijosId = UUID.randomUUID();
            UUID bordaCatId = UUID.randomUUID();
            UUID bordaManualId = UUID.randomUUID();

            StockItem catupiry = StockItem.builder()
                    .id(catupiryId).stockPoolId(poolId).name("Catupiry").sku("CAT-01")
                    .unitOfMeasure(StockUnitOfMeasure.KG).active(true).build();

            Product frangoCat = Product.builder()
                    .id(frangoCatId).stockPoolId(poolId).name("Frango c/ Catupiry")
                    .available(false).active(true).build();
            Product quatroQueijos = Product.builder()
                    .id(quatroQueijosId).stockPoolId(poolId).name("Quatro Queijos")
                    .available(false).active(true).build();

            ProductCrust bordaCat = ProductCrust.builder()
                    .id(bordaCatId).stockPoolId(poolId).name("Borda de Catupiry")
                    .available(false).active(true).build();
            ProductCrust bordaManual = ProductCrust.builder()
                    .id(bordaManualId).stockPoolId(poolId).name("Borda Catupiry Especial")
                    .available(false).active(true).build();

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrue(catupiryId, poolId))
                    .thenReturn(Optional.of(catupiry));
            when(productRepository.findAllActivePausedByStockItemForUpdate(poolId, catupiryId))
                    .thenReturn(List.of(frangoCat, quatroQueijos));
            // Frango c/ Catupiry ainda tem trava de Frango; Quatro Queijos fica livre
            when(productPauseReasonRepository.existsByProductId(frangoCatId)).thenReturn(true);
            when(productPauseReasonRepository.existsByProductId(quatroQueijosId)).thenReturn(false);

            when(productCrustRepository.findAllActivePausedByStockItemForUpdate(poolId, catupiryId))
                    .thenReturn(List.of(bordaCat, bordaManual));
            // Borda de Catupiry fica livre; Borda Especial ainda tem trava MANUAL
            when(productCrustPauseReasonRepository.existsByProductCrustId(bordaCatId)).thenReturn(false);
            when(productCrustPauseReasonRepository.existsByProductCrustId(bordaManualId)).thenReturn(true);

            StockItemAvailabilityBatchResult result = catalogAvailabilityService.updateAvailabilityByStockItem(
                    poolId,
                    catupiryId,
                    true
            );

            assertThat(result.isAvailable()).isTrue();
            assertThat(result.getAffectedProductIds()).containsExactly(quatroQueijosId);
            assertThat(result.getStillPausedProductIds()).containsExactly(frangoCatId);
            assertThat(result.getAffectedCrustIds()).containsExactly(bordaCatId);
            assertThat(result.getStillPausedCrustIds()).containsExactly(bordaManualId);

            assertThat(frangoCat.isAvailable()).isFalse();
            assertThat(quatroQueijos.isAvailable()).isTrue();
            assertThat(bordaCat.isAvailable()).isTrue();
            assertThat(bordaManual.isAvailable()).isFalse();

            verify(productPauseReasonRepository).deleteByProductIdAndStockItemId(frangoCatId, catupiryId);
            verify(productPauseReasonRepository).deleteByProductIdAndStockItemId(quatroQueijosId, catupiryId);
            verify(productRepository).saveAndFlush(quatroQueijos);
            verify(productRepository, never()).saveAndFlush(frangoCat);

            verify(productCrustPauseReasonRepository).deleteByProductCrustIdAndStockItemId(bordaCatId, catupiryId);
            verify(productCrustPauseReasonRepository).deleteByProductCrustIdAndStockItemId(bordaManualId, catupiryId);
            verify(productCrustRepository).saveAndFlush(bordaCat);
            verify(productCrustRepository, never()).saveAndFlush(bordaManual);
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros do CatalogAvailabilityService")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve lançar ResourceNotFoundException para IDs nulos ou insumo inexistente/de outro StockPool")
        void shouldRejectNullIdsOrForeignStockItem() {
            UUID poolId = UUID.randomUUID();
            UUID foreignItemId = UUID.randomUUID();

            assertThatThrownBy(() -> catalogAvailabilityService.pauseByStockItem(null, foreignItemId))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> catalogAvailabilityService.unpauseByStockItem(poolId, null))
                    .isInstanceOf(ResourceNotFoundException.class);

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrue(foreignItemId, poolId))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> catalogAvailabilityService.updateAvailabilityByStockItem(poolId, foreignItemId, false))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessageContaining("Insumo não encontrado");

            verifyNoInteractions(productRepository, productCrustRepository, productPauseReasonRepository, productCrustPauseReasonRepository);
        }

        @Test
        @DisplayName("Deve retornar listas vazias sem erro quando nenhum produto ou borda utiliza o insumo informado")
        void shouldReturnEmptyBatchResultWhenStockItemHasNoLinkedProductsOrCrusts() {
            UUID poolId = UUID.randomUUID();
            UUID sachetId = UUID.randomUUID();
            StockItem sachet = StockItem.builder()
                    .id(sachetId).stockPoolId(poolId).name("Sachê Ketchup").sku("SAC-KET")
                    .unitOfMeasure(StockUnitOfMeasure.UNIT).active(true).build();

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrue(sachetId, poolId))
                    .thenReturn(Optional.of(sachet));
            when(productRepository.findAllActiveUsingStockItemForUpdate(poolId, sachetId)).thenReturn(List.of());
            when(productCrustRepository.findAllActiveUsingStockItemForUpdate(poolId, sachetId)).thenReturn(List.of());

            StockItemAvailabilityBatchResult result = catalogAvailabilityService.pauseByStockItem(poolId, sachetId);

            assertThat(result.getAffectedProductIds()).isEmpty();
            assertThat(result.getAffectedCrustIds()).isEmpty();
            assertThat(result.getStillPausedProductIds()).isEmpty();
            assertThat(result.getStillPausedCrustIds()).isEmpty();
            verify(productPauseReasonRepository, never()).saveAndFlush(any());
            verify(productCrustPauseReasonRepository, never()).saveAndFlush(any());
        }
    }
}