package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.stock.StockHealthStatus;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemService;
import com.rmtekton.foodcore.domain.stock.StockMovement;
import com.rmtekton.foodcore.domain.stock.StockMovementService;
import com.rmtekton.foodcore.domain.stock.StockMovementType;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolService;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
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
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class CatalogAndPackagingConcurrencyIntegrationTest {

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
    private ProductBaseService productBaseService;

    @Autowired
    private ProductService productService;

    @Autowired
    private ConsumptionAndCapacityService consumptionAndCapacityService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<UUID> createdPoolIds = new ArrayList<>();
    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (UUID poolId : createdPoolIds) {
            jdbcTemplate.update(
                    "DELETE FROM product_recipe_items WHERE product_id IN (SELECT id FROM products WHERE stock_pool_id = ?)",
                    poolId
            );
            jdbcTemplate.update("DELETE FROM products WHERE stock_pool_id = ?", poolId);
            jdbcTemplate.update(
                    "DELETE FROM product_base_items WHERE product_base_id IN (SELECT id FROM product_bases WHERE stock_pool_id = ?)",
                    poolId
            );
            jdbcTemplate.update("DELETE FROM product_bases WHERE stock_pool_id = ?", poolId);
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
    @DisplayName("Deve validar no PostgreSQL real: 3 modos de RESTOCK por embalagem, alteração de packageQuantity sem afetar saldo, base única em meio-a-meio e pausa no cardápio público")
    void shouldValidatePackagingRestockHalfAndHalfConsumptionAndPublicMenuInRealPostgres() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User admin = userService.register("Admin Slice3", "s3-admin-" + suffix + "@rmtekton.com", "SenhaForte2026");
        createdUserIds.add(admin.getId());

        StockPool pool = stockPoolService.create("Cozinha Slice3 " + suffix, "Teste real V4");
        createdPoolIds.add(pool.getId());

        Store store = storeService.create("Bella Slice3", "BELLA-S3-" + suffix, pool.getId());

        // 1) Insumos com embalagem padrão
        StockItem box = stockItemService.create(pool.getId(), "Caixa G", "CX-G-" + suffix, StockUnitOfMeasure.UNIT, new BigDecimal("5.000"), new BigDecimal("1.000"));
        StockItem dough = stockItemService.create(pool.getId(), "Massa G", "MAS-G-" + suffix, StockUnitOfMeasure.UNIT, new BigDecimal("5.000"), new BigDecimal("1.000"));
        StockItem sauce = stockItemService.create(pool.getId(), "Molho Tomate", "MOLHO-" + suffix, StockUnitOfMeasure.L, new BigDecimal("2.700"), new BigDecimal("0.900"));
        StockItem oregano = stockItemService.create(pool.getId(), "Orégano", "OREG-" + suffix, StockUnitOfMeasure.KG, new BigDecimal("0.050"), new BigDecimal("0.100"));
        StockItem chocolate = stockItemService.create(pool.getId(), "Chocolate", "CHOC-" + suffix, StockUnitOfMeasure.KG, new BigDecimal("1.000"), new BigDecimal("1.000"));

        // Modo Embalagem Padrão: 10 sachês x 0.900 L = 9.000 L
        StockMovement sauceStandardRestock = stockMovementService.registerMovement(
                pool.getId(), sauce.getId(), null, admin.getId(),
                StockMovementType.RESTOCK, null, 10, null, "Compra Molho"
        );
        assertThat(sauceStandardRestock.getQuantityDelta()).isEqualTo(new BigDecimal("9.000"));
        assertThat(sauceStandardRestock.getReason()).contains("(10x 0.900 L)");

        // Modo Embalagem Avulsa: 2 galões x 5.000 L = 10.000 L -> saldo 19.000 L (sem alterar padrão 0.900)
        StockMovement sauceAdHocRestock = stockMovementService.registerMovement(
                pool.getId(), sauce.getId(), null, admin.getId(),
                StockMovementType.RESTOCK, null, 2, new BigDecimal("5.000"), "Compra Emergencial"
        );
        assertThat(sauceAdHocRestock.getBalanceAfter()).isEqualTo(new BigDecimal("19.000"));

        // Alterar embalagem padrão de 0.900 para 0.850 NUNCA altera o saldo já em estoque (19.000 L)
        StockItem updatedSauce = stockItemService.update(
                pool.getId(), sauce.getId(), "Molho Tomate Novo", "MOLHO-" + suffix,
                StockUnitOfMeasure.L, new BigDecimal("2.550"), new BigDecimal("0.850")
        );
        assertThat(updatedSauce.getCurrentQuantity()).isEqualTo(new BigDecimal("19.000"));
        assertThat(updatedSauce.getPackageQuantity()).isEqualTo(new BigDecimal("0.850"));
        assertThat(updatedSauce.getHealthStatus()).isEqualTo(StockHealthStatus.OK);

        // Reposições diretas para Caixa, Massa, Orégano e Chocolate
        stockMovementService.registerMovement(pool.getId(), box.getId(), null, admin.getId(), StockMovementType.RESTOCK, new BigDecimal("12.000"), "Entrada Caixas");
        stockMovementService.registerMovement(pool.getId(), dough.getId(), null, admin.getId(), StockMovementType.RESTOCK, new BigDecimal("12.000"), "Entrada Massas");
        stockMovementService.registerMovement(pool.getId(), oregano.getId(), null, admin.getId(), StockMovementType.RESTOCK, new BigDecimal("0.500"), "Entrada Orégano");
        stockMovementService.registerMovement(pool.getId(), chocolate.getId(), null, admin.getId(), StockMovementType.RESTOCK, new BigDecimal("1.500"), "Entrada Chocolate");

        // 2) Base Estrutural (Opção B: somente Caixa + Massa)
        ProductBaseDetails pizzaGBase = productBaseService.create(
                pool.getId(),
                "Pizza Grande",
                "PIZZA-G-" + suffix,
                List.of(
                        RecipeIngredientInput.builder().stockItemId(box.getId()).quantity(BigDecimal.ONE).build(),
                        RecipeIngredientInput.builder().stockItemId(dough.getId()).quantity(BigDecimal.ONE).build()
                )
        );

        // 3) Produtos Salgado + Doce compartilhando a mesma base estrutural
        ProductDetails margherita = productService.create(
                pool.getId(), pizzaGBase.getBase().getId(),
                "Marguerita G", "MARG-G-" + suffix, ProductCategory.SAVORY_PIZZA,
                "Molho e orégano", "https://cdn.rmtekton.com/marg.jpg", new BigDecimal("49.90"), true,
                List.of(
                        RecipeIngredientInput.builder().stockItemId(sauce.getId()).quantity(new BigDecimal("0.080")).build(),
                        RecipeIngredientInput.builder().stockItemId(oregano.getId()).quantity(new BigDecimal("0.005")).build()
                )
        );

        ProductDetails chocoPizza = productService.create(
                pool.getId(), pizzaGBase.getBase().getId(),
                "Chocolate G", "CHOC-G-" + suffix, ProductCategory.SWEET_PIZZA,
                "Chocolate ao leite", "https://cdn.rmtekton.com/choc.jpg", new BigDecimal("54.90"), true,
                List.of(
                        RecipeIngredientInput.builder().stockItemId(chocolate.getId()).quantity(new BigDecimal("0.150")).build()
                )
        );

        // 4) Consumo meio-a-meio real no banco: 1 caixa, 1 massa, 0.040 molho, 0.003 orégano (CEILING), 0.075 chocolate
        Map<UUID, BigDecimal> halfAndHalf = consumptionAndCapacityService.calculateOrderItemConsumption(
                pool.getId(), margherita.getProduct().getId(), chocoPizza.getProduct().getId(), 1
        );
        assertThat(halfAndHalf.get(box.getId())).isEqualTo(new BigDecimal("1.000"));
        assertThat(halfAndHalf.get(dough.getId())).isEqualTo(new BigDecimal("1.000"));
        assertThat(halfAndHalf.get(sauce.getId())).isEqualTo(new BigDecimal("0.040"));
        assertThat(halfAndHalf.get(oregano.getId())).isEqualTo(new BigDecimal("0.003"));
        assertThat(halfAndHalf.get(chocolate.getId())).isEqualTo(new BigDecimal("0.075"));

        // 5) Pausa manual oculta o item do cardápio público da loja
        assertThat(productService.findPublicMenuByStoreCode(store.getCode())).hasSize(2);
        productService.updateAvailability(pool.getId(), chocoPizza.getProduct().getId(), false);
        assertThat(productService.findPublicMenuByStoreCode(store.getCode()))
                .extracting(Product::getId)
                .containsExactly(margherita.getProduct().getId());

        // 6) Travas contra Soft Delete acidental de insumo em uso e de base em uso
        assertThatThrownBy(() -> stockItemService.deactivate(pool.getId(), box.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("base estrutural ativa");

        assertThatThrownBy(() -> stockItemService.deactivate(pool.getId(), sauce.getId()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("ficha técnica");

        assertThatThrownBy(() -> productBaseService.deactivate(pool.getId(), pizzaGBase.getBase().getId()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("produtos ativos vinculados");
    }

    @Test
    @DisplayName("Deve impedir estado corrompido (produto ativo apontando para insumo inativo) sob corrida real entre StockItemService.deactivate e ProductService.create")
    void shouldNeverLeaveActiveProductReferencingInactiveStockItemUnderConcurrentRace() throws InterruptedException {
        int rounds = 5;
        int productThreadsPerRound = 4;

        for (int round = 0; round < rounds; round++) {
            String suffix = UUID.randomUUID().toString().substring(0, 8);
            StockPool pool = stockPoolService.create("Pool Corrida S3 " + round + " " + suffix, null);
            createdPoolIds.add(pool.getId());

            StockItem ingredient = stockItemService.create(
                    pool.getId(), "Insumo Corrida " + round, "INS-RACE-" + suffix,
                    StockUnitOfMeasure.KG, new BigDecimal("1.000"), new BigDecimal("1.000")
            );

            int totalThreads = productThreadsPerRound + 1;
            CountDownLatch readyLatch = new CountDownLatch(totalThreads);
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch doneLatch = new CountDownLatch(totalThreads);

            AtomicInteger deactivateSucceeded = new AtomicInteger();
            AtomicInteger deactivateBlocked = new AtomicInteger();
            AtomicInteger productsCreated = new AtomicInteger();
            AtomicInteger productsRejected = new AtomicInteger();
            AtomicInteger unexpectedErrors = new AtomicInteger();

            ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
            try {
                // Thread 0 tenta desativar o StockItem
                executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        startLatch.await();
                        stockItemService.deactivate(pool.getId(), ingredient.getId());
                        deactivateSucceeded.incrementAndGet();
                    } catch (BusinessRuleException ex) {
                        deactivateBlocked.incrementAndGet();
                    } catch (Throwable ex) {
                        unexpectedErrors.incrementAndGet();
                    } finally {
                        doneLatch.countDown();
                    }
                });

                // Threads 1..4 tentam cadastrar produtos usando esse mesmo StockItem no mesmo microssegundo
                for (int i = 0; i < productThreadsPerRound; i++) {
                    final int idx = i;
                    executor.submit(() -> {
                        readyLatch.countDown();
                        try {
                            startLatch.await();
                            productService.create(
                                    pool.getId(),
                                    null,
                                    "Produto Corrida " + idx,
                                    "PROD-RACE-" + idx + "-" + suffix,
                                    ProductCategory.SIDE,
                                    null,
                                    null,
                                    new BigDecimal("19.90"),
                                    false,
                                    List.of(RecipeIngredientInput.builder()
                                            .stockItemId(ingredient.getId())
                                            .quantity(new BigDecimal("0.200"))
                                            .build())
                            );
                            productsCreated.incrementAndGet();
                        } catch (ResourceNotFoundException ex) {
                            productsRejected.incrementAndGet();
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

            Boolean itemIsActive = jdbcTemplate.queryForObject(
                    "SELECT active FROM stock_items WHERE id = ?", Boolean.class, ingredient.getId()
            );
            Integer activeProductsUsingItem = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM product_recipe_items pri " +
                            "JOIN products p ON p.id = pri.product_id " +
                            "WHERE pri.stock_item_id = ? AND p.active = TRUE",
                    Integer.class,
                    ingredient.getId()
            );

            // Invariante absoluta: jamais existe produto ativo apontando para insumo inativo
            if (Boolean.FALSE.equals(itemIsActive)) {
                assertThat(deactivateSucceeded.get()).isEqualTo(1);
                assertThat(activeProductsUsingItem).isZero();
                assertThat(productsCreated.get()).isZero();
                assertThat(productsRejected.get()).isEqualTo(productThreadsPerRound);
            } else {
                assertThat(deactivateBlocked.get()).isEqualTo(1);
                assertThat(activeProductsUsingItem).isEqualTo(productThreadsPerRound);
                assertThat(productsCreated.get()).isEqualTo(productThreadsPerRound);
                assertThat(productsRejected.get()).isZero();
            }
        }
    }

    @Test
    @DisplayName("Deve manter soma exata sem Lost Update sob 12 entradas concorrentes por embalagem (padrão e avulsa) no PostgreSQL real")
    void shouldPreventLostUpdatesUnderConcurrentPackagingRestocks() throws InterruptedException {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User admin = userService.register("Comprador Concorrente", "pkg-" + suffix + "@rmtekton.com", "SenhaForte2026");
        createdUserIds.add(admin.getId());

        StockPool pool = stockPoolService.create("Pool Embalagem " + suffix, null);
        createdPoolIds.add(pool.getId());

        StockItem sauce = stockItemService.create(
                pool.getId(), "Molho Concorrente", "MOL-CONC-" + suffix,
                StockUnitOfMeasure.L, new BigDecimal("2.700"), new BigDecimal("0.900")
        );

        // 6 threads padrão (2 sachês x 0.900 L = 1.800 L cada -> 10.800 L)
        // 6 threads avulsas (1 galão x 5.000 L = 5.000 L cada -> 30.000 L)
        // Total esperado = 40.800 L exatos
        int totalThreads = 12;
        CountDownLatch readyLatch = new CountDownLatch(totalThreads);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(totalThreads);
        AtomicInteger unexpectedErrors = new AtomicInteger();

        ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
        try {
            for (int i = 0; i < totalThreads; i++) {
                final boolean isStandard = (i % 2 == 0);
                final int idx = i;
                executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        startLatch.await();
                        if (isStandard) {
                            stockMovementService.registerMovement(
                                    pool.getId(), sauce.getId(), null, admin.getId(),
                                    StockMovementType.RESTOCK, null, 2, null, "Lote padrão #" + idx
                            );
                        } else {
                            stockMovementService.registerMovement(
                                    pool.getId(), sauce.getId(), null, admin.getId(),
                                    StockMovementType.RESTOCK, null, 1, new BigDecimal("5.000"), "Galão avulso #" + idx
                            );
                        }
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

        StockItem refreshed = stockItemService.findActiveByIdAndPool(pool.getId(), sauce.getId());
        List<StockMovement> history = stockMovementService.findItemHistory(pool.getId(), sauce.getId());
        BigDecimal ledgerSum = history.stream()
                .map(StockMovement::getQuantityDelta)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(history).hasSize(12);
        assertThat(refreshed.getCurrentQuantity()).isEqualByComparingTo("40.800");
        assertThat(ledgerSum).isEqualByComparingTo("40.800");
        assertThat(refreshed.getPackageQuantity()).isEqualByComparingTo("0.900");
    }
}