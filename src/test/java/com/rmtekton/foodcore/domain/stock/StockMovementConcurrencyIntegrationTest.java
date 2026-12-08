package com.rmtekton.foodcore.domain.stock;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.domain.store.StoreService;
import com.rmtekton.foodcore.domain.user.User;
import com.rmtekton.foodcore.domain.user.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class StockMovementConcurrencyIntegrationTest {

    @Autowired
    private UserService userService;

    @Autowired
    private StockPoolService stockPoolService;

    @Autowired
    private StoreService storeService;

    @Autowired
    private StockItemService stockItemService;

    @Autowired
    private StockMovementService stockMovementService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<UUID> createdPoolIds = new ArrayList<>();
    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (UUID poolId : createdPoolIds) {
            jdbcTemplate.update("DELETE FROM stock_movements WHERE stock_pool_id = ?", poolId);
            jdbcTemplate.update("DELETE FROM stock_items WHERE stock_pool_id = ?", poolId);
            jdbcTemplate.update("DELETE FROM stores WHERE stock_pool_id = ?", poolId);
            jdbcTemplate.update("DELETE FROM stock_pools WHERE id = ?", poolId);
        }
        createdPoolIds.clear();

        for (UUID userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdUserIds.clear();
    }

    @Test
    @DisplayName("Deve eliminar Lost Updates via PESSIMISTIC_WRITE e permitir saldo negativo sob 20 baixas simultâneas de 2 lojas no mesmo StockPool")
    void shouldPreventLostUpdatesAndAllowNegativeStockAcrossTwoStoresSharingStockPool() throws InterruptedException {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User operator = userService.register("Operador Estoque", "stock-" + suffix + "@rmtekton.com", "SenhaForte2026");
        createdUserIds.add(operator.getId());

        StockPool sharedPool = stockPoolService.create("Cozinha Central " + suffix, "Pool compartilhado entre duas marcas");
        createdPoolIds.add(sharedPool.getId());

        Store storeA = storeService.create("Marca A " + suffix, "MARCA-A-" + suffix, sharedPool.getId());
        Store storeB = storeService.create("Marca B " + suffix, "MARCA-B-" + suffix, sharedPool.getId());

        StockItem mozzarella = stockItemService.create(
                sharedPool.getId(),
                "Mussarela Ralada",
                "MUSS-" + suffix,
                StockUnitOfMeasure.KG,
                new BigDecimal("1.000")
        );

        // Entrada inicial auditável de +2.000 kg
        stockMovementService.registerMovement(
                sharedPool.getId(),
                mozzarella.getId(),
                null,
                operator.getId(),
                StockMovementType.RESTOCK,
                new BigDecimal("2.000"),
                "Saldo inicial de turno"
        );

        // 10 threads da Loja A (-0.250 kg cada = -2.500 kg) + 10 threads da Loja B (-0.150 kg cada = -1.500 kg)
        // Total de baixas = -4.000 kg -> Saldo final esperado = 2.000 - 4.000 = -2.000 kg
        int totalThreads = 20;
        CountDownLatch readyLatch = new CountDownLatch(totalThreads);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(totalThreads);

        AtomicInteger successCount = new AtomicInteger();
        AtomicInteger unexpectedErrorCount = new AtomicInteger();

        ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
        try {
            for (int i = 0; i < totalThreads; i++) {
                final boolean isStoreA = (i % 2 == 0);
                final UUID targetStoreId = isStoreA ? storeA.getId() : storeB.getId();
                final BigDecimal deductionQty = isStoreA ? new BigDecimal("0.250") : new BigDecimal("0.150");
                final int orderNumber = i + 1;

                executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        startLatch.await();
                        stockMovementService.deductForSale(
                                targetStoreId,
                                mozzarella.getId(),
                                operator.getId(),
                                deductionQty,
                                "Pedido concorrente #" + orderNumber
                        );
                        successCount.incrementAndGet();
                    } catch (Throwable ex) {
                        unexpectedErrorCount.incrementAndGet();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();
            assertThat(doneLatch.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }

        assertThat(unexpectedErrorCount.get()).isZero();
        assertThat(successCount.get()).isEqualTo(totalThreads);

        StockItem refreshedItem = stockItemService.findActiveByIdAndPool(sharedPool.getId(), mozzarella.getId());
        assertThat(refreshedItem.getCurrentQuantity()).isEqualByComparingTo("-2.000");
        assertThat(refreshedItem.isBelowMinimum()).isTrue();

        List<StockMovement> history = stockMovementService.findItemHistory(sharedPool.getId(), mozzarella.getId());
        assertThat(history).hasSize(21); // 1 RESTOCK + 20 SALE_DEDUCTION

        long storeAMovements = history.stream().filter(m -> storeA.getId().equals(m.getStoreId())).count();
        long storeBMovements = history.stream().filter(m -> storeB.getId().equals(m.getStoreId())).count();
        BigDecimal ledgerSum = history.stream()
                .map(StockMovement::getQuantityDelta)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(storeAMovements).isEqualTo(10);
        assertThat(storeBMovements).isEqualTo(10);
        assertThat(ledgerSum).isEqualByComparingTo("-2.000");
        assertThat(ledgerSum).isEqualByComparingTo(refreshedItem.getCurrentQuantity());
    }

    @Test
    @DisplayName("Deve preservar exatidão matemática sob rajada mista concorrente de RESTOCK, SALE_DEDUCTION, WASTE e ADJUSTMENT")
    void shouldMaintainExactAlgebraicSumUnderMixedConcurrentMovements() throws InterruptedException {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User operator = userService.register("Operador Misto", "mixed-" + suffix + "@rmtekton.com", "SenhaForte2026");
        createdUserIds.add(operator.getId());

        StockPool pool = stockPoolService.create("Cozinha Mista " + suffix, null);
        createdPoolIds.add(pool.getId());

        Store store = storeService.create("Loja Unica " + suffix, "UNICA-" + suffix, pool.getId());
        StockItem calabresa = stockItemService.create(
                pool.getId(),
                "Calabresa Fatiada",
                "CAL-" + suffix,
                StockUnitOfMeasure.KG,
                new BigDecimal("2.000")
        );

        // 4 RESTOCK (+1.000 = +4.000)
        // 4 SALE_DEDUCTION (-0.300 = -1.200)
        // 4 WASTE_OR_LOSS (-0.125 = -0.500)
        // 4 INVENTORY_ADJUSTMENT (-0.075 = -0.300)
        // Saldo líquido esperado = 4.000 - 1.200 - 0.500 - 0.300 = +2.000 kg
        int totalThreads = 16;
        CountDownLatch readyLatch = new CountDownLatch(totalThreads);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(totalThreads);

        AtomicInteger unexpectedErrorCount = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
        try {
            for (int i = 0; i < totalThreads; i++) {
                final int bucket = i % 4;
                executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        startLatch.await();
                        switch (bucket) {
                            case 0 -> stockMovementService.registerMovement(
                                    pool.getId(), calabresa.getId(), null, operator.getId(),
                                    StockMovementType.RESTOCK, new BigDecimal("1.000"), "Reposição concorrente");
                            case 1 -> stockMovementService.deductForSale(
                                    store.getId(), calabresa.getId(), operator.getId(),
                                    new BigDecimal("0.300"), "Venda concorrente");
                            case 2 -> stockMovementService.registerMovement(
                                    pool.getId(), calabresa.getId(), store.getId(), operator.getId(),
                                    StockMovementType.WASTE_OR_LOSS, new BigDecimal("0.125"), "Quebra concorrente");
                            default -> stockMovementService.registerMovement(
                                    pool.getId(), calabresa.getId(), null, operator.getId(),
                                    StockMovementType.INVENTORY_ADJUSTMENT, new BigDecimal("-0.075"), "Ajuste concorrente");
                        }
                    } catch (Throwable ex) {
                        unexpectedErrorCount.incrementAndGet();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
            startLatch.countDown();
            assertThat(doneLatch.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }

        assertThat(unexpectedErrorCount.get()).isZero();

        StockItem refreshed = stockItemService.findActiveByIdAndPool(pool.getId(), calabresa.getId());
        List<StockMovement> history = stockMovementService.findItemHistory(pool.getId(), calabresa.getId());
        BigDecimal ledgerSum = history.stream()
                .map(StockMovement::getQuantityDelta)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(history).hasSize(16);
        assertThat(refreshed.getCurrentQuantity()).isEqualByComparingTo("2.000");
        assertThat(ledgerSum).isEqualByComparingTo("2.000");
    }

    @Test
    @DisplayName("Deve preservar imutabilidade do Padrão Snapshot no ledger após alteração do insumo e permitir reuso de SKU/código/nome após Soft Delete")
    void shouldPreserveSnapshotImmutabilityAndAllowReuseAfterSoftDeleteInRealPostgres() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User operator = userService.register("Auditor Snapshot", "snap-" + suffix + "@rmtekton.com", "SenhaForte2026");
        createdUserIds.add(operator.getId());

        String poolName = "Cozinha Snapshot " + suffix;
        String storeCode = "SNAP-STORE-" + suffix;
        String itemSku = "SNAP-SKU-" + suffix;

        StockPool pool = stockPoolService.create(poolName, "Inicial");
        createdPoolIds.add(pool.getId());

        Store store = storeService.create("Loja Snapshot", storeCode, pool.getId());
        StockItem item = stockItemService.create(
                pool.getId(),
                "Mussarela Comum",
                itemSku,
                StockUnitOfMeasure.KG,
                new BigDecimal("1.000")
        );

        stockMovementService.registerMovement(
                pool.getId(), item.getId(), null, operator.getId(),
                StockMovementType.RESTOCK, new BigDecimal("5.000"), "Reposição pré-alteração"
        );
        stockMovementService.deductForSale(
                store.getId(), item.getId(), operator.getId(),
                new BigDecimal("1.500"), "Venda pré-alteração"
        );

        // Renomeia o insumo e muda a unidade de medida
        stockItemService.update(
                pool.getId(),
                item.getId(),
                "Mussarela Búfala Premium",
                itemSku + "-V2",
                StockUnitOfMeasure.G,
                new BigDecimal("500.000")
        );

        stockMovementService.registerMovement(
                pool.getId(), item.getId(), store.getId(), operator.getId(),
                StockMovementType.WASTE_OR_LOSS, new BigDecimal("0.500"), "Quebra pós-alteração"
        );

        List<StockMovement> history = stockMovementService.findItemHistory(pool.getId(), item.getId());
        assertThat(history).hasSize(3);

        StockMovement beforeRestock = history.stream()
                .filter(m -> "Reposição pré-alteração".equals(m.getReason()))
                .findFirst().orElseThrow();
        StockMovement beforeSale = history.stream()
                .filter(m -> "Venda pré-alteração".equals(m.getReason()))
                .findFirst().orElseThrow();
        StockMovement afterWaste = history.stream()
                .filter(m -> "Quebra pós-alteração".equals(m.getReason()))
                .findFirst().orElseThrow();

        // Passado intocado (Padrão Snapshot)
        assertThat(beforeRestock.getStockItemNameSnapshot()).isEqualTo("Mussarela Comum");
        assertThat(beforeRestock.getUnitOfMeasureSnapshot()).isEqualTo(StockUnitOfMeasure.KG);
        assertThat(beforeSale.getStockItemNameSnapshot()).isEqualTo("Mussarela Comum");
        assertThat(beforeSale.getUnitOfMeasureSnapshot()).isEqualTo(StockUnitOfMeasure.KG);

        // Novo lançamento já reflete o novo estado
        assertThat(afterWaste.getStockItemNameSnapshot()).isEqualTo("Mussarela Búfala Premium");
        assertThat(afterWaste.getUnitOfMeasureSnapshot()).isEqualTo(StockUnitOfMeasure.G);

        // Prova de reuso dos índices parciais (WHERE active = TRUE) após Soft Delete
        stockItemService.deactivate(pool.getId(), item.getId());
        StockItem recreatedItem = stockItemService.create(
                pool.getId(), "Novo Insumo", itemSku + "-V2", StockUnitOfMeasure.KG, BigDecimal.ONE
        );
        assertThat(recreatedItem.getId()).isNotEqualTo(item.getId());

        stockItemService.deactivate(pool.getId(), recreatedItem.getId());
        storeService.deactivate(store.getId());
        stockPoolService.deactivate(pool.getId());

        StockPool recreatedPool = stockPoolService.create(poolName, "Recriado após Soft Delete");
        createdPoolIds.add(recreatedPool.getId());
        Store recreatedStore = storeService.create("Loja Recriada", storeCode, recreatedPool.getId());

        assertThat(recreatedPool.getId()).isNotEqualTo(pool.getId());
        assertThat(recreatedStore.getId()).isNotEqualTo(store.getId());
    }

    @Test
    @DisplayName("Deve impedir estado corrompido (StockPool inativo com loja ativa) sob corrida simultânea entre deactivate e createStore")
    void shouldNeverLeaveInactiveStockPoolWithActiveStoreUnderConcurrentRace() throws InterruptedException {
        int rounds = 5;
        int storeThreadsPerRound = 5;

        for (int round = 0; round < rounds; round++) {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            StockPool pool = stockPoolService.create("Pool Corrida " + round + " " + suffix, null);
            createdPoolIds.add(pool.getId());

            int totalThreads = storeThreadsPerRound + 1;
            CountDownLatch readyLatch = new CountDownLatch(totalThreads);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch doneLatch = new CountDownLatch(totalThreads);

            AtomicInteger deactivateSucceeded = new AtomicInteger();
            AtomicInteger deactivateBlocked = new AtomicInteger();
            AtomicInteger storeCreated = new AtomicInteger();
            AtomicInteger storeRejectedPoolInactive = new AtomicInteger();
            AtomicInteger unexpectedErrors = new AtomicInteger();

            ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
            try {
                // Thread 0 tenta desativar o StockPool
                executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        startLatch.await();
                        stockPoolService.deactivate(pool.getId());
                        deactivateSucceeded.incrementAndGet();
                    } catch (BusinessRuleException ex) {
                        deactivateBlocked.incrementAndGet();
                    } catch (Throwable ex) {
                        unexpectedErrors.incrementAndGet();
                    } finally {
                        doneLatch.countDown();
                    }
                });

                // Threads 1..5 tentam criar lojas vinculadas a este mesmo StockPool no mesmo microssegundo
                for (int i = 0; i < storeThreadsPerRound; i++) {
                    final int idx = i;
                    executor.submit(() -> {
                        readyLatch.countDown();
                        try {
                            startLatch.await();
                            storeService.create(
                                    "Loja Corrida " + idx,
                                    "RACE-" + idx + "-" + suffix,
                                    pool.getId()
                            );
                            storeCreated.incrementAndGet();
                        } catch (ResourceNotFoundException ex) {
                            storeRejectedPoolInactive.incrementAndGet();
                        } catch (Throwable ex) {
                            unexpectedErrors.incrementAndGet();
                        } finally {
                            doneLatch.countDown();
                        }
                    });
                }

                assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
                startLatch.countDown();
                assertThat(doneLatch.await(30, TimeUnit.SECONDS)).isTrue();
            } finally {
                executor.shutdownNow();
            }

            assertThat(unexpectedErrors.get()).isZero();
            assertThat(deactivateSucceeded.get() + deactivateBlocked.get()).isEqualTo(1);

            Boolean poolIsActive = jdbcTemplate.queryForObject(
                    "SELECT active FROM stock_pools WHERE id = ?", Boolean.class, pool.getId()
            );
            Integer activeStoreCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM stores WHERE stock_pool_id = ? AND active = TRUE", Integer.class, pool.getId()
            );

            // Invariante absoluta: ou o pool foi desativado com ZERO lojas, ou permaneceu ativo com TODAS as lojas válidas
            if (Boolean.FALSE.equals(poolIsActive)) {
                assertThat(deactivateSucceeded.get()).isEqualTo(1);
                assertThat(activeStoreCount).isZero();
                assertThat(storeCreated.get()).isZero();
                assertThat(storeRejectedPoolInactive.get()).isEqualTo(storeThreadsPerRound);
            } else {
                assertThat(deactivateBlocked.get()).isEqualTo(1);
                assertThat(activeStoreCount).isEqualTo(storeThreadsPerRound);
                assertThat(storeCreated.get()).isEqualTo(storeThreadsPerRound);
                assertThat(storeRejectedPoolInactive.get()).isZero();
            }
        }
    }
}