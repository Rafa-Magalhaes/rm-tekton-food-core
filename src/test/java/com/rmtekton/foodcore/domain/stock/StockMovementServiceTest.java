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
    @DisplayName("Cenários Padrão: ADR-003 e 3 Modos de Entrada por Embalagem")
    class StandardScenarios {

        @Test
        @DisplayName("Deve permitir saldo negativo em SALE_DEDUCTION e gravar snapshot imutável")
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
                    poolId, itemId, storeId, userId,
                    StockMovementType.SALE_DEDUCTION, new BigDecimal("2.5"), "  Pedido #1042  "
            );

            assertThat(item.getCurrentQuantity()).isEqualTo(new BigDecimal("-1.500"));
            assertThat(item.getHealthStatus()).isEqualTo(StockHealthStatus.NEGATIVE);
            assertThat(movement.getQuantityDelta()).isEqualTo(new BigDecimal("-2.500"));
            assertThat(movement.getBalanceAfter()).isEqualTo(new BigDecimal("-1.500"));
            assertThat(movement.getStockItemNameSnapshot()).isEqualTo("Mussarela Ralada");
        }

        @Test
        @DisplayName("Modo Embalagem Padrão: deve calcular 10 x 0.900 L = 9.000 L no backend e registrar rastro no motivo")
        void shouldCalculateStandardPackagingRestockInBackend() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            StockItem molho = StockItem.builder()
                    .id(itemId)
                    .stockPool(pool)
                    .name("Molho de Tomate")
                    .sku("MOLHO-01")
                    .unitOfMeasure(StockUnitOfMeasure.L)
                    .currentQuantity(new BigDecimal("1.000"))
                    .packageQuantity(new BigDecimal("0.900"))
                    .active(true)
                    .build();
            User admin = User.builder().id(userId).role(UserRole.ADMIN).active(true).build();

            when(userRepository.findByIdAndActiveTrue(userId)).thenReturn(Optional.of(admin));
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(molho));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(inv -> inv.getArgument(0));

            StockMovement movement = stockMovementService.registerMovement(
                    poolId, itemId, null, userId,
                    StockMovementType.RESTOCK, null, 10, null, "Compra fornecedor NF 300"
            );

            assertThat(molho.getCurrentQuantity()).isEqualTo(new BigDecimal("10.000"));
            assertThat(movement.getQuantityDelta()).isEqualTo(new BigDecimal("9.000"));
            assertThat(movement.getReason()).isEqualTo("Compra fornecedor NF 300 (10x 0.900 L)");
        }

        @Test
        @DisplayName("Modo Embalagem Avulsa: deve calcular 2 x 15.000 KG = 30.000 KG sem alterar o padrão salvo no insumo")
        void shouldCalculateAdHocPackagingRestockWithoutMutatingDefaultPackageQuantity() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            StockItem frango = StockItem.builder()
                    .id(itemId)
                    .stockPool(pool)
                    .name("Peito de Frango")
                    .sku("FRANGO-01")
                    .unitOfMeasure(StockUnitOfMeasure.KG)
                    .currentQuantity(new BigDecimal("2.000"))
                    .packageQuantity(new BigDecimal("1.000"))
                    .active(true)
                    .build();
            User admin = User.builder().id(userId).role(UserRole.ADMIN).active(true).build();

            when(userRepository.findByIdAndActiveTrue(userId)).thenReturn(Optional.of(admin));
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(frango));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(inv -> inv.getArgument(0));

            StockMovement movement = stockMovementService.registerMovement(
                    poolId, itemId, null, userId,
                    StockMovementType.RESTOCK, null, 2, new BigDecimal("15"), "Compra Fornecedor B - Caixas fechadas"
            );

            assertThat(frango.getCurrentQuantity()).isEqualTo(new BigDecimal("32.000"));
            assertThat(frango.getPackageQuantity()).isEqualTo(new BigDecimal("1.000"));
            assertThat(movement.getQuantityDelta()).isEqualTo(new BigDecimal("30.000"));
            assertThat(movement.getReason()).contains("(2x 15.000 KG)");
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros do StockMovementService")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve bloquear combinação inválida de quantity + packageCount, packageCount fora de RESTOCK e insumo sem embalagem padrão")
        void shouldRejectInvalidPackagingCombinationsAndMissingDefaultPackage() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            User admin = User.builder().id(userId).role(UserRole.ADMIN).active(true).build();
            StockItem granel = StockItem.builder()
                    .id(itemId)
                    .name("Queijo Coalho")
                    .unitOfMeasure(StockUnitOfMeasure.KG)
                    .currentQuantity(new BigDecimal("0.000"))
                    .packageQuantity(null)
                    .active(true)
                    .build();

            // Ambos quantity e packageCount enviados juntos
            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId,
                    StockMovementType.RESTOCK, BigDecimal.TEN, 5, null, "Ambíguo"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("nunca ambos");

            // packageCount em SALE_DEDUCTION
            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId,
                    StockMovementType.SALE_DEDUCTION, null, 2, null, "Inválido"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("RESTOCK");

            // packageCount = 0
            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId,
                    StockMovementType.RESTOCK, null, 0, null, "Zero"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("maior ou igual a 1");

            // Insumo a granel (sem packageQuantity) e sem overridePackageQuantity
            when(userRepository.findByIdAndActiveTrue(userId)).thenReturn(Optional.of(admin));
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(itemId, poolId))
                    .thenReturn(Optional.of(granel));

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId,
                    StockMovementType.RESTOCK, null, 3, null, "Sem padrão"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("não possui medida de embalagem padrão");

            verify(stockMovementRepository, never()).save(any());
        }

        @Test
        @DisplayName("Deve rejeitar quantidade zero, sinais inválidos, 4 casas decimais e estouro numérico")
        void shouldRejectZeroInvalidSignExcessScaleAndNumericOverflow() {
            UUID poolId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.INVENTORY_ADJUSTMENT, BigDecimal.ZERO, "Zero"))
                    .isInstanceOf(BusinessRuleException.class);

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.RESTOCK, new BigDecimal("-2.000"), "Negativo"))
                    .isInstanceOf(BusinessRuleException.class);

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.RESTOCK, new BigDecimal("0.1234"), "4 casas"))
                    .isInstanceOf(BusinessRuleException.class);

            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId, StockMovementType.RESTOCK, new BigDecimal("1000000000.000"), "Gigante"))
                    .isInstanceOf(BusinessRuleException.class);
        }
    }
}