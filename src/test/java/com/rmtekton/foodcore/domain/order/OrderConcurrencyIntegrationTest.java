package com.rmtekton.foodcore.domain.order;

import com.rmtekton.foodcore.domain.catalog.ProductBaseDetails;
import com.rmtekton.foodcore.domain.catalog.ProductBaseService;
import com.rmtekton.foodcore.domain.catalog.ProductCategory;
import com.rmtekton.foodcore.domain.catalog.ProductDetails;
import com.rmtekton.foodcore.domain.catalog.ProductService;
import com.rmtekton.foodcore.domain.catalog.RecipeIngredientInput;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemRepository;
import com.rmtekton.foodcore.domain.stock.StockItemService;
import com.rmtekton.foodcore.domain.stock.StockMovement;
import com.rmtekton.foodcore.domain.stock.StockMovementRepository;
import com.rmtekton.foodcore.domain.stock.StockMovementService;
import com.rmtekton.foodcore.domain.stock.StockMovementType;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolService;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.domain.store.StoreService;
import com.rmtekton.foodcore.domain.user.User;
import com.rmtekton.foodcore.domain.user.UserService;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "app.payment-webhook.token=concurrency-webhook-secret-2026")
@RequiredArgsConstructor
class OrderConcurrencyIntegrationTest {

    private static final String WEBHOOK_TOKEN = "concurrency-webhook-secret-2026";

    private final UserService userService;
    private final StockPoolService stockPoolService;
    private final StoreService storeService;
    private final StockItemService stockItemService;
    private final StockItemRepository stockItemRepository;
    private final StockMovementService stockMovementService;
    private final StockMovementRepository stockMovementRepository;
    private final ProductBaseService productBaseService;
    private final ProductService productService;
    private final OrderService orderService;
    private final PaymentWebhookService paymentWebhookService;
    private final OrderPaymentRepository orderPaymentRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final JdbcTemplate jdbcTemplate;

    private final List<UUID> createdPoolIds = new ArrayList<>();
    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (UUID poolId : createdPoolIds) {
            jdbcTemplate.update("DELETE FROM stock_movements WHERE stock_pool_id = ?", poolId);
            jdbcTemplate.update("DELETE FROM order_status_history WHERE order_id IN (SELECT id FROM orders WHERE stock_pool_id = ?)", poolId);
            jdbcTemplate.update("DELETE FROM order_payments WHERE order_id IN (SELECT id FROM orders WHERE stock_pool_id = ?)", poolId);
            jdbcTemplate.update("DELETE FROM order_items WHERE order_id IN (SELECT id FROM orders WHERE stock_pool_id = ?)", poolId);
            jdbcTemplate.update("DELETE FROM orders WHERE stock_pool_id = ?", poolId);
            jdbcTemplate.update("DELETE FROM product_crust_pause_reasons WHERE product_crust_id IN (SELECT id FROM product_crusts WHERE stock_pool_id = ?)", poolId);
            jdbcTemplate.update("DELETE FROM product_crust_recipe_items WHERE product_crust_id IN (SELECT id FROM product_crusts WHERE stock_pool_id = ?)", poolId);
            jdbcTemplate.update("DELETE FROM product_crusts WHERE stock_pool_id = ?", poolId);
            jdbcTemplate.update("DELETE FROM product_pause_reasons WHERE product_id IN (SELECT id FROM products WHERE stock_pool_id = ?)", poolId);
            jdbcTemplate.update("DELETE FROM product_recipe_items WHERE product_id IN (SELECT id FROM products WHERE stock_pool_id = ?)", poolId);
            jdbcTemplate.update("DELETE FROM products WHERE stock_pool_id = ?", poolId);
            jdbcTemplate.update("DELETE FROM product_base_items WHERE product_base_id IN (SELECT id FROM product_bases WHERE stock_pool_id = ?)", poolId);
            jdbcTemplate.update("DELETE FROM product_bases WHERE stock_pool_id = ?", poolId);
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
    @DisplayName("Deve garantir idempotência sob 10 requisições simultâneas com a mesma Idempotency-Key criando exatamente 1 pedido")
    void shouldGuaranteeStrictIdempotencyUnder10ConcurrentCheckouts() throws InterruptedException {
        Fixture fixture = createFixture();
        String sharedIdempotencyKey = "idem-race-" + UUID.randomUUID();

        int threads = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);

        AtomicInteger createdCount = new AtomicInteger();
        AtomicInteger idempotentReturnCount = new AtomicInteger();
        AtomicInteger errorCount = new AtomicInteger();
        Set<UUID> returnedOrderIds = ConcurrentHashMap.newKeySet();

        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    OrderCreationResult result = orderService.createOrder(CreateOrderCommand.builder()
                            .storeCode(fixture.store().getCode())
                            .channel(OrderChannel.CASA)
                            .orderType(OrderType.COMMERCIAL)
                            .fulfillmentType(FulfillmentType.DELIVERY)
                            .publicCheckout(true)
                            .idempotencyKey(sharedIdempotencyKey)
                            .customerName("Cliente Concorrente")
                            .customerPhone("81999991234")
                            .deliveryAddress("Av. Bernardo Vieira de Melo, 100")
                            .deliveryNeighborhood("Piedade")
                            .deliveryFee(new BigDecimal("8.00"))
                            .items(List.of(OrderItemInput.builder()
                                    .primaryProductId(fixture.pizza().getId())
                                    .quantity(1)
                                    .build()))
                            .payments(List.of(OrderPaymentInput.builder()
                                    .paymentMethod(PaymentMethod.PIX)
                                    .amount(new BigDecimal("57.90"))
                                    .build()))
                            .build());

                    returnedOrderIds.add(result.getDetails().getOrder().getId());
                    if (result.isCreated()) {
                        createdCount.incrementAndGet();
                    } else {
                        idempotentReturnCount.incrementAndGet();
                    }
                } catch (Exception ex) {
                    errorCount.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(errorCount.get()).isZero();
        assertThat(createdCount.get()).isEqualTo(1);
        assertThat(idempotentReturnCount.get()).isEqualTo(threads - 1);
        assertThat(returnedOrderIds).hasSize(1);

        Integer dbCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM orders WHERE store_id = ? AND idempotency_key = ?",
                Integer.class,
                fixture.store().getId(),
                sharedIdempotencyKey
        );
        assertThat(dbCount).isEqualTo(1);
    }

    @Test
    @DisplayName("Deve eliminar Lost Updates e duplicidade de baixa ao despachar 10 pedidos simultâneos + tentativas duplicadas sobre o mesmo pedido")
    void shouldPreventLostUpdatesAndDuplicateStockDeductionsUnderConcurrentDispatches() throws InterruptedException {
        Fixture fixture = createFixture();
        // Saldo inicial: 5.000 KG mussarela e 20.000 UNIT caixa
        // Cada pizza consome 0.300 KG mussarela e 1.000 UNIT caixa
        // 10 pedidos x 1 pizza = -3.000 KG mussarela (saldo final 2.000 KG) e -10.000 UNIT caixa (saldo final 10.000 UNIT)

        int distinctOrders = 10;
        List<UUID> orderIds = new ArrayList<>();
        for (int i = 0; i < distinctOrders; i++) {
            OrderCreationResult created = orderService.createOrder(CreateOrderCommand.builder()
                    .storeId(fixture.store().getId())
                    .channel(OrderChannel.CASA)
                    .orderType(OrderType.COMMERCIAL)
                    .fulfillmentType(FulfillmentType.DELIVERY)
                    .publicCheckout(false)
                    .idempotencyKey("dispatch-order-" + i + "-" + UUID.randomUUID())
                    .customerName("Cliente " + i)
                    .customerPhone("8198888000" + i)
                    .deliveryAddress("Rua Teste, " + i)
                    .deliveryNeighborhood("Candeias")
                    .deliveryFee(new BigDecimal("7.00"))
                    .createdByUserId(fixture.operator().getId())
                    .items(List.of(OrderItemInput.builder()
                            .primaryProductId(fixture.pizza().getId())
                            .quantity(1)
                            .build()))
                    .payments(List.of(OrderPaymentInput.builder()
                            .paymentMethod(PaymentMethod.PIX)
                            .amount(new BigDecimal("56.90"))
                            .build()))
                    .build());

            UUID orderId = created.getDetails().getOrder().getId();
            orderService.transitionStatus(orderId, OrderStatus.PREPARING, null, null, null, fixture.operator().getId());
            orderIds.add(orderId);
        }

        // 10 threads despachando os 10 pedidos distintos + 4 threads colidindo no mesmo 1º pedido (routePosition=1)
        int duplicateAttemptsOnFirst = 4;
        int totalThreads = distinctOrders + duplicateAttemptsOnFirst;
        ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(totalThreads);
        AtomicInteger errorCount = new AtomicInteger();

        for (int i = 0; i < totalThreads; i++) {
            final UUID targetOrderId = (i < distinctOrders) ? orderIds.get(i) : orderIds.get(0);
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    orderService.transitionStatus(
                            targetOrderId,
                            OrderStatus.OUT_FOR_DELIVERY,
                            1,
                            null,
                            null,
                            fixture.operator().getId()
                    );
                } catch (Exception ex) {
                    errorCount.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(errorCount.get()).isZero();

        StockItem refreshedCheese = stockItemRepository
                .findByIdAndStockPoolIdAndActiveTrue(fixture.cheese().getId(), fixture.pool().getId())
                .orElseThrow();
        StockItem refreshedBox = stockItemRepository
                .findByIdAndStockPoolIdAndActiveTrue(fixture.box().getId(), fixture.pool().getId())
                .orElseThrow();

        assertThat(refreshedCheese.getCurrentQuantity()).isEqualByComparingTo(new BigDecimal("2.000"));
        assertThat(refreshedBox.getCurrentQuantity()).isEqualByComparingTo(new BigDecimal("10.000"));

        // O 1º pedido (que sofreu 5 chamadas simultâneas de despacho) só pode ter exatamente 2 linhas no extrato (1 por insumo)
        List<StockMovement> firstOrderMovements = stockMovementRepository.findAllByOrderIdOrderByCreatedAtAsc(orderIds.get(0));
        assertThat(firstOrderMovements).hasSize(2);
        assertThat(firstOrderMovements).allSatisfy(m ->
                assertThat(m.getMovementType()).isEqualTo(StockMovementType.SALE_DEDUCTION)
        );
    }

    @Test
    @DisplayName("Deve processar exatamente 1 vez e responder idempotentemente sob 8 webhooks duplicados simultâneos do Asaas")
    void shouldProcessOnlinePaymentWebhookExactlyOnceUnder8ConcurrentRetries() throws InterruptedException {
        Fixture fixture = createFixture();
        String externalPaymentId = "pay_asaas_race_" + UUID.randomUUID();

        OrderCreationResult created = orderService.createOrder(CreateOrderCommand.builder()
                .storeCode(fixture.store().getCode())
                .channel(OrderChannel.CASA)
                .orderType(OrderType.COMMERCIAL)
                .fulfillmentType(FulfillmentType.PICKUP)
                .publicCheckout(true)
                .idempotencyKey("online-race-" + UUID.randomUUID())
                .onlinePayment(true)
                .paymentGateway("ASAAS")
                .externalPaymentId(externalPaymentId)
                .customerName("Cliente PIX Online")
                .customerPhone("81977771234")
                .items(List.of(OrderItemInput.builder()
                        .primaryProductId(fixture.pizza().getId())
                        .quantity(1)
                        .build()))
                .payments(List.of(OrderPaymentInput.builder()
                        .paymentMethod(PaymentMethod.PIX)
                        .amount(new BigDecimal("49.90"))
                        .build()))
                .build());

        UUID orderId = created.getDetails().getOrder().getId();
        assertThat(created.getDetails().getOrder().getStatus()).isEqualTo(OrderStatus.AWAITING_PAYMENT);

        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);

        AtomicInteger newlyProcessedCount = new AtomicInteger();
        AtomicInteger alreadyProcessedCount = new AtomicInteger();
        AtomicInteger errorCount = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    PaymentWebhookResult result = paymentWebhookService.processPaymentConfirmation(
                            "asaas",
                            WEBHOOK_TOKEN,
                            null,
                            externalPaymentId
                    );
                    if (result.isAlreadyProcessed()) {
                        alreadyProcessedCount.incrementAndGet();
                    } else {
                        newlyProcessedCount.incrementAndGet();
                    }
                } catch (Exception ex) {
                    errorCount.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(errorCount.get()).isZero();
        assertThat(newlyProcessedCount.get()).isEqualTo(1);
        assertThat(alreadyProcessedCount.get()).isEqualTo(threads - 1);

        OrderDetails refreshed = orderService.findById(orderId);
        assertThat(refreshed.getOrder().getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(refreshed.getOrder().getPaymentStatus()).isEqualTo(PaymentStatus.PAID);

        long confirmedPayments = orderPaymentRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(orderId).stream()
                .filter(p -> p.getPaymentPhase() == PaymentPhase.CONFIRMED)
                .count();
        assertThat(confirmedPayments).isEqualTo(1L);

        long confirmedHistoryEntries = orderStatusHistoryRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(orderId).stream()
                .filter(h -> h.getStatus() == OrderStatus.CONFIRMED)
                .count();
        assertThat(confirmedHistoryEntries).isEqualTo(1L);
    }

    private Fixture createFixture() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User operator = userService.register("Operador Conc " + suffix, "conc-order-" + suffix + "@rmtekton.com", "SenhaForte2026");
        createdUserIds.add(operator.getId());

        StockPool pool = stockPoolService.create("Pool Conc Orders " + suffix, "Concorrência Slice 4A");
        createdPoolIds.add(pool.getId());

        Store store = storeService.create("Bella Conc " + suffix, "BELLA-C-" + suffix, pool.getId(), "https://www.ifood.com.br/delivery/bella");

        StockItem cheese = stockItemService.create(pool.getId(), "Mussarela Conc", "MUSS-C-" + suffix, StockUnitOfMeasure.KG, new BigDecimal("1.000"), null);
        StockItem box = stockItemService.create(pool.getId(), "Caixa G Conc", "CX-C-" + suffix, StockUnitOfMeasure.UNIT, new BigDecimal("5.000"), null);

        stockMovementService.registerMovement(pool.getId(), cheese.getId(), null, operator.getId(), StockMovementType.RESTOCK, new BigDecimal("5.000"), "Carga inicial");
        stockMovementService.registerMovement(pool.getId(), box.getId(), null, operator.getId(), StockMovementType.RESTOCK, new BigDecimal("20.000"), "Carga inicial");

        ProductBaseDetails base = productBaseService.create(
                pool.getId(),
                "Pizza G Conc",
                "PIZ-G-" + suffix,
                true,
                List.of(RecipeIngredientInput.builder().stockItemId(box.getId()).quantity(new BigDecimal("1.000")).build())
        );

        ProductDetails pizza = productService.create(
                pool.getId(),
                base.getBase().getId(),
                "Calabresa Conc",
                "CAL-C-" + suffix,
                ProductCategory.SAVORY_PIZZA,
                "Calabresa com mussarela",
                null,
                new BigDecimal("49.90"),
                true,
                false,
                List.of(RecipeIngredientInput.builder().stockItemId(cheese.getId()).quantity(new BigDecimal("0.300")).build())
        );

        return new Fixture(operator, pool, store, cheese, box, pizza.getProduct());
    }

    private record Fixture(
            User operator,
            StockPool pool,
            Store store,
            StockItem cheese,
            StockItem box,
            com.rmtekton.foodcore.domain.catalog.Product pizza
    ) {
    }
}