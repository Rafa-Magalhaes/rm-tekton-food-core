package com.rmtekton.foodcore.domain.stock;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.domain.store.StoreRepository;
import com.rmtekton.foodcore.domain.user.User;
import com.rmtekton.foodcore.domain.user.UserRepository;
import com.rmtekton.foodcore.domain.user.UserRole;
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
class StockMovementServiceTest {

    @Mock
    private StockItemRepository stockItemRepository;

    @Mock
    private StockMovementRepository stockMovementRepository;

    @Mock
    private StoreRepository storeRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private StockMovementService stockMovementService;

    @Nested
    @DisplayName("Cenários Padrão e ADR-003 (Estoque Não-Bloqueante)")
    class StandardScenarios {

        @Test
        @DisplayName("Deve permitir saldo negativo em SALE_DEDUCTION e gravar snapshot imutável com storeId e stockPoolId")
        void shouldAllowNegativeBalanceOnSaleDeductionAndRecordImmutableSnapshot() {
            UUID poolId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            StockPool pool = StockPool.builder().id(poolId).name("Cozinha Central").active(true).build();
            Store store = Store.builder().id(storeId).name("Bella Pizza").code("BELLA").stockPool(pool).active(true).build();
            StockItem item = StockItem.builder()
                    .id(itemId)
                    .stockPool(pool)
                    .name("Mussarela Ralada")
                    .sku("MUSS-01")
                    .unitOfMeasure(StockUnitOfMeasure.KG)
                    .currentQuantity(new BigDecimal("1.000"))
                    .minimumQuantity(new BigDecimal("2.000"))
                    .active(true)
                    .build();
            User admin = User.builder().id(userId).role(UserRole.ADMIN).active(true).build();

            when(userRepository.findByIdAndActiveTrue(userId)).thenReturn(Optional.of(admin));
            when(storeRepository.findByIdAndActiveTrue(storeId)).thenReturn(Optional.of(store));
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(item));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(inv -> inv.getArgument(0));

            StockMovement movement = stockMovementService.registerMovement(
                    poolId,
                    itemId,
                    storeId,
                    userId,
                    StockMovementType.SALE_DEDUCTION,
                    new BigDecimal("2.5"),
                    "  Pedido #1042 - Pizza Grande  "
            );

            assertThat(item.getCurrentQuantity()).isEqualTo(new BigDecimal("-1.500"));
            assertThat(item.isBelowMinimum()).isTrue();
            assertThat(movement.getQuantityDelta()).isEqualTo(new BigDecimal("-2.500"));
            assertThat(movement.getBalanceBefore()).isEqualTo(new BigDecimal("1.000"));
            assertThat(movement.getBalanceAfter()).isEqualTo(new BigDecimal("-1.500"));
            assertThat(movement.getStoreId()).isEqualTo(storeId);
            assertThat(movement.getStockPoolId()).isEqualTo(poolId);
            assertThat(movement.getStockItemNameSnapshot()).isEqualTo("Mussarela Ralada");
            assertThat(movement.getUnitOfMeasureSnapshot()).isEqualTo(StockUnitOfMeasure.KG);
            assertThat(movement.getReason()).isEqualTo("Pedido #1042 - Pizza Grande");
        }

        @Test
        @DisplayName("Deve resolver StockPool automaticamente via deductForSale para integração interna de pedidos")
        void shouldResolvePoolAutomaticallyInDeductForSale() {
            UUID poolId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID operatorId = UUID.randomUUID();

            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            Store store = Store.builder().id(storeId).name("TB Pizza").code("TB").stockPool(pool).active(true).build();
            StockItem item = StockItem.builder()
                    .id(itemId)
                    .stockPool(pool)
                    .name("Caixa G")
                    .sku("CX-G")
                    .unitOfMeasure(StockUnitOfMeasure.UNIT)
                    .currentQuantity(new BigDecimal("10.000"))
                    .minimumQuantity(new BigDecimal("5.000"))
                    .active(true)
                    .build();
            User operator = User.builder().id(operatorId).role(UserRole.USER).active(true).build();

            when(storeRepository.findByIdAndActiveTrue(storeId)).thenReturn(Optional.of(store));
            when(userRepository.findByIdAndActiveTrue(operatorId)).thenReturn(Optional.of(operator));
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(item));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(inv -> inv.getArgument(0));

            StockMovement movement = stockMovementService.deductForSale(
                    storeId, itemId, operatorId, BigDecimal.ONE, "Pedido Balcão #55"
            );

            assertThat(movement.getMovementType()).isEqualTo(StockMovementType.SALE_DEDUCTION);
            assertThat(movement.getStockPoolId()).isEqualTo(poolId);
            assertThat(movement.getStoreId()).isEqualTo(storeId);
            assertThat(movement.getBalanceAfter()).isEqualTo(new BigDecimal("9.000"));
        }

        @Test
        @DisplayName("Deve aceitar RESTOCK positivo, WASTE_OR_LOSS subtraindo e INVENTORY_ADJUSTMENT positivo e negativo")
        void shouldSupportRestockWasteAndSignedInventoryAdjustments() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            StockItem item = StockItem.builder()
                    .id(itemId)
                    .stockPool(pool)
                    .name("Calabresa")
                    .sku("CAL-01")
                    .unitOfMeasure(StockUnitOfMeasure.KG)
                    .currentQuantity(new BigDecimal("0.000"))
                    .active(true)
                    .build();
            User admin = User.builder().id(userId).role(UserRole.ADMIN).active(true).build();

            when(userRepository.findByIdAndActiveTrue(userId)).thenReturn(Optional.of(admin));
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(item));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(inv -> inv.getArgument(0));

            stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.RESTOCK, new BigDecimal("10"), "Compra NF 991"
            );
            assertThat(item.getCurrentQuantity()).isEqualTo(new BigDecimal("10.000"));

            stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.WASTE_OR_LOSS, new BigDecimal("0.5"), "Quebra forno"
            );
            assertThat(item.getCurrentQuantity()).isEqualTo(new BigDecimal("9.500"));

            stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.INVENTORY_ADJUSTMENT, new BigDecimal("-1.25"), "Inventário semanal"
            );
            assertThat(item.getCurrentQuantity()).isEqualTo(new BigDecimal("8.250"));

            stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.INVENTORY_ADJUSTMENT, new BigDecimal("0.75"), "Recontagem"
            );
            assertThat(item.getCurrentQuantity()).isEqualTo(new BigDecimal("9.000"));
        }

        @Test
        @DisplayName("Deve consultar extrato de movimentações apenas quando insumo pertencer ao StockPool informado")
        void shouldReturnHistoryForActiveItemInPool() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            StockItem item = StockItem.builder().id(itemId).active(true).build();
            StockMovement movement = StockMovement.builder().id(UUID.randomUUID()).stockItemId(itemId).build();

            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrue(itemId, poolId)).thenReturn(Optional.of(item));
            when(stockMovementRepository.findAllByStockItemIdAndStockPoolIdOrderByCreatedAtDesc(itemId, poolId))
                    .thenReturn(List.of(movement));

            assertThat(stockMovementService.findItemHistory(poolId, itemId)).containsExactly(movement);
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros do StockMovementService")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve bloquear SALE_DEDUCTION sem storeId ou com loja pertencente a outro StockPool")
        void shouldBlockSaleDeductionWithoutStoreOrFromDifferentStockPool() {
            UUID poolAId = UUID.randomUUID();
            UUID poolBId = UUID.randomUUID();
            UUID storeBId = UUID.randomUUID();
            UUID itemAId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            StockPool poolB = StockPool.builder().id(poolBId).name("Filial B").active(true).build();
            Store storeB = Store.builder().id(storeBId).name("Loja B").code("LOJA-B").stockPool(poolB).active(true).build();
            User admin = User.builder().id(userId).role(UserRole.ADMIN).active(true).build();

            when(userRepository.findByIdAndActiveTrue(userId)).thenReturn(Optional.of(admin));
            when(storeRepository.findByIdAndActiveTrue(storeBId)).thenReturn(Optional.of(storeB));

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolAId, itemAId, null, userId, StockMovementType.SALE_DEDUCTION, BigDecimal.ONE, "Venda"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("loja é obrigatória");

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolAId, itemAId, storeBId, userId, StockMovementType.SALE_DEDUCTION, BigDecimal.ONE, "Venda"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("não pertence ao centro de estoque");

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolAId, itemAId, storeBId, userId, StockMovementType.WASTE_OR_LOSS, BigDecimal.ONE, "Perda"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("não pertence ao centro de estoque");

            verify(stockItemRepository, never()).findByIdAndStockPoolIdAndActiveTrueForUpdate(any(), any());
        }

        @Test
        @DisplayName("Deve impedir estouro numérico (MAX_MAGNITUDE) tanto no saldo positivo quanto no negativo")
        void shouldBlockNumericOverflowOnPositiveAndNegativeResultingBalance() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            StockItem nearPositiveLimit = StockItem.builder()
                    .id(itemId)
                    .stockPool(pool)
                    .name("Farinha")
                    .sku("FAR-01")
                    .unitOfMeasure(StockUnitOfMeasure.KG)
                    .currentQuantity(new BigDecimal("999999999.000"))
                    .active(true)
                    .build();
            StockItem nearNegativeLimit = StockItem.builder()
                    .id(itemId)
                    .stockPool(pool)
                    .name("Farinha")
                    .sku("FAR-01")
                    .unitOfMeasure(StockUnitOfMeasure.KG)
                    .currentQuantity(new BigDecimal("-999999999.000"))
                    .active(true)
                    .build();
            User admin = User.builder().id(userId).role(UserRole.ADMIN).active(true).build();

            when(userRepository.findByIdAndActiveTrue(userId)).thenReturn(Optional.of(admin));
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(nearPositiveLimit))
                    .thenReturn(Optional.of(nearNegativeLimit));

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.RESTOCK, new BigDecimal("5.000"), "Estouro +"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("limite numérico suportado");

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.WASTE_OR_LOSS, new BigDecimal("5.000"), "Estouro -"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("limite numérico suportado");

            verify(stockItemRepository, never()).save(any());
            verify(stockMovementRepository, never()).save(any());
        }

        @Test
        @DisplayName("Deve rejeitar quantidade zero, sinais inválidos, mais de 3 casas decimais e magnitude excessiva")
        void shouldRejectZeroInvalidSignExcessScaleAndExcessMagnitude() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.INVENTORY_ADJUSTMENT, BigDecimal.ZERO, "Zero"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("não pode ser zero");

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.RESTOCK, new BigDecimal("-2.000"), "Negativo"))
                    .isInstanceOf(BusinessRuleException.class);

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.WASTE_OR_LOSS, new BigDecimal("-1.000"), "Negativo"))
                    .isInstanceOf(BusinessRuleException.class);

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.RESTOCK, new BigDecimal("0.1234"), "4 casas"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("3 casas decimais");

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.RESTOCK, new BigDecimal("1000000000.000"), "Gigante"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("limite suportado");

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, null, BigDecimal.ONE, "Sem tipo"))
                    .isInstanceOf(IllegalArgumentException.class);

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.RESTOCK, BigDecimal.ONE, "   "))
                    .isInstanceOf(IllegalArgumentException.class);

            verify(stockMovementRepository, never()).save(any());
        }

        @Test
        @DisplayName("Deve rejeitar usuário inativo, loja inexistente em deductForSale e histórico de item de outro pool")
        void shouldRejectInactiveUserMissingStoreAndCrossPoolHistory() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID inactiveUserId = UUID.randomUUID();
            UUID missingStoreId = UUID.randomUUID();

            when(userRepository.findByIdAndActiveTrue(inactiveUserId)).thenReturn(Optional.empty());
            when(storeRepository.findByIdAndActiveTrue(missingStoreId)).thenReturn(Optional.empty());
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrue(itemId, poolId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, inactiveUserId, StockMovementType.RESTOCK, BigDecimal.ONE, "Entrada"))
                    .isInstanceOf(ResourceNotFoundException.class);

            assertThatThrownBy(() -> stockMovementService.deductForSale(
                    null, itemId, inactiveUserId, BigDecimal.ONE, "Venda"))
                    .isInstanceOf(BusinessRuleException.class);

            assertThatThrownBy(() -> stockMovementService.deductForSale(
                    missingStoreId, itemId, inactiveUserId, BigDecimal.ONE, "Venda"))
                    .isInstanceOf(ResourceNotFoundException.class);

            assertThatThrownBy(() -> stockMovementService.findItemHistory(poolId, itemId))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }
}