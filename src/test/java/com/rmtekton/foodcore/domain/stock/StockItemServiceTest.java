package com.rmtekton.foodcore.domain.stock;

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

    @InjectMocks
    private StockItemService stockItemService;

    @Nested
    @DisplayName("Cenários Padrão do StockItemService")
    class StandardScenarios {

        @Test
        @DisplayName("Deve cadastrar insumo com saldo inicial 0.000, SKU normalizado e escala 3 no mínimo")
        void shouldCreateStockItemWithZeroInitialBalanceAndNormalizedScale() {
            UUID poolId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha Central").active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(stockItemRepository.existsByStockPoolIdAndSkuAndActiveTrue(poolId, "QUEIJO-MUSS")).thenReturn(false);
            when(stockItemRepository.saveAndFlush(any(StockItem.class))).thenAnswer(inv -> inv.getArgument(0));

            StockItem created = stockItemService.create(
                    poolId,
                    "  Mussarela Ralada  ",
                    "  queijo-muss ",
                    StockUnitOfMeasure.KG,
                    new BigDecimal("5.5")
            );

            ArgumentCaptor<StockItem> captor = ArgumentCaptor.forClass(StockItem.class);
            verify(stockItemRepository).saveAndFlush(captor.capture());

            assertThat(captor.getValue().getName()).isEqualTo("Mussarela Ralada");
            assertThat(captor.getValue().getSku()).isEqualTo("QUEIJO-MUSS");
            assertThat(captor.getValue().getCurrentQuantity()).isEqualByComparingTo("0.000");
            assertThat(captor.getValue().getMinimumQuantity()).isEqualTo(new BigDecimal("5.500"));
            assertThat(captor.getValue().isBelowMinimum()).isTrue();
            assertThat(created).isSameAs(captor.getValue());
        }

        @Test
        @DisplayName("Deve assumir quantidade mínima 0.000 quando o valor inicial informado for nulo")
        void shouldDefaultMinimumQuantityToZeroWhenNull() {
            UUID poolId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(stockItemRepository.existsByStockPoolIdAndSkuAndActiveTrue(poolId, "CAIXA-G")).thenReturn(false);
            when(stockItemRepository.saveAndFlush(any(StockItem.class))).thenAnswer(inv -> inv.getArgument(0));

            StockItem created = stockItemService.create(poolId, "Caixa Grande", "caixa-g", StockUnitOfMeasure.UNIT, null);

            assertThat(created.getMinimumQuantity()).isEqualTo(new BigDecimal("0.000"));
            assertThat(created.isBelowMinimum()).isFalse();
        }

        @Test
        @DisplayName("Deve atualizar insumo mantendo o próprio SKU sem falso 409 e preservando saldo atual")
        void shouldUpdateStockItemKeepingOwnSkuWithoutAlteringCurrentBalance() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            StockItem item = StockItem.builder()
                    .id(itemId)
                    .stockPool(pool)
                    .name("Mussarela Comum")
                    .sku("MUSS-01")
                    .unitOfMeasure(StockUnitOfMeasure.KG)
                    .currentQuantity(new BigDecimal("4.250"))
                    .minimumQuantity(new BigDecimal("2.000"))
                    .active(true)
                    .build();

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(item));
            when(stockItemRepository.existsAnotherActiveByPoolAndSku(poolId, "MUSS-01", itemId))
                    .thenReturn(false);
            when(stockItemRepository.saveAndFlush(item)).thenReturn(item);

            StockItem updated = stockItemService.update(
                    poolId,
                    itemId,
                    "  Mussarela Premium  ",
                    "  muss-01 ",
                    StockUnitOfMeasure.KG,
                    new BigDecimal("5")
            );

            assertThat(updated.getName()).isEqualTo("Mussarela Premium");
            assertThat(updated.getSku()).isEqualTo("MUSS-01");
            assertThat(updated.getMinimumQuantity()).isEqualTo(new BigDecimal("5.000"));
            assertThat(updated.getCurrentQuantity()).isEqualTo(new BigDecimal("4.250"));
            assertThat(updated.isBelowMinimum()).isTrue();
        }

        @Test
        @DisplayName("Deve executar Soft Delete no insumo sob lock pessimista e jamais chamar DELETE físico")
        void shouldDeactivateStockItemUsingLockAndSoftDelete() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            StockItem item = StockItem.builder()
                    .id(itemId)
                    .name("Orégano")
                    .sku("OREG-01")
                    .unitOfMeasure(StockUnitOfMeasure.G)
                    .active(true)
                    .build();

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(item));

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
        @DisplayName("Deve rejeitar quantidade mínima negativa, com mais de 3 casas decimais ou acima do limite máximo")
        void shouldRejectInvalidMinimumQuantities() {
            UUID poolId = UUID.randomUUID();

            assertThatThrownBy(() -> stockItemService.create(
                    poolId, "Mussarela", "MUSS-1", StockUnitOfMeasure.KG, new BigDecimal("-0.500")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("negativa");

            assertThatThrownBy(() -> stockItemService.create(
                    poolId, "Mussarela", "MUSS-1", StockUnitOfMeasure.KG, new BigDecimal("1.2345")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("3 casas decimais");

            assertThatThrownBy(() -> stockItemService.create(
                    poolId, "Mussarela", "MUSS-1", StockUnitOfMeasure.KG, new BigDecimal("1000000000.000")))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("limite suportado");

            verify(stockPoolRepository, never()).findByIdAndActiveTrueForUpdate(any());
        }

        @Test
        @DisplayName("Deve bloquear SKU duplicado no mesmo StockPool tanto no create quanto no update e sob condição de corrida")
        void shouldEnforcePoolScopedSkuUniquenessInCreateAndUpdate() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            StockItem item = StockItem.builder()
                    .id(itemId)
                    .stockPool(pool)
                    .name("Calabresa")
                    .sku("CAL-01")
                    .unitOfMeasure(StockUnitOfMeasure.KG)
                    .active(true)
                    .build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(stockItemRepository.existsByStockPoolIdAndSkuAndActiveTrue(poolId, "MUSS-1")).thenReturn(true);

            assertThatThrownBy(() -> stockItemService.create(
                    poolId, "Mussarela", "muss-1", StockUnitOfMeasure.KG, BigDecimal.ONE))
                    .isInstanceOf(ConflictException.class);

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(item));
            when(stockItemRepository.existsAnotherActiveByPoolAndSku(poolId, "MUSS-1", itemId))
                    .thenReturn(true);

            assertThatThrownBy(() -> stockItemService.update(
                    poolId, itemId, "Calabresa", "muss-1", StockUnitOfMeasure.KG, BigDecimal.ONE))
                    .isInstanceOf(ConflictException.class);

            when(stockItemRepository.existsAnotherActiveByPoolAndSku(poolId, "CAL-02", itemId))
                    .thenReturn(false);
            when(stockItemRepository.saveAndFlush(item))
                    .thenThrow(new DataIntegrityViolationException("uk_stock_items_pool_sku_active"));

            assertThatThrownBy(() -> stockItemService.update(
                    poolId, itemId, "Calabresa", "cal-02", StockUnitOfMeasure.KG, BigDecimal.ONE))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        @DisplayName("Deve bloquear acesso cruzado entre StockPools (anti-IDOR) em consulta, update e desativação")
        void shouldBlockCrossPoolAccessOnReadUpdateAndDeactivate() {
            UUID otherPoolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrue(itemId, otherPoolId))
                    .thenReturn(Optional.empty());
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, otherPoolId))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> stockItemService.findActiveByIdAndPool(otherPoolId, itemId))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> stockItemService.update(
                    otherPoolId, itemId, "Nome", "SKU", StockUnitOfMeasure.KG, BigDecimal.ZERO))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> stockItemService.deactivate(otherPoolId, itemId))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        @DisplayName("Deve rejeitar unidade nula, nome ou SKU em branco e pool inexistente na listagem")
        void shouldRejectMissingUnitBlankTextsAndNonExistentPoolOnList() {
            UUID poolId = UUID.randomUUID();
            when(stockPoolRepository.findByIdAndActiveTrue(poolId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> stockItemService.create(poolId, "Item", "SKU", null, BigDecimal.ZERO))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> stockItemService.create(poolId, "  ", "SKU", StockUnitOfMeasure.KG, BigDecimal.ZERO))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> stockItemService.create(poolId, "Item", "   ", StockUnitOfMeasure.KG, BigDecimal.ZERO))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> stockItemService.findAllActiveByPool(poolId))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }
}