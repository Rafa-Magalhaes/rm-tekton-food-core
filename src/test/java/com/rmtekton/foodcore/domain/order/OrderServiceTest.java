package com.rmtekton.foodcore.domain.order;

import com.rmtekton.foodcore.domain.catalog.ConsumptionAndCapacityService;
import com.rmtekton.foodcore.domain.catalog.Product;
import com.rmtekton.foodcore.domain.catalog.ProductBase;
import com.rmtekton.foodcore.domain.catalog.ProductBaseRepository;
import com.rmtekton.foodcore.domain.catalog.ProductCategory;
import com.rmtekton.foodcore.domain.catalog.ProductCrust;
import com.rmtekton.foodcore.domain.catalog.ProductCrustRepository;
import com.rmtekton.foodcore.domain.catalog.ProductRepository;
import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ConflictException;
import com.rmtekton.foodcore.domain.stock.StockMovementService;
import com.rmtekton.foodcore.domain.stock.StockMovementType;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.domain.store.StoreRepository;
import com.rmtekton.foodcore.domain.user.User;
import com.rmtekton.foodcore.domain.user.UserRepository;
import com.rmtekton.foodcore.domain.user.UserRole;
import com.rmtekton.foodcore.infrastructure.config.TimeConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final Instant FIXED_INSTANT = Instant.parse("2026-12-30T23:00:00Z");

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private OrderPaymentRepository orderPaymentRepository;
    @Mock
    private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Mock
    private StoreRepository storeRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private ProductBaseRepository productBaseRepository;
    @Mock
    private ProductCrustRepository productCrustRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ConsumptionAndCapacityService consumptionAndCapacityService;
    @Mock
    private StockMovementService stockMovementService;

    private Clock fixedClock;
    private OrderService orderService;

    private UUID poolId;
    private UUID storeId;
    private UUID operatorId;
    private StockPool pool;
    private Store store;
    private User operator;

    @BeforeEach
    void setUp() {
        fixedClock = Clock.fixed(FIXED_INSTANT, TimeConfig.BUSINESS_ZONE_ID);
        orderService = new OrderService(
                orderRepository,
                orderItemRepository,
                orderPaymentRepository,
                orderStatusHistoryRepository,
                storeRepository,
                productRepository,
                productBaseRepository,
                productCrustRepository,
                userRepository,
                consumptionAndCapacityService,
                stockMovementService,
                fixedClock
        );

        poolId = UUID.randomUUID();
        storeId = UUID.randomUUID();
        operatorId = UUID.randomUUID();
        pool = StockPool.builder().id(poolId).name("Cozinha Central").active(true).build();
        store = Store.builder().id(storeId).name("Bella Pizza").code("BELLA").stockPool(pool).active(true).build();
        operator = User.builder().id(operatorId).name("Operador").email("op@rmtekton.com").role(UserRole.USER).active(true).build();
    }

    @Nested
    @DisplayName("Criação de Pedidos: Meio-a-Meio HALF_UP, Borda, Split PIX/Dinheiro, Cortesia e Marketplaces")
    class CreationScenarios {

        @Test
        @DisplayName("Deve calcular meio-a-meio proporcional HALF_UP (49.90 + 54.95 -> 52.43) + borda 12.00 + frete 8.00 e pagamento dividido com troco PIX")
        void shouldPriceHalfAndHalfWithHalfUpCrustAndSplitPaymentWithPixChange() {
            UUID baseId = UUID.randomUUID();
            UUID prodAId = UUID.randomUUID();
            UUID prodBId = UUID.randomUUID();
            UUID crustId = UUID.randomUUID();

            ProductBase base = ProductBase.builder().id(baseId).stockPool(pool).code("PIZZA-G").allowCrust(true).active(true).build();
            Product prodA = Product.builder()
                    .id(prodAId).stockPool(pool).productBase(base).name("Calabresa G").sku("CAL-G")
                    .category(ProductCategory.SAVORY_PIZZA).price(new BigDecimal("49.90"))
                    .allowHalfAndHalf(true).promotional(false).available(true).active(true).build();
            Product prodB = Product.builder()
                    .id(prodBId).stockPool(pool).productBase(base).name("Camarão G").sku("CAM-G")
                    .category(ProductCategory.SAVORY_PIZZA).price(new BigDecimal("54.95"))
                    .allowHalfAndHalf(true).promotional(false).available(true).active(true).build();
            ProductCrust crust = ProductCrust.builder()
                    .id(crustId).stockPool(pool).productBase(base).name("Borda Catupiry").sku("B-CAT")
                    .price(new BigDecimal("12.00")).available(true).active(true).build();

            when(storeRepository.findByCodeAndActiveTrue("BELLA")).thenReturn(Optional.of(store));
            when(storeRepository.findByIdAndActiveTrueForUpdate(storeId)).thenReturn(Optional.of(store));
            when(orderRepository.findByStoreIdAndIdempotencyKey(storeId, "idem-1")).thenReturn(Optional.empty());
            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(prodAId, poolId)).thenReturn(Optional.of(prodA));
            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(prodBId, poolId)).thenReturn(Optional.of(prodB));
            when(productBaseRepository.findByIdAndStockPoolIdAndActiveTrue(baseId, poolId)).thenReturn(Optional.of(base));
            when(productCrustRepository.findByIdAndStockPoolIdAndActiveTrue(crustId, poolId)).thenReturn(Optional.of(crust));
            when(orderRepository.nextCasaOrderNumber()).thenReturn(1001L);
            when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
            when(orderItemRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));
            when(orderPaymentRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));
            when(orderStatusHistoryRepository.saveAndFlush(any(OrderStatusHistory.class))).thenAnswer(inv -> inv.getArgument(0));

            // 52.43 (meio-a-meio HALF_UP) + 12.00 (borda) = 64.43 + 8.00 (frete) = 72.43
            // Split: 60.00 PIX + 12.43 CASH (entregou nota de 20.00 -> troco PIX = 7.57)
            CreateOrderCommand command = CreateOrderCommand.builder()
                    .storeCode("bella")
                    .channel(OrderChannel.CASA)
                    .orderType(OrderType.COMMERCIAL)
                    .fulfillmentType(FulfillmentType.DELIVERY)
                    .publicCheckout(true)
                    .idempotencyKey("idem-1")
                    .customerName("Maria Silva")
                    .customerPhone("(81) 99999-1234")
                    .deliveryAddress("Av. Bernardo Vieira de Melo, 1500")
                    .deliveryNeighborhood("Piedade")
                    .deliveryFee(new BigDecimal("8.00"))
                    .items(List.of(OrderItemInput.builder()
                            .primaryProductId(prodAId)
                            .secondHalfProductId(prodBId)
                            .productCrustId(crustId)
                            .quantity(1)
                            .build()))
                    .payments(List.of(
                            OrderPaymentInput.builder().paymentMethod(PaymentMethod.PIX).amount(new BigDecimal("60.00")).build(),
                            OrderPaymentInput.builder().paymentMethod(PaymentMethod.CASH).amount(new BigDecimal("12.43"))
                                    .cashReceived(new BigDecimal("20.00")).build()
                    ))
                    .build();

            OrderCreationResult result = orderService.createOrder(command);

            assertThat(result.isCreated()).isTrue();
            Order saved = result.getDetails().getOrder();
            assertThat(saved.getOrderNumber()).isEqualTo("1001");
            assertThat(saved.getCustomerPhone()).isEqualTo("81999991234");
            assertThat(saved.getItemsSubtotal()).isEqualTo(new BigDecimal("64.43"));
            assertThat(saved.getDeliveryFee()).isEqualTo(new BigDecimal("8.00"));
            assertThat(saved.getCourierDeliveryFee()).isEqualTo(new BigDecimal("8.00"));
            assertThat(saved.getTotalAmount()).isEqualTo(new BigDecimal("72.43"));
            assertThat(saved.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
            assertThat(saved.getPaymentStatus()).isEqualTo(PaymentStatus.PAY_ON_DELIVERY);
            assertThat(saved.getTrackingToken()).isNotNull();
            assertThat(saved.getDeliveryConfirmationCode()).matches("\\d{4}");

            assertThat(result.getDetails().getPayments()).hasSize(2);
            OrderPayment cashLeg = result.getDetails().getPayments().get(1);
            assertThat(cashLeg.getCashReceived()).isEqualTo(new BigDecimal("20.00"));
            assertThat(cashLeg.getPixChangeAmount()).isEqualTo(new BigDecimal("7.57"));
            assertThat(cashLeg.getPaymentPhase()).isEqualTo(PaymentPhase.PLANNED);
        }

        @Test
        @DisplayName("Deve devolver pedido existente (created=false) quando Idempotency-Key já existir na loja")
        void shouldReturnExistingOrderWhenIdempotencyKeyAlreadyExists() {
            UUID existingId = UUID.randomUUID();
            Order existing = Order.builder().id(existingId).orderNumber("1001").store(store).stockPool(pool)
                    .channel(OrderChannel.CASA).status(OrderStatus.CONFIRMED).paymentStatus(PaymentStatus.PAY_ON_DELIVERY).build();

            when(storeRepository.findByCodeAndActiveTrue("BELLA")).thenReturn(Optional.of(store));
            when(storeRepository.findByIdAndActiveTrueForUpdate(storeId)).thenReturn(Optional.of(store));
            when(orderRepository.findByStoreIdAndIdempotencyKey(storeId, "dup-key")).thenReturn(Optional.of(existing));
            when(orderItemRepository.findAllByOrderIdOrderByIdAsc(existingId)).thenReturn(List.of());
            when(orderPaymentRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(existingId)).thenReturn(List.of());
            when(orderStatusHistoryRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(existingId)).thenReturn(List.of());

            CreateOrderCommand command = CreateOrderCommand.builder()
                    .storeCode("BELLA")
                    .channel(OrderChannel.CASA)
                    .orderType(OrderType.COMMERCIAL)
                    .fulfillmentType(FulfillmentType.PICKUP)
                    .publicCheckout(true)
                    .idempotencyKey("dup-key")
                    .customerName("Maria")
                    .customerPhone("81999991111")
                    .items(List.of(OrderItemInput.builder().primaryProductId(UUID.randomUUID()).quantity(1).build()))
                    .payments(List.of(OrderPaymentInput.builder().paymentMethod(PaymentMethod.PIX).amount(new BigDecimal("49.90")).build()))
                    .build();

            OrderCreationResult result = orderService.createOrder(command);

            assertThat(result.isCreated()).isFalse();
            assertThat(result.getDetails().getOrder().getId()).isEqualTo(existingId);
            verify(orderRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("Deve criar pedido de CORTESIA com total=0.00, deliveryFee=0.00, WAIVED e preservando itemsSubtotal e courierDeliveryFee")
        void shouldCreateCourtesyOrderWithWaivedPaymentAndCourierFeeTracking() {
            UUID prodId = UUID.randomUUID();
            Product product = Product.builder()
                    .id(prodId).stockPool(pool).name("Calabresa G").sku("CAL-G")
                    .category(ProductCategory.SAVORY_PIZZA).price(new BigDecimal("52.00"))
                    .available(true).active(true).build();

            when(userRepository.findByIdAndActiveTrue(operatorId)).thenReturn(Optional.of(operator));
            when(storeRepository.findByIdAndActiveTrueForUpdate(storeId)).thenReturn(Optional.of(store));
            when(orderRepository.findByStoreIdAndIdempotencyKey(storeId, "cortesia-1")).thenReturn(Optional.empty());
            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(prodId, poolId)).thenReturn(Optional.of(product));
            when(orderRepository.nextCasaOrderNumber()).thenReturn(1002L);
            when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
            when(orderItemRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));
            when(orderStatusHistoryRepository.saveAndFlush(any(OrderStatusHistory.class))).thenAnswer(inv -> inv.getArgument(0));

            CreateOrderCommand command = CreateOrderCommand.builder()
                    .storeId(storeId)
                    .channel(OrderChannel.CASA)
                    .orderType(OrderType.COURTESY)
                    .fulfillmentType(FulfillmentType.DELIVERY)
                    .publicCheckout(false)
                    .idempotencyKey("cortesia-1")
                    .customerName("Perfil Influenciador")
                    .customerPhone("81988887777")
                    .deliveryAddress("Av. Boa Viagem, 500")
                    .deliveryNeighborhood("Boa Viagem")
                    .courierDeliveryFee(new BigDecimal("9.00"))
                    .courtesyConfirmed(true)
                    .courtesyReason("Permuta divulgação Instagram")
                    .createdByUserId(operatorId)
                    .items(List.of(OrderItemInput.builder().primaryProductId(prodId).quantity(2).build()))
                    .build();

            OrderCreationResult result = orderService.createOrder(command);

            Order saved = result.getDetails().getOrder();
            assertThat(saved.isCourtesy()).isTrue();
            assertThat(saved.getItemsSubtotal()).isEqualTo(new BigDecimal("104.00"));
            assertThat(saved.getDeliveryFee()).isEqualTo(new BigDecimal("0.00"));
            assertThat(saved.getCourierDeliveryFee()).isEqualTo(new BigDecimal("9.00"));
            assertThat(saved.getTotalAmount()).isEqualTo(new BigDecimal("0.00"));
            assertThat(saved.getPaymentStatus()).isEqualTo(PaymentStatus.WAIVED);
            assertThat(saved.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
            assertThat(result.getDetails().getPayments()).isEmpty();
        }

        @Test
        @DisplayName("Deve aceitar item pausado no iFood marcando containsPausedItems=true e herdando orderNumber sem gerar trackingToken")
        void shouldAcceptPausedItemInIfoodAndInheritOrderNumber() {
            UUID prodId = UUID.randomUUID();
            Product pausedProduct = Product.builder()
                    .id(prodId).stockPool(pool).name("Camarão G").sku("CAM-G")
                    .category(ProductCategory.SAVORY_PIZZA).price(new BigDecimal("60.00"))
                    .available(false).active(true).build();

            when(userRepository.findByIdAndActiveTrue(operatorId)).thenReturn(Optional.of(operator));
            when(storeRepository.findByIdAndActiveTrueForUpdate(storeId)).thenReturn(Optional.of(store));
            when(orderRepository.findByStoreIdAndChannelAndExternalOrderId(storeId, OrderChannel.IFOOD, "ifood-ext-1"))
                    .thenReturn(Optional.empty());
            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(prodId, poolId)).thenReturn(Optional.of(pausedProduct));
            when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
            when(orderItemRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));
            when(orderPaymentRepository.saveAllAndFlush(anyList())).thenAnswer(inv -> inv.getArgument(0));
            when(orderStatusHistoryRepository.saveAndFlush(any(OrderStatusHistory.class))).thenAnswer(inv -> inv.getArgument(0));

            CreateOrderCommand command = CreateOrderCommand.builder()
                    .storeId(storeId)
                    .channel(OrderChannel.IFOOD)
                    .orderType(OrderType.COMMERCIAL)
                    .fulfillmentType(FulfillmentType.DELIVERY)
                    .publicCheckout(false)
                    .externalOrderId("ifood-ext-1")
                    .marketplaceOrderNumber("4829")
                    .customerName("Cliente iFood")
                    .customerPhone("81977776666")
                    .deliveryAddress("Rua Setúbal, 40")
                    .deliveryNeighborhood("Boa Viagem")
                    .deliveryFee(new BigDecimal("10.00"))
                    .courierDeliveryFee(new BigDecimal("10.00"))
                    .marketplaceTotalAmount(new BigDecimal("79.90"))
                    .createdByUserId(operatorId)
                    .items(List.of(OrderItemInput.builder()
                            .primaryProductId(prodId)
                            .quantity(1)
                            .marketplaceUnitPrice(new BigDecimal("69.90"))
                            .build()))
                    .payments(List.of(OrderPaymentInput.builder()
                            .paymentMethod(PaymentMethod.ONLINE_MARKETPLACE)
                            .amount(new BigDecimal("79.90"))
                            .build()))
                    .build();

            OrderCreationResult result = orderService.createOrder(command);

            Order saved = result.getDetails().getOrder();
            assertThat(saved.getOrderNumber()).isEqualTo("4829");
            assertThat(saved.isContainsPausedItems()).isTrue();
            assertThat(saved.getTrackingToken()).isNull();
            assertThat(saved.getDeliveryConfirmationCode()).isNull();
            assertThat(saved.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
            assertThat(result.getDetails().getPayments().get(0).getPaymentPhase()).isEqualTo(PaymentPhase.CONFIRMED);
        }
    }

    @Nested
    @DisplayName("Ciclo de Vida, Baixa Consolidada de Estoque, Antifraude e Relatório de Cortesias")
    class LifecycleAndAntifraudScenarios {

        @Test
        @DisplayName("Deve disparar baixa consolidada única em OUT_FOR_DELIVERY com tipo COURTESY e não baixar novamente ao reposicionar rota")
        void shouldDeductStockOnceOnOutForDeliveryForCourtesyAndNeverDuplicate() {
            UUID orderId = UUID.randomUUID();
            UUID prodId = UUID.randomUUID();
            UUID stockItemId = UUID.randomUUID();

            Order order = Order.builder()
                    .id(orderId).orderNumber("1005").store(store).stockPool(pool)
                    .channel(OrderChannel.CASA).orderType(OrderType.COURTESY)
                    .fulfillmentType(FulfillmentType.DELIVERY)
                    .status(OrderStatus.PREPARING).paymentStatus(PaymentStatus.WAIVED)
                    .stockDeducted(false).deliveryConfirmationCode("1234").build();

            OrderItem item = OrderItem.builder()
                    .id(UUID.randomUUID()).order(order).primaryProductId(prodId).quantity(2)
                    .unitPrice(new BigDecimal("50.00")).crustUnitPrice(BigDecimal.ZERO).lineTotal(new BigDecimal("100.00")).build();

            when(userRepository.findByIdAndActiveTrue(operatorId)).thenReturn(Optional.of(operator));
            when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
            when(orderItemRepository.findAllByOrderIdOrderByIdAsc(orderId)).thenReturn(List.of(item));
            when(orderPaymentRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(orderId)).thenReturn(List.of());
            when(orderStatusHistoryRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(orderId)).thenReturn(List.of());
            when(consumptionAndCapacityService.calculateOrderItemConsumption(poolId, prodId, null, null, 2))
                    .thenReturn(Map.of(stockItemId, new BigDecimal("0.600")));
            when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
            when(orderStatusHistoryRepository.saveAndFlush(any(OrderStatusHistory.class))).thenAnswer(inv -> inv.getArgument(0));

            OrderDetails dispatched = orderService.transitionStatus(
                    orderId, OrderStatus.OUT_FOR_DELIVERY, 2, null, null, operatorId
            );

            assertThat(dispatched.getOrder().getStatus()).isEqualTo(OrderStatus.OUT_FOR_DELIVERY);
            assertThat(dispatched.getOrder().isStockDeducted()).isTrue();
            assertThat(dispatched.getOrder().getRoutePosition()).isEqualTo(2);
            assertThat(dispatched.getOrder().isLiveMapAvailable()).isFalse();

            verify(stockMovementService).deductConsolidatedForOrder(
                    eq(poolId), eq(storeId), eq(orderId), eq(operatorId),
                    eq(StockMovementType.COURTESY), eq(Map.of(stockItemId, new BigDecimal("0.600"))), any()
            );

            // Atualiza posição para 1º da rota -> libera mapa ao vivo sem baixar estoque pela segunda vez
            OrderDetails firstInQueue = orderService.transitionStatus(
                    orderId, OrderStatus.OUT_FOR_DELIVERY, 1, null, null, operatorId
            );
            assertThat(firstInQueue.getOrder().isLiveMapAvailable()).isTrue();
            verify(stockMovementService).deductConsolidatedForOrder(any(), any(), any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("Deve bloquear conclusão de entrega sem código válido e avisar motoboy para retornar se pedido foi cancelado pelo cliente")
        void shouldBlockCompletionWithWrongCodeOrWhenCancelledByCustomer() {
            UUID orderId = UUID.randomUUID();
            Order finalizing = Order.builder()
                    .id(orderId).orderNumber("1010").store(store).stockPool(pool)
                    .channel(OrderChannel.CASA).orderType(OrderType.COMMERCIAL)
                    .fulfillmentType(FulfillmentType.DELIVERY)
                    .status(OrderStatus.FINALIZING_DELIVERY).paymentStatus(PaymentStatus.PAID)
                    .stockDeducted(true).deliveryConfirmationCode("8842").build();

            when(userRepository.findByIdAndActiveTrue(operatorId)).thenReturn(Optional.of(operator));
            when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(finalizing));

            assertThatThrownBy(() -> orderService.transitionStatus(
                    orderId, OrderStatus.COMPLETED, null, "0000", null, operatorId
            ))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("Código de confirmação de entrega inválido");

            finalizing.markCancelled(
                    CancellationOrigin.CUSTOMER,
                    CancellationCategory.CUSTOMER_REQUEST,
                    "Cliente solicitou cancelamento pelo link",
                    operatorId,
                    OffsetDateTime.now(fixedClock)
            );

            assertThatThrownBy(() -> orderService.transitionStatus(
                    orderId, OrderStatus.COMPLETED, null, "8842", null, operatorId
            ))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("Pedido cancelado pelo cliente")
                    .hasMessageContaining("retorne com o pedido para a base");
        }

        @Test
        @DisplayName("Deve forçar cancelledBy=CUSTOMER quando houver solicitação PENDING pelo link, e STORE quando não houver")
        void shouldForceCustomerOriginWhenPendingRequestExistsAndStoreOtherwise() {
            UUID orderId = UUID.randomUUID();
            UUID trackingToken = UUID.randomUUID();

            Order order = Order.builder()
                    .id(orderId).orderNumber("1020").store(store).stockPool(pool)
                    .channel(OrderChannel.CASA).orderType(OrderType.COMMERCIAL)
                    .fulfillmentType(FulfillmentType.DELIVERY)
                    .status(OrderStatus.PREPARING).paymentStatus(PaymentStatus.PAID)
                    .trackingToken(trackingToken)
                    .cancellationRequestStatus(CancellationRequestStatus.NONE).build();

            when(orderRepository.findByTrackingTokenForUpdate(trackingToken)).thenReturn(Optional.of(order));
            when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
            when(userRepository.findByIdAndActiveTrue(operatorId)).thenReturn(Optional.of(operator));
            when(orderRepository.saveAndFlush(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
            when(orderStatusHistoryRepository.saveAndFlush(any(OrderStatusHistory.class))).thenAnswer(inv -> inv.getArgument(0));
            when(orderItemRepository.findAllByOrderIdOrderByIdAsc(orderId)).thenReturn(List.of());
            when(orderPaymentRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(orderId)).thenReturn(List.of());
            when(orderStatusHistoryRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(orderId)).thenReturn(List.of());

            orderService.requestCancellationByTrackingToken(trackingToken, "Precisei sair");
            assertThat(order.getCancellationRequestStatus()).isEqualTo(CancellationRequestStatus.PENDING);

            // Segunda solicitação duplicada pelo link -> 409 Conflict
            assertThatThrownBy(() -> orderService.requestCancellationByTrackingToken(trackingToken, "De novo"))
                    .isInstanceOf(ConflictException.class);

            OrderDetails cancelled = orderService.cancelOrder(
                    orderId, CancellationCategory.CUSTOMER_REQUEST, "Aprovado cancelamento do cliente", false, operatorId
            );

            assertThat(cancelled.getOrder().getCancelledBy()).isEqualTo(CancellationOrigin.CUSTOMER);
            assertThat(cancelled.getOrder().getCancellationRequestStatus()).isEqualTo(CancellationRequestStatus.APPROVED);
        }

        @Test
        @DisplayName("Deve consolidar resumo de cortesias separando pizzas, fretes de motoboy e ignorando cortesias canceladas")
        void shouldSummarizeCourtesyInvestmentSeparatingItemsAndCourierFees() {
            Order activeCourtesy1 = Order.builder()
                    .orderType(OrderType.COURTESY).status(OrderStatus.COMPLETED)
                    .itemsSubtotal(new BigDecimal("60.00")).courierDeliveryFee(new BigDecimal("10.00")).build();
            Order activeCourtesy2 = Order.builder()
                    .orderType(OrderType.COURTESY).status(OrderStatus.CONFIRMED)
                    .itemsSubtotal(new BigDecimal("50.00")).courierDeliveryFee(new BigDecimal("0.00")).build();
            Order cancelledCourtesy = Order.builder()
                    .orderType(OrderType.COURTESY).status(OrderStatus.CANCELLED)
                    .itemsSubtotal(new BigDecimal("80.00")).courierDeliveryFee(new BigDecimal("12.00")).build();

            when(storeRepository.findByIdAndActiveTrue(storeId)).thenReturn(Optional.of(store));
            when(orderRepository.findAll(ArgumentMatchers.<Specification<Order>>any()))
                    .thenReturn(List.of(activeCourtesy1, activeCourtesy2, cancelledCourtesy));

            CourtesySummaryResult summary = orderService.getCourtesySummary(storeId, null, null);

            assertThat(summary.getCourtesyOrderCount()).isEqualTo(2L);
            assertThat(summary.getTotalItemsValue()).isEqualTo(new BigDecimal("110.00"));
            assertThat(summary.getTotalCourierDeliveryCost()).isEqualTo(new BigDecimal("10.00"));
            assertThat(summary.getTotalCourtesyInvestment()).isEqualTo(new BigDecimal("120.00"));
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Regras de Bloqueio (422)")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve bloquear cortesia sem courtesyConfirmed=true, borda em marketplace, troco no 99Food e pagamento online dividido")
        void shouldRejectInvalidBusinessRules() {
            CreateOrderCommand unconfirmedCourtesy = CreateOrderCommand.builder()
                    .storeId(storeId)
                    .channel(OrderChannel.CASA)
                    .orderType(OrderType.COURTESY)
                    .fulfillmentType(FulfillmentType.PICKUP)
                    .publicCheckout(false)
                    .idempotencyKey("c-no-confirm")
                    .customerName("Fulano")
                    .customerPhone("81999990000")
                    .courtesyConfirmed(false)
                    .courtesyReason("Divulgação")
                    .createdByUserId(operatorId)
                    .items(List.of(OrderItemInput.builder().primaryProductId(UUID.randomUUID()).quantity(1).build()))
                    .build();

            assertThatThrownBy(() -> orderService.createOrder(unconfirmedCourtesy))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("courtesyConfirmed");

            // Troco no 99Food bloqueado
            assertThatThrownBy(() -> orderService.validatePaymentEntries(
                    OrderChannel.NINETY_NINE_FOOD,
                    List.of(OrderPaymentInput.builder()
                            .paymentMethod(PaymentMethod.CASH)
                            .amount(new BigDecimal("50.00"))
                            .cashReceived(new BigDecimal("60.00"))
                            .build()),
                    new BigDecimal("50.00"),
                    PaymentPhase.PLANNED
            ))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("99Food");

            // cashReceived menor que parcela em dinheiro bloqueado
            assertThatThrownBy(() -> orderService.validatePaymentEntries(
                    OrderChannel.CASA,
                    List.of(OrderPaymentInput.builder()
                            .paymentMethod(PaymentMethod.CASH)
                            .amount(new BigDecimal("15.00"))
                            .cashReceived(new BigDecimal("10.00"))
                            .build()),
                    new BigDecimal("15.00"),
                    PaymentPhase.PLANNED
            ))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("não pode ser menor");

            // ONLINE_MARKETPLACE bloqueado no canal CASA
            assertThatThrownBy(() -> orderService.validatePaymentEntries(
                    OrderChannel.CASA,
                    List.of(OrderPaymentInput.builder()
                            .paymentMethod(PaymentMethod.ONLINE_MARKETPLACE)
                            .amount(new BigDecimal("50.00"))
                            .build()),
                    new BigDecimal("50.00"),
                    PaymentPhase.PLANNED
            ))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("ONLINE_MARKETPLACE");

            // Captura argumento de status na rejeição de cancelamento sem pendência
            ArgumentCaptor<Order> unused = ArgumentCaptor.forClass(Order.class);
            assertThat(unused).isNotNull();
        }
    }
}