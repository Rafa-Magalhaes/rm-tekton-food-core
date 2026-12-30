package com.rmtekton.foodcore.domain.stock;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.domain.store.StoreRepository;
import com.rmtekton.foodcore.domain.user.User;
import com.rmtekton.foodcore.domain.user.UserRepository;
import com.rmtekton.foodcore.domain.user.UserRole;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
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

    @Mock
    private EntityManager entityManager;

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

            verify(entityManager).refresh(item);
            verify(stockItemRepository).saveAndFlush(item);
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

        @Test
        @DisplayName("Deve efetuar baixa consolidada de pedido (COURTESY/SALE_DEDUCTION) adquirindo locks em ordem determinística de UUID, recarregando Cache L1 e gravando orderId")
        void shouldDeductConsolidatedForOrderInDeterministicUuidOrder() {
            UUID poolId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            UUID orderId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            UUID smallerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
            UUID largerId = UUID.fromString("00000000-0000-0000-0000-000000000002");

            StockPool pool = StockPool.builder().id(poolId).name("Cozinha Central").active(true).build();
            Store store = Store.builder().id(storeId).name("Bella Pizza").code("BELLA").stockPool(pool).active(true).build();
            User operator = User.builder().id(userId).role(UserRole.USER).active(true).build();

            StockItem itemA = StockItem.builder()
                    .id(smallerId).stockPool(pool).name("Caixa G").sku("CX-G")
                    .unitOfMeasure(StockUnitOfMeasure.UNIT)
                    .currentQuantity(new BigDecimal("1.000"))
                    .minimumQuantity(new BigDecimal("5.000"))
                    .active(true).build();
            StockItem itemB = StockItem.builder()
                    .id(largerId).stockPool(pool).name("Mussarela").sku("MUSS")
                    .unitOfMeasure(StockUnitOfMeasure.KG)
                    .currentQuantity(new BigDecimal("0.100"))
                    .minimumQuantity(new BigDecimal("2.000"))
                    .active(true).build();

            when(userRepository.findByIdAndActiveTrue(userId)).thenReturn(Optional.of(operator));
            when(storeRepository.findByIdAndActiveTrue(storeId)).thenReturn(Optional.of(store));
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(smallerId, poolId))
                    .thenReturn(Optional.of(itemA));
            when(stockItemRepository.findByIdAndStockPoolIdAndActiveTrueForUpdate(largerId, poolId))
                    .thenReturn(Optional.of(itemB));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(inv -> inv.getArgument(0));

            // Envia propositalmente fora de ordem (largerId antes de smallerId) para provar a ordenação anti-deadlock
            Map<UUID, BigDecimal> unsortedConsumption = new LinkedHashMap<>();
            unsortedConsumption.put(largerId, new BigDecimal("0.250"));
            unsortedConsumption.put(smallerId, new BigDecimal("2.000"));

            List<StockMovement> movements = stockMovementService.deductConsolidatedForOrder(
                    poolId, storeId, orderId, userId,
                    StockMovementType.COURTESY, unsortedConsumption, "Baixa consolidada cortesia #1001"
            );

            InOrder lockOrder = inOrder(stockItemRepository, entityManager);
            lockOrder.verify(stockItemRepository).findByIdAndStockPoolIdAndActiveTrueForUpdate(smallerId, poolId);
            lockOrder.verify(entityManager).refresh(itemA);
            lockOrder.verify(stockItemRepository).saveAndFlush(itemA);
            lockOrder.verify(stockItemRepository).findByIdAndStockPoolIdAndActiveTrueForUpdate(largerId, poolId);
            lockOrder.verify(entityManager).refresh(itemB);
            lockOrder.verify(stockItemRepository).saveAndFlush(itemB);

            assertThat(movements).hasSize(2);
            assertThat(movements).allSatisfy(m -> {
                assertThat(m.getOrderId()).isEqualTo(orderId);
                assertThat(m.getMovementType()).isEqualTo(StockMovementType.COURTESY);
            });
            assertThat(itemA.getCurrentQuantity()).isEqualTo(new BigDecimal("-1.000"));
            assertThat(itemB.getCurrentQuantity()).isEqualTo(new BigDecimal("-0.150"));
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

        @Test
        @DisplayName("Deve bloquear baixa consolidada com tipo inválido (RESTOCK), mapa vazio, insumo nulo ou loja ausente em COURTESY")
        void shouldRejectInvalidConsolidatedOrderDeductionInputs() {
            UUID poolId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();
            UUID orderId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID itemId = UUID.randomUUID();

            assertThatThrownBy(() -> stockMovementService.deductConsolidatedForOrder(
                    poolId, storeId, orderId, userId,
                    StockMovementType.RESTOCK, Map.of(itemId, BigDecimal.ONE), "Tipo inválido"
            )).isInstanceOf(BusinessRuleException.class);

            assertThatThrownBy(() -> stockMovementService.deductConsolidatedForOrder(
                    poolId, storeId, orderId, userId,
                    StockMovementType.SALE_DEDUCTION, Map.of(), "Mapa vazio"
            )).isInstanceOf(BusinessRuleException.class);

            Map<UUID, BigDecimal> mapWithNullKey = new LinkedHashMap<>();
            mapWithNullKey.put(null, BigDecimal.ONE);
            assertThatThrownBy(() -> stockMovementService.deductConsolidatedForOrder(
                    poolId, storeId, orderId, userId,
                    StockMovementType.SALE_DEDUCTION, mapWithNullKey, "Chave nula"
            )).isInstanceOf(BusinessRuleException.class);

            when(userRepository.findByIdAndActiveTrue(userId))
                    .thenReturn(Optional.of(User.builder().id(userId).role(UserRole.ADMIN).active(true).build()));
            assertThatThrownBy(() -> stockMovementService.registerMovement(
                    poolId, itemId, null, userId,
                    StockMovementType.COURTESY, BigDecimal.ONE, "Cortesia sem loja"
            )).isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("loja é obrigatória");
        }
    }
}