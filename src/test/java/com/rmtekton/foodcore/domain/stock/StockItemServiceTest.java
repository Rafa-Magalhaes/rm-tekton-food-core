package com.rmtekton.foodcore.domain.stock;

import com.rmtekton.foodcore.domain.catalog.ProductBaseItemRepository;
import com.rmtekton.foodcore.domain.catalog.ProductCrustRecipeItemRepository;
import com.rmtekton.foodcore.domain.catalog.ProductRecipeItemRepository;
import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ConflictException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StockItemServiceTest {

    @Mock
    private StockItemRepository stockItemRepository;

    @Mock
    private StockPoolRepository stockPoolRepository;

    @Mock
    private ProductBaseItemRepository productBaseItemRepository;

    @Mock
    private ProductRecipeItemRepository productRecipeItemRepository;

    @Mock
    private ProductCrustRecipeItemRepository productCrustRecipeItemRepository;

    @InjectMocks
    private StockItemService stockItemService;

    @Nested
    @DisplayName("Cenários Padrão e Regra de Saúde/Embalagem do StockItemService")
    class StandardScenarios {

        @Test
        @DisplayName("Deve cadastrar insumo com saldo inicial 0.000, SKU normalizado, escala 3 e medida de embalagem padrão")
        void shouldCreateStockItemWithZeroInitialBalanceAndPackageQuantity() {
            UUID poolId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha Central").active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(stockItemRepository.existsByStockPoolIdAndSkuAndActiveTrue(poolId, "MOLHO-TOM")).thenReturn(false);
            when(stockItemRepository.saveAndFlush(any(StockItem.class))).thenAnswer(inv -> inv.getArgument(0));

            StockItem created = stockItemService.create(
                    poolId,
                    "  Molho de Tomate  ",
                    "  molho-tom ",
                    StockUnitOfMeasure.L,
                    new BigDecimal("2.7"),
                    new BigDecimal("0.9")
            );

            ArgumentCaptor<StockItem> captor = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemRepository).saveAndFlush(captor.capture());

            assertThat(captor.getValue().getName()).isEqualTo("Molho de Tomate");
            assertThat(captor.getValue().getSku()).isEqualTo("MOLHO-TOM");
            assertThat(captor.getValue().getCurrentQuantity()).isEqualByComparingTo("0.000");
            assertThat(captor.getValue().getMinimumQuantity()).isEqualTo(new BigDecimal("2.700"));
            assertThat(captor.getValue().getPackageQuantity()).isEqualTo(new BigDecimal("0.900"));
            assertThat(captor.getValue().isBelowMinimum()).isTrue();
            assertThat(captor.getValue().getHealthStatus()).isEqualTo(StockHealthStatus.BELOW_MINIMUM);
            assertThat(created).isSameAs(captor.getValue());
        }

        @Test
        @DisplayName("Deve avaliar os 4 estados de saúde (NEGATIVE, BELOW_MINIMUM, AT_RISK até min+2*step, OK acima)")
        void shouldEvaluateAllFourStockHealthStatusesAccurately() {
            BigDecimal min = new BigDecimal("2.700");
            BigDecimal step = new BigDecimal("0.900");

            assertThat(StockHealthStatus.evaluate(new BigDecimal("-0.001"), min, step)).isEqualTo(StockHealthStatus.NEGATIVE);
            assertThat(StockHealthStatus.evaluate(new BigDecimal("0.000"), min, step)).isEqualTo(StockHealthStatus.BELOW_MINIMUM);
            assertThat(StockHealthStatus.evaluate(new BigDecimal("2.699"), min, step)).isEqualTo(StockHealthStatus.BELOW_MINIMUM);
            assertThat(StockHealthStatus.evaluate(new BigDecimal("2.700"), min, step)).isEqualTo(StockHealthStatus.AT_RISK);
            assertThat(StockHealthStatus.evaluate(new BigDecimal("3.600"), min, step)).isEqualTo(StockHealthStatus.AT_RISK);
            assertThat(StockHealthStatus.evaluate(new BigDecimal("4.500"), min, step)).isEqualTo(StockHealthStatus.AT_RISK);
            assertThat(StockHealthStatus.evaluate(new BigDecimal("4.501"), min, step)).isEqualTo(StockHealthStatus.OK);
            assertThat(StockHealthStatus.evaluate(new BigDecimal("5.400"), min, step)).isEqualTo(StockHealthStatus.OK);

            assertThat(StockHealthStatus.evaluate(new BigDecimal("-1.000"), new BigDecimal("0.000"), new BigDecimal("1.000")))
                    .isEqualTo(StockHealthStatus.NEGATIVE);
            assertThat(StockHealthStatus.evaluate(new BigDecimal("0.000"), new BigDecimal("0.000"), new BigDecimal("1.000")))
                    .isEqualTo(StockHealthStatus.AT_RISK);
            assertThat(StockHealthStatus.evaluate(new BigDecimal("2.000"), new BigDecimal("0.000"), new BigDecimal("1.000")))
                    .isEqualTo(StockHealthStatus.AT_RISK);
            assertThat(StockHealthStatus.evaluate(new BigDecimal("3.000"), new BigDecimal("0.000"), new BigDecimal("1.000")))
                    .isEqualTo(StockHealthStatus.OK);
        }

        @Test
        @DisplayName("Deve atualizar packageQuantity e mínimo sem alterar saldo atual já existente em estoque")
        void shouldUpdatePackageQuantityWithoutAlteringExistingBalance() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            StockItem item = StockItem.builder()
                    .id(itemId)
                    .stockPool(pool)
                    .name("Molho Tradicional")
                    .sku("MOLHO-01")
                    .unitOfMeasure(StockUnitOfMeasure.L)
                    .currentQuantity(new BigDecimal("9.000"))
                    .minimumQuantity(new BigDecimal("2.700"))
                    .packageQuantity(new BigDecimal("0.900"))
                    .active(true)
                    .build();

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(item));
            when(stockItemRepository.existsAnotherActiveByPoolAndSku(poolId, "MOLHO-01", itemId))
                    .thenReturn(false);
            when(stockItemRepository.saveAndFlush(item)).thenReturn(item);

            StockItem updated = stockItemService.update(
                    poolId,
                    itemId,
                    "Molho Nova Embalagem",
                    "molho-01",
                    StockUnitOfMeasure.L,
                    new BigDecimal("2.550"),
                    new BigDecimal("0.850")
            );

            assertThat(updated.getPackageQuantity()).isEqualTo(new BigDecimal("0.850"));
            assertThat(updated.getCurrentQuantity()).isEqualTo(new BigDecimal("9.000"));
        }

        @Test
        @DisplayName("Deve executar Soft Delete no insumo sem vínculos sob lock pessimista e jamais chamar DELETE físico")
        void shouldDeactivateUnusedStockItemUsingLockAndSoftDelete() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            StockItem item = StockItem.builder()
                    .id(itemId)
                    .name("Orégano")
                    .sku("OREG-01")
                    .unitOfMeasure(StockUnitOfMeasure.KG)
                    .active(true)
                    .build();

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(item));
            when(productBaseItemRepository.existsActiveBaseUsingStockItem(itemId)).thenReturn(false);
            when(productRecipeItemRepository.existsActiveProductUsingStockItem(itemId)).thenReturn(false);
            when(productCrustRecipeItemRepository.existsActiveCrustUsingStockItem(itemId)).thenReturn(false);

            stockItemService.deactivate(poolId, itemId);

            assertThat(item.isActive()).isFalse();
            verify(stockItemRepository).save(item);
            verify(stockItemRepository, never()).delete(any());
            verify(stockItemRepository, never()).deleteById(any());
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros do StockItemService")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve bloquear Soft Delete de insumo vinculado a base ativa, ficha técnica de produto ativo ou borda ativa")
        void shouldBlockDeactivationWhenStockItemIsUsedInActiveBaseRecipeOrCrust() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            StockItem item = StockItem.builder().id(itemId).name("Catupiry").active(true).build();

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(item));
            when(productBaseItemRepository.existsActiveBaseUsingStockItem(itemId)).thenReturn(true);

            assertThatThrownBy(() -> stockItemService.deactivate(poolId, itemId))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("base estrutural ativa");

            when(productBaseItemRepository.existsActiveBaseUsingStockItem(itemId)).thenReturn(false);
            when(productRecipeItemRepository.existsActiveProductUsingStockItem(itemId)).thenReturn(true);

            assertThatThrownBy(() -> stockItemService.deactivate(poolId, itemId))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("produtos ativos");

            when(productRecipeItemRepository.existsActiveProductUsingStockItem(itemId)).thenReturn(false);
            when(productCrustRecipeItemRepository.existsActiveCrustUsingStockItem(itemId)).thenReturn(true);

            assertThatThrownBy(() -> stockItemService.deactivate(poolId, itemId))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("bordas ativas");

            assertThat(item.isActive()).isTrue();
            verify(stockItemRepository, never()).save(any());
        }

        @Test
        @DisplayName("Deve rejeitar medida de embalagem zero, negativa ou com mais de 3 casas decimais")
        void shouldRejectInvalidPackageQuantities() {
            UUID poolId = UUID.randomUUID();

            assertThatThrownBy(() -> stockItemService.create(
                    poolId, "Molho", "MOL-1", StockUnitOfMeasure.L, BigDecimal.ONE, BigDecimal.ZERO))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("maior que zero");

            assertThatThrownBy(() -> stockItemService.create(
                    poolId, "Molho", "MOL-1", StockUnitOfMeasure.L, BigDecimal.ONE, new BigDecimal("-0.900")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("maior que zero");

            assertThatThrownBy(() -> stockItemService.create(
                    poolId, "Molho", "MOL-1", StockUnitOfMeasure.L, BigDecimal.ONE, new BigDecimal("0.9125")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("3 casas decimais");

            verify(stockPoolRepository, never()).findByIdAndActiveTrueForUpdate(any());
        }

        @Test
        @DisplayName("Deve rejeitar quantidade mínima inválida, SKU duplicado e acesso cruzado entre pools")
        void shouldRejectInvalidMinimumDuplicateSkuAndCrossPoolAccess() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            StockItem item = StockItem.builder().id(itemId).stockPool(pool).sku("CAL-01").active(true).build();

            assertThatThrownBy(() -> stockItemService.create(
                    poolId, "Mussarela", "MUSS-1", StockUnitOfMeasure.KG, new BigDecimal("-0.500")))
                    .isInstanceOf(BusinessRuleException.class);

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(item));
            when(stockItemRepository.existsAnotherActiveByPoolAndSku(poolId, "CAL-02", itemId))
                    .thenReturn(false);
            when(stockItemRepository.saveAndFlush(item))
                    .thenThrow(new DataIntegrityViolationException("uk_stock_items_pool_sku_active"));

            assertThatThrownBy(() -> stockItemService.update(
                    poolId, itemId, "Calabresa", "cal-02", StockUnitOfMeasure.KG, BigDecimal.ONE, null))
                    .isInstanceOf(ConflictException.class);

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrue(itemId, poolId)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> stockItemService.findActiveByIdAndPool(poolId, itemId))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }
}