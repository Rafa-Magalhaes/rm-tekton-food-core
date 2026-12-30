package com.rmtekton.foodcore.domain.order;

import com.rmtekton.foodcore.domain.catalog.ConsumptionAndCapacityService;
import com.rmtekton.foodcore.domain.catalog.Product;
import com.rmtekton.foodcore.domain.catalog.ProductBase;
import com.rmtekton.foodcore.domain.catalog.ProductBaseRepository;
import com.rmtekton.foodcore.domain.catalog.ProductCrust;
import com.rmtekton.foodcore.domain.catalog.ProductCrustRepository;
import com.rmtekton.foodcore.domain.catalog.ProductRepository;
import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ConflictException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.stock.StockMovementService;
import com.rmtekton.foodcore.domain.stock.StockMovementType;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.domain.store.StoreRepository;
import com.rmtekton.foodcore.domain.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderService {

    private static final String STORE_NOT_FOUND_MESSAGE = "Loja não encontrada";
    private static final String ORDER_NOT_FOUND_MESSAGE = "Pedido não encontrado";
    private static final String PRODUCT_NOT_FOUND_MESSAGE = "Produto não encontrado no catálogo desta loja";
    private static final String SECOND_HALF_NOT_FOUND_MESSAGE = "Segundo sabor não encontrado no catálogo desta loja";
    private static final String CRUST_NOT_FOUND_MESSAGE = "Borda recheada não encontrada no catálogo desta loja";
    private static final String OPERATOR_NOT_FOUND_MESSAGE = "Operador responsável não encontrado";

    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
    private static final BigDecimal MAX_MONEY = new BigDecimal("99999999.99");
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final int MAX_ITEMS_PER_ORDER = 100;
    private static final int MAX_ITEM_QUANTITY = 100;
    private static final int MAX_PAYMENT_SPLITS = 4;
    private static final int MIN_PHONE_DIGITS = 8;
    private static final int MAX_PHONE_DIGITS = 15;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderPaymentRepository orderPaymentRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final StoreRepository storeRepository;
    private final ProductRepository productRepository;
    private final ProductBaseRepository productBaseRepository;
    private final ProductCrustRepository productCrustRepository;
    private final UserRepository userRepository;
    private final ConsumptionAndCapacityService consumptionAndCapacityService;
    private final StockMovementService stockMovementService;
    private final Clock clock;

    @Transactional
    public OrderCreationResult createOrder(CreateOrderCommand command) {
        if (command == null) {
            throw new BusinessRuleException("Os dados do pedido são obrigatórios");
        }
        if (command.getChannel() == null) {
            throw new BusinessRuleException("O canal do pedido é obrigatório");
        }
        if (command.getFulfillmentType() == null) {
            throw new BusinessRuleException("A modalidade do pedido (DELIVERY ou PICKUP) é obrigatória");
        }

        OrderChannel channel = command.getChannel();
        OrderType orderType = command.getOrderType() != null ? command.getOrderType() : OrderType.COMMERCIAL;
        FulfillmentType fulfillmentType = command.getFulfillmentType();

        validateChannelAndTypeRules(command, channel, orderType);

        String customerName = sanitizeRequiredText(command.getCustomerName(), "O nome do cliente é obrigatório");
        String customerPhone = normalizePhone(command.getCustomerPhone());
        String deliveryAddress = sanitizeOptionalText(command.getDeliveryAddress());
        String deliveryNeighborhood = sanitizeOptionalText(command.getDeliveryNeighborhood());
        String deliveryComplement = sanitizeOptionalText(command.getDeliveryComplement());
        String deliveryReference = sanitizeOptionalText(command.getDeliveryReference());
        String notes = sanitizeOptionalText(command.getNotes());
        String couponCode = normalizeOptionalUpper(command.getCouponCode());
        String courtesyReason = orderType == OrderType.COURTESY
                ? sanitizeRequiredText(command.getCourtesyReason(), "O motivo/destinatário da cortesia é obrigatório")
                : null;

        if (fulfillmentType == FulfillmentType.DELIVERY) {
            if (deliveryAddress == null || deliveryNeighborhood == null) {
                throw new BusinessRuleException("Endereço e bairro são obrigatórios para pedidos de entrega (DELIVERY)");
            }
        } else {
            deliveryAddress = null;
            deliveryNeighborhood = null;
            deliveryComplement = null;
            deliveryReference = null;
        }

        String idempotencyKey = null;
        String externalOrderId = null;
        if (channel == OrderChannel.CASA) {
            idempotencyKey = sanitizeRequiredText(command.getIdempotencyKey(), "A chave de idempotência é obrigatória para pedidos do canal CASA");
        } else {
            externalOrderId = sanitizeRequiredText(command.getExternalOrderId(), "O identificador externo (externalOrderId) é obrigatório para pedidos de marketplace");
        }

        if (!command.isPublicCheckout()) {
            validateActiveOperator(command.getCreatedByUserId());
        }

        // Lock pessimista na Store serializa idempotência e impede desativação concorrente da loja durante o checkout
        Store lockedStore = resolveAndLockActiveStore(command);

        Optional<Order> existingOrder = (channel == OrderChannel.CASA)
                ? orderRepository.findByStoreIdAndIdempotencyKey(lockedStore.getId(), idempotencyKey)
                : orderRepository.findByStoreIdAndChannelAndExternalOrderId(lockedStore.getId(), channel, externalOrderId);

        if (existingOrder.isPresent()) {
            return OrderCreationResult.builder()
                    .details(loadOrderDetails(existingOrder.get()))
                    .created(false)
                    .build();
        }

        if (command.getItems() == null || command.getItems().isEmpty()) {
            throw new BusinessRuleException("O pedido deve conter pelo menos um item");
        }
        if (command.getItems().size() > MAX_ITEMS_PER_ORDER) {
            throw new BusinessRuleException("O pedido aceita no máximo " + MAX_ITEMS_PER_ORDER + " itens");
        }

        ResolvedItems resolvedItems = resolveAndPriceItems(lockedStore, channel, command.getItems());

        ResolvedAmounts amounts = resolveFinancialAmounts(command, channel, orderType, fulfillmentType, resolvedItems.itemsSubtotal());

        ResolvedPaymentSetup paymentSetup = resolvePaymentSetup(command, channel, orderType, amounts.totalAmount());

        String orderNumber = (channel == OrderChannel.CASA)
                ? String.valueOf(orderRepository.nextCasaOrderNumber())
                : sanitizeRequiredText(command.getMarketplaceOrderNumber(), "O número do pedido no marketplace (orderNumber) é obrigatório");

        UUID trackingToken = (channel == OrderChannel.CASA) ? UUID.randomUUID() : null;
        String deliveryConfirmationCode = (channel == OrderChannel.CASA && fulfillmentType == FulfillmentType.DELIVERY)
                ? generateDeliveryConfirmationCode()
                : null;

        OffsetDateTime now = OffsetDateTime.now(clock);
        OrderStatus initialStatus = (paymentSetup.paymentStatus() == PaymentStatus.AWAITING_ONLINE_PAYMENT)
                ? OrderStatus.AWAITING_PAYMENT
                : OrderStatus.CONFIRMED;
        OffsetDateTime paidAt = (paymentSetup.paymentStatus() == PaymentStatus.PAID) ? now : null;

        Order order = Order.builder()
                .orderNumber(orderNumber)
                .store(lockedStore)
                .stockPool(lockedStore.getStockPool())
                .channel(channel)
                .orderType(orderType)
                .fulfillmentType(fulfillmentType)
                .status(initialStatus)
                .paymentStatus(paymentSetup.paymentStatus())
                .idempotencyKey(idempotencyKey)
                .externalOrderId(externalOrderId)
                .paymentGateway(paymentSetup.paymentGateway())
                .externalPaymentId(paymentSetup.externalPaymentId())
                .customerName(customerName)
                .customerPhone(customerPhone)
                .deliveryAddress(deliveryAddress)
                .deliveryNeighborhood(deliveryNeighborhood)
                .deliveryComplement(deliveryComplement)
                .deliveryReference(deliveryReference)
                .notes(notes)
                .itemsSubtotal(resolvedItems.itemsSubtotal())
                .deliveryFee(amounts.deliveryFee())
                .courierDeliveryFee(amounts.courierDeliveryFee())
                .discountAmount(amounts.discountAmount())
                .totalAmount(amounts.totalAmount())
                .couponCode(couponCode)
                .hasPromotionalItems(resolvedItems.hasPromotionalItems())
                .containsPausedItems(resolvedItems.containsPausedItems())
                .courtesyReason(courtesyReason)
                .stockDeducted(false)
                .trackingToken(trackingToken)
                .deliveryConfirmationCode(deliveryConfirmationCode)
                .cancellationRequestStatus(CancellationRequestStatus.NONE)
                .paidAt(paidAt)
                .createdByUserId(command.isPublicCheckout() ? null : command.getCreatedByUserId())
                .createdAt(now)
                .build();

        Order savedOrder = orderRepository.saveAndFlush(order);

        List<OrderItem> persistedItems = persistOrderItems(savedOrder, resolvedItems.drafts());
        List<OrderPayment> persistedPayments = persistOrderPayments(savedOrder, paymentSetup.payments(), now);

        String initialHistoryNote = resolveInitialHistoryNote(orderType, initialStatus);
        OrderStatusHistory initialHistory = orderStatusHistoryRepository.saveAndFlush(
                OrderStatusHistory.builder()
                        .order(savedOrder)
                        .status(initialStatus)
                        .notes(initialHistoryNote)
                        .changedByUserId(command.isPublicCheckout() ? null : command.getCreatedByUserId())
                        .createdAt(now)
                        .build()
        );

        OrderDetails details = OrderDetails.builder()
                .order(savedOrder)
                .items(persistedItems)
                .payments(persistedPayments)
                .statusHistory(List.of(initialHistory))
                .build();

        return OrderCreationResult.builder()
                .details(details)
                .created(true)
                .build();
    }

    @Transactional(readOnly = true)
    public OrderDetails findById(UUID orderId) {
        if (orderId == null) {
            throw new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE);
        }
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE));
        return loadOrderDetails(order);
    }

    @Transactional(readOnly = true)
    public OrderDetails findByTrackingToken(UUID trackingToken) {
        if (trackingToken == null) {
            throw new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE);
        }
        Order order = orderRepository.findByTrackingToken(trackingToken)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE));
        return loadOrderDetails(order);
    }

    @Transactional(readOnly = true)
    public List<OrderDetails> searchOrders(OrderSearchFilter filter) {
        List<Order> orders = orderRepository.findAll(
                OrderSpecification.withFilter(filter),
                Sort.by(Sort.Direction.DESC, "createdAt")
        );
        return loadOrderDetailsBatch(orders);
    }

    @Transactional(readOnly = true)
    public CourtesySummaryResult getCourtesySummary(UUID storeId, OffsetDateTime periodStart, OffsetDateTime periodEnd) {
        if (storeId != null && storeRepository.findByIdAndActiveTrue(storeId).isEmpty()) {
            throw new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE);
        }
        if (periodStart != null && periodEnd != null && periodStart.isAfter(periodEnd)) {
            throw new BusinessRuleException("A data inicial do período não pode ser posterior à data final");
        }

        OrderSearchFilter filter = OrderSearchFilter.builder()
                .storeId(storeId)
                .orderType(OrderType.COURTESY)
                .createdFrom(periodStart)
                .createdTo(periodEnd)
                .build();

        List<Order> courtesyOrders = orderRepository.findAll(OrderSpecification.withFilter(filter)).stream()
                .filter(order -> order.getStatus() != OrderStatus.CANCELLED)
                .toList();

        BigDecimal totalItemsValue = ZERO_MONEY;
        BigDecimal totalCourierCost = ZERO_MONEY;

        for (Order order : courtesyOrders) {
            totalItemsValue = totalItemsValue.add(order.getItemsSubtotal());
            totalCourierCost = totalCourierCost.add(order.getCourierDeliveryFee());
        }

        BigDecimal totalInvestment = totalItemsValue.add(totalCourierCost);

        return CourtesySummaryResult.builder()
                .storeId(storeId)
                .periodStart(periodStart)
                .periodEnd(periodEnd)
                .courtesyOrderCount(courtesyOrders.size())
                .totalItemsValue(totalItemsValue.setScale(2, RoundingMode.UNNECESSARY))
                .totalCourierDeliveryCost(totalCourierCost.setScale(2, RoundingMode.UNNECESSARY))
                .totalCourtesyInvestment(totalInvestment.setScale(2, RoundingMode.UNNECESSARY))
                .build();
    }

    @Transactional
    public OrderDetails transitionStatus(
            UUID orderId,
            OrderStatus targetStatus,
            Integer routePosition,
            String deliveryConfirmationCode,
            String rawNotes,
            UUID actorUserId
    ) {
        if (orderId == null) {
            throw new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE);
        }
        if (targetStatus == null) {
            throw new BusinessRuleException("O novo status do pedido é obrigatório");
        }
        if (targetStatus == OrderStatus.CANCELLED) {
            throw new BusinessRuleException("Utilize o fluxo dedicado de cancelamento para cancelar um pedido");
        }
        validateActiveOperator(actorUserId);

        Order lockedOrder = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE));

        validateStatusTransition(lockedOrder, targetStatus, routePosition, deliveryConfirmationCode);

        OffsetDateTime now = OffsetDateTime.now(clock);
        Integer effectiveRoutePosition = resolveRoutePositionForTransition(lockedOrder, targetStatus, routePosition);
        lockedOrder.transitionStatus(targetStatus, effectiveRoutePosition);

        boolean shouldDeductStock = !lockedOrder.isStockDeducted()
                && ((lockedOrder.getFulfillmentType() == FulfillmentType.DELIVERY && targetStatus == OrderStatus.OUT_FOR_DELIVERY)
                || (lockedOrder.getFulfillmentType() == FulfillmentType.PICKUP && targetStatus == OrderStatus.COMPLETED));

        if (shouldDeductStock) {
            executeConsolidatedStockDeduction(lockedOrder, actorUserId, now);
        }

        orderRepository.saveAndFlush(lockedOrder);

        String sanitizedNotes = sanitizeOptionalText(rawNotes);
        orderStatusHistoryRepository.saveAndFlush(
                OrderStatusHistory.builder()
                        .order(lockedOrder)
                        .status(targetStatus)
                        .notes(sanitizedNotes != null ? sanitizedNotes : defaultTransitionNote(targetStatus, effectiveRoutePosition))
                        .changedByUserId(actorUserId)
                        .createdAt(now)
                        .build()
        );

        return loadOrderDetails(lockedOrder);
    }

    @Transactional
    public OrderDetails requestCancellationByTrackingToken(UUID trackingToken, String rawReason) {
        if (trackingToken == null) {
            throw new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE);
        }
        String sanitizedReason = sanitizeRequiredText(rawReason, "Informe o motivo da solicitação de cancelamento");

        Order lockedOrder = orderRepository.findByTrackingTokenForUpdate(trackingToken)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE));

        if (lockedOrder.getStatus() == OrderStatus.COMPLETED) {
            throw new BusinessRuleException("Não é possível solicitar cancelamento de um pedido já concluído");
        }
        if (lockedOrder.getStatus() == OrderStatus.CANCELLED) {
            throw new BusinessRuleException("Este pedido já está cancelado");
        }
        if (lockedOrder.getCancellationRequestStatus() == CancellationRequestStatus.PENDING) {
            throw new ConflictException("Já existe uma solicitação de cancelamento em análise para este pedido");
        }

        lockedOrder.requestCancellation(sanitizedReason, OffsetDateTime.now(clock));
        orderRepository.saveAndFlush(lockedOrder);

        return loadOrderDetails(lockedOrder);
    }

    @Transactional
    public OrderDetails rejectCancellationRequest(UUID orderId, String rawNotes, UUID actorUserId) {
        if (orderId == null) {
            throw new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE);
        }
        validateActiveOperator(actorUserId);

        Order lockedOrder = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE));

        if (lockedOrder.getStatus() == OrderStatus.CANCELLED || lockedOrder.getStatus() == OrderStatus.COMPLETED) {
            throw new BusinessRuleException("Não é possível rejeitar solicitação de cancelamento para um pedido já finalizado");
        }
        if (lockedOrder.getCancellationRequestStatus() != CancellationRequestStatus.PENDING) {
            throw new BusinessRuleException("Este pedido não possui solicitação de cancelamento pendente");
        }

        lockedOrder.rejectCancellationRequest();
        orderRepository.saveAndFlush(lockedOrder);

        String note = sanitizeOptionalText(rawNotes);
        orderStatusHistoryRepository.saveAndFlush(
                OrderStatusHistory.builder()
                        .order(lockedOrder)
                        .status(lockedOrder.getStatus())
                        .notes(note != null
                                ? "Solicitação de cancelamento rejeitada: " + note
                                : "Solicitação de cancelamento do cliente rejeitada após negociação; entrega mantida")
                        .changedByUserId(actorUserId)
                        .createdAt(OffsetDateTime.now(clock))
                        .build()
        );

        return loadOrderDetails(lockedOrder);
    }

    @Transactional
    public OrderDetails cancelOrder(
            UUID orderId,
            CancellationCategory category,
            String rawReason,
            boolean marketplaceInitiated,
            UUID actorUserId
    ) {
        if (orderId == null) {
            throw new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE);
        }
        if (category == null) {
            throw new BusinessRuleException("A categoria do cancelamento é obrigatória");
        }
        String sanitizedReason = sanitizeRequiredText(rawReason, "A justificativa detalhada do cancelamento é obrigatória");
        validateActiveOperator(actorUserId);

        Order lockedOrder = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(ORDER_NOT_FOUND_MESSAGE));

        if (lockedOrder.getStatus() == OrderStatus.COMPLETED) {
            throw new BusinessRuleException("Não é possível cancelar um pedido já concluído");
        }
        if (lockedOrder.getStatus() == OrderStatus.CANCELLED) {
            throw new BusinessRuleException("Este pedido já foi cancelado");
        }

        // Regra determinística: solicitação aberta pelo link do cliente sempre força origem CUSTOMER
        CancellationOrigin origin;
        if (lockedOrder.getCancellationRequestStatus() == CancellationRequestStatus.PENDING) {
            origin = CancellationOrigin.CUSTOMER;
        } else if (marketplaceInitiated) {
            if (!lockedOrder.getChannel().isMarketplace()) {
                throw new BusinessRuleException("Cancelamento com origem MARKETPLACE é permitido apenas para pedidos de iFood ou 99Food");
            }
            origin = CancellationOrigin.MARKETPLACE;
        } else {
            origin = CancellationOrigin.STORE;
        }

        OffsetDateTime now = OffsetDateTime.now(clock);
        lockedOrder.markCancelled(origin, category, sanitizedReason, actorUserId, now);
        orderRepository.saveAndFlush(lockedOrder);

        orderStatusHistoryRepository.saveAndFlush(
                OrderStatusHistory.builder()
                        .order(lockedOrder)
                        .status(OrderStatus.CANCELLED)
                        .notes("Cancelado (" + origin.name() + " / " + category.name() + "): " + sanitizedReason)
                        .changedByUserId(actorUserId)
                        .createdAt(now)
                        .build()
        );

        return loadOrderDetails(lockedOrder);
    }

    OrderDetails loadOrderDetails(Order order) {
        List<OrderItem> items = orderItemRepository.findAllByOrderIdOrderByIdAsc(order.getId());
        List<OrderPayment> payments = orderPaymentRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(order.getId());
        List<OrderStatusHistory> history = orderStatusHistoryRepository.findAllByOrderIdOrderByCreatedAtAscIdAsc(order.getId());

        return OrderDetails.builder()
                .order(order)
                .items(items)
                .payments(payments)
                .statusHistory(history)
                .build();
    }

    private List<OrderDetails> loadOrderDetailsBatch(List<Order> orders) {
        if (orders.isEmpty()) {
            return List.of();
        }
        List<UUID> orderIds = orders.stream().map(Order::getId).toList();

        Map<UUID, List<OrderItem>> itemsByOrder = new HashMap<>();
        for (OrderItem item : orderItemRepository.findAllByOrderIdInOrderByIdAsc(orderIds)) {
            itemsByOrder.computeIfAbsent(item.getOrderId(), ignored -> new ArrayList<>()).add(item);
        }

        Map<UUID, List<OrderPayment>> paymentsByOrder = new HashMap<>();
        for (OrderPayment payment : orderPaymentRepository.findAllByOrderIdInOrderByCreatedAtAscIdAsc(orderIds)) {
            paymentsByOrder.computeIfAbsent(payment.getOrderId(), ignored -> new ArrayList<>()).add(payment);
        }

        Map<UUID, List<OrderStatusHistory>> historyByOrder = new HashMap<>();
        for (OrderStatusHistory entry : orderStatusHistoryRepository.findAllByOrderIdInOrderByCreatedAtAscIdAsc(orderIds)) {
            historyByOrder.computeIfAbsent(entry.getOrderId(), ignored -> new ArrayList<>()).add(entry);
        }

        return orders.stream()
                .map(order -> OrderDetails.builder()
                        .order(order)
                        .items(itemsByOrder.getOrDefault(order.getId(), List.of()))
                        .payments(paymentsByOrder.getOrDefault(order.getId(), List.of()))
                        .statusHistory(historyByOrder.getOrDefault(order.getId(), List.of()))
                        .build())
                .toList();
    }

    private void executeConsolidatedStockDeduction(Order order, UUID actorUserId, OffsetDateTime now) {
        List<OrderItem> items = orderItemRepository.findAllByOrderIdOrderByIdAsc(order.getId());
        if (items.isEmpty()) {
            throw new BusinessRuleException("Não é possível baixar estoque de um pedido sem itens");
        }

        Map<UUID, BigDecimal> consolidatedConsumption = new LinkedHashMap<>();
        for (OrderItem item : items) {
            Map<UUID, BigDecimal> itemConsumption = consumptionAndCapacityService.calculateOrderItemConsumption(
                    order.getStockPoolId(),
                    item.getPrimaryProductId(),
                    item.getSecondHalfProductId(),
                    item.getProductCrustId(),
                    item.getQuantity()
            );
            for (Map.Entry<UUID, BigDecimal> entry : itemConsumption.entrySet()) {
                consolidatedConsumption.merge(entry.getKey(), entry.getValue(), BigDecimal::add);
            }
        }

        StockMovementType movementType = order.isCourtesy()
                ? StockMovementType.COURTESY
                : StockMovementType.SALE_DEDUCTION;

        String reason = order.isCourtesy()
                ? "Baixa consolidada cortesia #" + order.getOrderNumber()
                : "Baixa consolidada pedido #" + order.getOrderNumber() + " (" + order.getChannel().getCode() + ")";

        stockMovementService.deductConsolidatedForOrder(
                order.getStockPoolId(),
                order.getStoreId(),
                order.getId(),
                actorUserId,
                movementType,
                consolidatedConsumption,
                reason
        );

        order.markStockDeducted(now);
    }

    private void validateChannelAndTypeRules(CreateOrderCommand command, OrderChannel channel, OrderType orderType) {
        if (command.isPublicCheckout()) {
            if (channel != OrderChannel.CASA) {
                throw new BusinessRuleException("O checkout público aceita exclusivamente pedidos do canal CASA");
            }
            if (orderType != OrderType.COMMERCIAL) {
                throw new BusinessRuleException("Pedidos de cortesia não podem ser criados pelo checkout público");
            }
            if (command.getDiscountAmount() != null && command.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0) {
                throw new BusinessRuleException("Desconto manual não é permitido no checkout público");
            }
        }

        if (orderType == OrderType.COURTESY) {
            if (channel != OrderChannel.CASA) {
                throw new BusinessRuleException("Pedidos de cortesia são permitidos exclusivamente no canal CASA");
            }
            if (!command.isCourtesyConfirmed()) {
                throw new BusinessRuleException("É obrigatório confirmar explicitamente que o pedido é uma cortesia (courtesyConfirmed = true)");
            }
            if (command.isOnlinePayment()) {
                throw new BusinessRuleException("Pedidos de cortesia não aceitam pagamento online");
            }
        }
    }

    private Store resolveAndLockActiveStore(CreateOrderCommand command) {
        UUID targetStoreId = command.getStoreId();
        if (targetStoreId == null) {
            String rawCode = command.getStoreCode();
            if (rawCode == null || rawCode.isBlank()) {
                throw new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE);
            }
            String normalizedCode = rawCode.trim().toUpperCase(Locale.ROOT);
            Store found = storeRepository.findByCodeAndActiveTrue(normalizedCode)
                    .orElseThrow(() -> new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE));
            targetStoreId = found.getId();
        }
        return storeRepository.findByIdAndActiveTrueForUpdate(targetStoreId)
                .orElseThrow(() -> new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE));
    }

    private ResolvedItems resolveAndPriceItems(Store store, OrderChannel channel, List<OrderItemInput> rawItems) {
        UUID poolId = store.getStockPoolId();
        List<OrderItemDraft> drafts = new ArrayList<>(rawItems.size());
        BigDecimal itemsSubtotal = ZERO_MONEY;
        boolean hasPromotional = false;
        boolean containsPaused = false;

        for (OrderItemInput input : rawItems) {
            if (input == null || input.getPrimaryProductId() == null) {
                throw new BusinessRuleException("Todos os itens do pedido devem informar um produto válido");
            }
            if (input.getQuantity() < 1 || input.getQuantity() > MAX_ITEM_QUANTITY) {
                throw new BusinessRuleException("A quantidade de cada item deve estar entre 1 e " + MAX_ITEM_QUANTITY);
            }

            Product primary = productRepository.findByIdAndStockPoolIdAndActiveTrue(input.getPrimaryProductId(), poolId)
                    .orElseThrow(() -> new ResourceNotFoundException(PRODUCT_NOT_FOUND_MESSAGE));

            if (!primary.isAvailable()) {
                if (channel == OrderChannel.CASA) {
                    throw new BusinessRuleException("O produto \"" + primary.getName() + "\" está pausado no cardápio no momento");
                }
                containsPaused = true;
            }

            Product secondHalf = null;
            if (input.getSecondHalfProductId() != null) {
                if (primary.getId().equals(input.getSecondHalfProductId())) {
                    validateHalfAndHalfCompatibility(primary, primary);
                } else {
                    secondHalf = productRepository.findByIdAndStockPoolIdAndActiveTrue(input.getSecondHalfProductId(), poolId)
                            .orElseThrow(() -> new ResourceNotFoundException(SECOND_HALF_NOT_FOUND_MESSAGE));
                    if (!secondHalf.isAvailable()) {
                        if (channel == OrderChannel.CASA) {
                            throw new BusinessRuleException("O sabor \"" + secondHalf.getName() + "\" está pausado no cardápio no momento");
                        }
                        containsPaused = true;
                    }
                    validateHalfAndHalfCompatibility(primary, secondHalf);
                }
            }

            ProductCrust crust = null;
            if (input.getProductCrustId() != null) {
                if (channel.isMarketplace()) {
                    throw new BusinessRuleException("Bordas recheadas são exclusivas do canal CASA e não são permitidas em pedidos de marketplace");
                }
                crust = validateAndLoadCrustForOrder(poolId, primary, secondHalf, input.getProductCrustId());
            }

            if (primary.isPromotional() || (secondHalf != null && secondHalf.isPromotional())) {
                hasPromotional = true;
            }

            BigDecimal unitPrice;
            BigDecimal crustUnitPrice = ZERO_MONEY;

            if (channel == OrderChannel.CASA) {
                if (secondHalf == null) {
                    unitPrice = primary.getPrice().setScale(2, RoundingMode.UNNECESSARY);
                } else {
                    // Meio-a-meio proporcional (50% de cada sabor) com arredondamento comercial HALF_UP
                    unitPrice = primary.getPrice()
                            .add(secondHalf.getPrice())
                            .divide(TWO, 2, RoundingMode.HALF_UP);
                }
                if (crust != null) {
                    crustUnitPrice = crust.getPrice().setScale(2, RoundingMode.UNNECESSARY);
                }
            } else {
                unitPrice = normalizeNonNegativeMoney(
                        input.getMarketplaceUnitPrice(),
                        "O preço unitário do marketplace é obrigatório para cada item em pedidos de iFood ou 99Food"
                );
            }

            BigDecimal lineTotal = unitPrice.add(crustUnitPrice)
                    .multiply(BigDecimal.valueOf(input.getQuantity()))
                    .setScale(2, RoundingMode.UNNECESSARY);

            if (lineTotal.compareTo(MAX_MONEY) > 0) {
                throw new BusinessRuleException("O valor total de um item excede o limite suportado");
            }

            itemsSubtotal = itemsSubtotal.add(lineTotal).setScale(2, RoundingMode.UNNECESSARY);
            drafts.add(new OrderItemDraft(
                    primary,
                    secondHalf,
                    crust,
                    input.getQuantity(),
                    unitPrice,
                    crustUnitPrice,
                    lineTotal,
                    sanitizeOptionalText(input.getNotes())
            ));
        }

        if (itemsSubtotal.compareTo(MAX_MONEY) > 0) {
            throw new BusinessRuleException("O subtotal do pedido excede o limite suportado");
        }

        return new ResolvedItems(drafts, itemsSubtotal, hasPromotional, containsPaused);
    }

    private ProductCrust validateAndLoadCrustForOrder(
            UUID stockPoolId,
            Product primary,
            Product secondHalf,
            UUID crustId
    ) {
        if (!primary.isPizzaCategory() || (secondHalf != null && !secondHalf.isPizzaCategory())) {
            throw new BusinessRuleException("Apenas pizzas podem receber borda recheada");
        }
        if (primary.isPromotional() || (secondHalf != null && secondHalf.isPromotional())) {
            throw new BusinessRuleException("Produtos promocionais não permitem adição de borda recheada");
        }
        if (primary.getProductBaseId() == null) {
            throw new BusinessRuleException("Apenas pizzas vinculadas a uma base estrutural elegível podem receber borda recheada");
        }
        ProductBase base = productBaseRepository.findByIdAndStockPoolIdAndActiveTrue(primary.getProductBaseId(), stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException("Base estrutural do produto não encontrada"));
        if (!base.isAllowCrust()) {
            throw new BusinessRuleException("A base estrutural desta pizza não permite adição de borda recheada");
        }

        ProductCrust crust = productCrustRepository.findByIdAndStockPoolIdAndActiveTrue(crustId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(CRUST_NOT_FOUND_MESSAGE));
        if (!base.getId().equals(crust.getProductBaseId())) {
            throw new BusinessRuleException("A borda selecionada não é compatível com o tamanho (base estrutural) desta pizza");
        }
        if (!crust.isAvailable()) {
            throw new BusinessRuleException("A borda \"" + crust.getName() + "\" está pausada no cardápio no momento");
        }
        return crust;
    }

    private void validateHalfAndHalfCompatibility(Product primary, Product secondHalf) {
        if (primary.isPromotional() || secondHalf.isPromotional()) {
            throw new BusinessRuleException("Produtos promocionais não permitem montagem meio-a-meio");
        }
        if (!primary.isAllowHalfAndHalf() || !secondHalf.isAllowHalfAndHalf()) {
            throw new BusinessRuleException("Ambos os sabores selecionados precisam permitir montagem meio-a-meio");
        }
        if (primary.getProductBaseId() == null || secondHalf.getProductBaseId() == null) {
            throw new BusinessRuleException("Produtos meio-a-meio precisam estar vinculados a uma base estrutural");
        }
        if (!primary.getProductBaseId().equals(secondHalf.getProductBaseId())) {
            throw new BusinessRuleException("Os dois sabores da pizza meio-a-meio devem pertencer à mesma base estrutural");
        }
    }

    private ResolvedAmounts resolveFinancialAmounts(
            CreateOrderCommand command,
            OrderChannel channel,
            OrderType orderType,
            FulfillmentType fulfillmentType,
            BigDecimal itemsSubtotal
    ) {
        if (orderType == OrderType.COURTESY) {
            BigDecimal requestedDeliveryFee = normalizeOptionalNonNegativeMoney(command.getDeliveryFee());
            if (requestedDeliveryFee.compareTo(BigDecimal.ZERO) > 0) {
                throw new BusinessRuleException("Pedidos de cortesia não podem cobrar frete do destinatário (deliveryFee deve ser 0.00)");
            }
            BigDecimal courierFee = normalizeOptionalNonNegativeMoney(command.getCourierDeliveryFee());
            if (fulfillmentType == FulfillmentType.PICKUP && courierFee.compareTo(BigDecimal.ZERO) > 0) {
                throw new BusinessRuleException("Retirada no balcão (PICKUP) não possui custo de frete de motoboy");
            }
            BigDecimal effectiveCourierFee = (fulfillmentType == FulfillmentType.PICKUP) ? ZERO_MONEY : courierFee;
            return new ResolvedAmounts(ZERO_MONEY, effectiveCourierFee, ZERO_MONEY, ZERO_MONEY);
        }

        BigDecimal deliveryFee = normalizeOptionalNonNegativeMoney(command.getDeliveryFee());
        if (fulfillmentType == FulfillmentType.PICKUP && deliveryFee.compareTo(BigDecimal.ZERO) > 0) {
            throw new BusinessRuleException("Pedidos para retirada no balcão (PICKUP) não podem possuir taxa de entrega");
        }

        BigDecimal discountAmount = command.isPublicCheckout()
                ? ZERO_MONEY
                : normalizeOptionalNonNegativeMoney(command.getDiscountAmount());

        if (channel == OrderChannel.CASA) {
            if (discountAmount.compareTo(itemsSubtotal) > 0) {
                throw new BusinessRuleException("O desconto não pode ser maior que o subtotal dos itens (o frete do motoboy é preservado integralmente)");
            }
            BigDecimal effectiveDeliveryFee = (fulfillmentType == FulfillmentType.PICKUP) ? ZERO_MONEY : deliveryFee;
            BigDecimal totalAmount = itemsSubtotal.subtract(discountAmount)
                    .add(effectiveDeliveryFee)
                    .setScale(2, RoundingMode.UNNECESSARY);
            return new ResolvedAmounts(effectiveDeliveryFee, effectiveDeliveryFee, discountAmount, totalAmount);
        }

        // Marketplaces (ADR-005 — Zero Presunção): congela os valores informados no payload do marketplace
        BigDecimal effectiveDeliveryFee = (fulfillmentType == FulfillmentType.PICKUP) ? ZERO_MONEY : deliveryFee;
        BigDecimal courierFee = normalizeOptionalNonNegativeMoney(command.getCourierDeliveryFee());
        if (fulfillmentType == FulfillmentType.PICKUP && courierFee.compareTo(BigDecimal.ZERO) > 0) {
            throw new BusinessRuleException("Retirada no balcão (PICKUP) não possui frete de motoboy");
        }
        if (channel == OrderChannel.NINETY_NINE_FOOD && courierFee.compareTo(BigDecimal.ZERO) > 0) {
            throw new BusinessRuleException("Pedidos do 99Food são entregues pela própria plataforma e não geram repasse de frete para motoboy da casa");
        }
        BigDecimal effectiveCourierFee = (fulfillmentType == FulfillmentType.PICKUP || channel == OrderChannel.NINETY_NINE_FOOD)
                ? ZERO_MONEY
                : courierFee;

        BigDecimal totalAmount;
        if (command.getMarketplaceTotalAmount() != null) {
            totalAmount = normalizeNonNegativeMoney(
                    command.getMarketplaceTotalAmount(),
                    "O valor total do marketplace é obrigatório"
            );
        } else {
            BigDecimal netItems = itemsSubtotal.subtract(discountAmount).max(ZERO_MONEY);
            totalAmount = netItems.add(effectiveDeliveryFee).setScale(2, RoundingMode.UNNECESSARY);
        }

        return new ResolvedAmounts(effectiveDeliveryFee, effectiveCourierFee, discountAmount, totalAmount);
    }

    private ResolvedPaymentSetup resolvePaymentSetup(
            CreateOrderCommand command,
            OrderChannel channel,
            OrderType orderType,
            BigDecimal totalAmount
    ) {
        if (orderType == OrderType.COURTESY) {
            if (command.getPayments() != null && !command.getPayments().isEmpty()) {
                throw new BusinessRuleException("Pedidos de cortesia são isentos e não devem informar parcelas de pagamento");
            }
            return new ResolvedPaymentSetup(PaymentStatus.WAIVED, null, null, List.of());
        }

        if (totalAmount.compareTo(BigDecimal.ZERO) == 0) {
            if (command.getPayments() != null && !command.getPayments().isEmpty()) {
                throw new BusinessRuleException("Pedidos com total zerado não devem informar parcelas de pagamento");
            }
            return new ResolvedPaymentSetup(PaymentStatus.PAID, null, null, List.of());
        }

        List<OrderPaymentInput> rawPayments = command.getPayments();
        if (rawPayments == null || rawPayments.isEmpty()) {
            throw new BusinessRuleException("Informe ao menos uma forma de pagamento");
        }
        if (rawPayments.size() > MAX_PAYMENT_SPLITS) {
            throw new BusinessRuleException("Um pedido aceita no máximo " + MAX_PAYMENT_SPLITS + " parcelas de pagamento");
        }

        if (channel == OrderChannel.CASA && command.isOnlinePayment()) {
            if (rawPayments.size() != 1) {
                throw new BusinessRuleException("Pagamento online antecipado exige uma única parcela cobrindo 100% do total do pedido");
            }
            OrderPaymentInput single = rawPayments.get(0);
            if (single == null || single.getPaymentMethod() == null) {
                throw new BusinessRuleException("A forma de pagamento online é obrigatória");
            }
            if (single.getPaymentMethod() == PaymentMethod.CASH
                    || single.getPaymentMethod() == PaymentMethod.ONLINE_MARKETPLACE) {
                throw new BusinessRuleException("Pagamento online antecipado no canal CASA aceita apenas PIX, CREDIT_CARD ou DEBIT_CARD");
            }
            if (single.getCashReceived() != null) {
                throw new BusinessRuleException("Troco não se aplica a pagamentos online antecipados");
            }
            BigDecimal amount = normalizePositiveMoney(single.getAmount(), "O valor da parcela de pagamento deve ser maior que zero");
            if (amount.compareTo(totalAmount) != 0) {
                throw new BusinessRuleException("A soma das parcelas de pagamento deve ser exatamente igual ao valor total do pedido");
            }

            String gateway = normalizeOptionalUpper(command.getPaymentGateway());
            String externalPaymentId = sanitizeOptionalText(command.getExternalPaymentId());
            if (externalPaymentId != null && gateway == null) {
                gateway = "ASAAS";
            }

            return new ResolvedPaymentSetup(
                    PaymentStatus.AWAITING_ONLINE_PAYMENT,
                    gateway,
                    externalPaymentId,
                    List.of(new OrderPaymentDraft(PaymentPhase.PLANNED, single.getPaymentMethod(), amount, null, ZERO_MONEY))
            );
        }

        List<OrderPaymentDraft> validatedPlanned = validatePaymentEntries(channel, rawPayments, totalAmount, PaymentPhase.PLANNED);

        if (channel.isMarketplace()) {
            boolean allOnlineMarketplace = validatedPlanned.stream()
                    .allMatch(p -> p.paymentMethod() == PaymentMethod.ONLINE_MARKETPLACE);
            if (allOnlineMarketplace) {
                List<OrderPaymentDraft> confirmedEntries = validatedPlanned.stream()
                        .map(p -> new OrderPaymentDraft(
                                PaymentPhase.CONFIRMED,
                                p.paymentMethod(),
                                p.amount(),
                                p.cashReceived(),
                                p.pixChangeAmount()
                        ))
                        .toList();
                return new ResolvedPaymentSetup(PaymentStatus.PAID, "MARKETPLACE", null, confirmedEntries);
            }
            return new ResolvedPaymentSetup(PaymentStatus.PAY_ON_DELIVERY, "MARKETPLACE", null, validatedPlanned);
        }

        return new ResolvedPaymentSetup(PaymentStatus.PAY_ON_DELIVERY, null, null, validatedPlanned);
    }

    List<OrderPaymentDraft> validatePaymentEntries(
            OrderChannel channel,
            List<OrderPaymentInput> rawPayments,
            BigDecimal expectedTotal,
            PaymentPhase phase
    ) {
        if (rawPayments == null || rawPayments.isEmpty()) {
            throw new BusinessRuleException("Informe ao menos uma forma de pagamento");
        }
        if (rawPayments.size() > MAX_PAYMENT_SPLITS) {
            throw new BusinessRuleException("Um pedido aceita no máximo " + MAX_PAYMENT_SPLITS + " parcelas de pagamento");
        }

        List<OrderPaymentDraft> drafts = new ArrayList<>(rawPayments.size());
        BigDecimal sum = ZERO_MONEY;

        for (OrderPaymentInput input : rawPayments) {
            if (input == null || input.getPaymentMethod() == null) {
                throw new BusinessRuleException("Todas as parcelas devem informar uma forma de pagamento válida");
            }
            PaymentMethod method = input.getPaymentMethod();
            if (channel == OrderChannel.CASA && method == PaymentMethod.ONLINE_MARKETPLACE) {
                throw new BusinessRuleException("A modalidade ONLINE_MARKETPLACE não é permitida no canal CASA");
            }

            BigDecimal amount = normalizePositiveMoney(input.getAmount(), "O valor de cada parcela de pagamento deve ser maior que zero");
            BigDecimal cashReceived = null;
            BigDecimal pixChangeAmount = ZERO_MONEY;

            if (input.getCashReceived() != null) {
                if (channel == OrderChannel.NINETY_NINE_FOOD) {
                    throw new BusinessRuleException("Informação de troco em espécie não é permitida em pedidos do 99Food");
                }
                if (method != PaymentMethod.CASH) {
                    throw new BusinessRuleException("O campo de valor entregue em espécie (cashReceived) só pode ser informado para parcelas em DINHEIRO (CASH)");
                }
                cashReceived = normalizePositiveMoney(input.getCashReceived(), "O valor entregue em espécie deve ser maior que zero");
                if (cashReceived.compareTo(amount) < 0) {
                    throw new BusinessRuleException("O valor entregue em espécie não pode ser menor que o valor da parcela em dinheiro");
                }
                pixChangeAmount = cashReceived.subtract(amount).setScale(2, RoundingMode.UNNECESSARY);
            }

            sum = sum.add(amount).setScale(2, RoundingMode.UNNECESSARY);
            drafts.add(new OrderPaymentDraft(phase, method, amount, cashReceived, pixChangeAmount));
        }

        if (sum.compareTo(expectedTotal) != 0) {
            throw new BusinessRuleException("A soma das parcelas de pagamento deve ser exatamente igual ao valor total do pedido");
        }
        return drafts;
    }

    private void validateStatusTransition(
            Order order,
            OrderStatus targetStatus,
            Integer routePosition,
            String providedCode
    ) {
        OrderStatus current = order.getStatus();

        if (current == OrderStatus.CANCELLED) {
            if (order.getCancelledBy() == CancellationOrigin.CUSTOMER) {
                throw new BusinessRuleException("Pedido cancelado pelo cliente — não entregue e retorne com o pedido para a base");
            }
            if (order.getCancelledBy() == CancellationOrigin.MARKETPLACE) {
                throw new BusinessRuleException("Pedido cancelado pelo marketplace — não entregue e retorne com o pedido para a base");
            }
            throw new BusinessRuleException("Pedido cancelado pela loja — não entregue e retorne com o pedido para a base");
        }
        if (current == OrderStatus.COMPLETED) {
            throw new BusinessRuleException("Este pedido já foi concluído e não aceita novas alterações de status");
        }
        if (current == OrderStatus.AWAITING_PAYMENT) {
            throw new BusinessRuleException("Pedido aguardando confirmação de pagamento online não pode avançar para produção");
        }
        if (targetStatus == OrderStatus.AWAITING_PAYMENT || targetStatus == OrderStatus.CONFIRMED) {
            throw new BusinessRuleException("Não é permitido retroceder o pedido para " + targetStatus.name());
        }

        if (order.getFulfillmentType() == FulfillmentType.PICKUP) {
            if (targetStatus == OrderStatus.OUT_FOR_DELIVERY
                    || targetStatus == OrderStatus.COURIER_ARRIVED
                    || targetStatus == OrderStatus.FINALIZING_DELIVERY) {
                throw new BusinessRuleException("Status de rota de entrega não se aplica a pedidos de retirada no balcão (PICKUP)");
            }
            boolean validPickupTransition =
                    (current == OrderStatus.CONFIRMED && targetStatus == OrderStatus.PREPARING)
                            || (current == OrderStatus.PREPARING && targetStatus == OrderStatus.READY_FOR_PICKUP)
                            || (current == OrderStatus.READY_FOR_PICKUP && targetStatus == OrderStatus.COMPLETED);
            if (!validPickupTransition) {
                throw new BusinessRuleException(
                        "Transição de status inválida para retirada no balcão: " + current.name() + " -> " + targetStatus.name()
                );
            }
            return;
        }

        // DELIVERY
        if (targetStatus == OrderStatus.READY_FOR_PICKUP) {
            throw new BusinessRuleException("O status READY_FOR_PICKUP é exclusivo de pedidos para retirada no balcão (PICKUP)");
        }

        if (routePosition != null && routePosition < 1) {
            throw new BusinessRuleException("A posição na rota (routePosition) deve ser maior ou igual a 1");
        }

        boolean validDeliveryTransition =
                (current == OrderStatus.CONFIRMED && targetStatus == OrderStatus.PREPARING)
                        || (current == OrderStatus.PREPARING && targetStatus == OrderStatus.OUT_FOR_DELIVERY)
                        || (current == OrderStatus.OUT_FOR_DELIVERY && targetStatus == OrderStatus.OUT_FOR_DELIVERY && routePosition != null)
                        || (current == OrderStatus.OUT_FOR_DELIVERY && targetStatus == OrderStatus.COURIER_ARRIVED)
                        || (current == OrderStatus.COURIER_ARRIVED && targetStatus == OrderStatus.FINALIZING_DELIVERY)
                        || (current == OrderStatus.FINALIZING_DELIVERY && targetStatus == OrderStatus.COMPLETED);

        if (!validDeliveryTransition) {
            throw new BusinessRuleException(
                    "Transição de status inválida para entrega: " + current.name() + " -> " + targetStatus.name()
            );
        }

        if (targetStatus == OrderStatus.COMPLETED && order.getChannel() == OrderChannel.CASA) {
            String expectedCode = order.getDeliveryConfirmationCode();
            if (providedCode == null || providedCode.isBlank() || !providedCode.trim().equals(expectedCode)) {
                throw new BusinessRuleException("Código de confirmação de entrega inválido. Verifique os 4 dígitos com o cliente.");
            }
        }
    }

    private Integer resolveRoutePositionForTransition(Order order, OrderStatus targetStatus, Integer requestedRoutePosition) {
        if (order.getFulfillmentType() != FulfillmentType.DELIVERY) {
            return null;
        }
        if (targetStatus == OrderStatus.OUT_FOR_DELIVERY) {
            if (requestedRoutePosition != null) {
                return requestedRoutePosition;
            }
            return order.getRoutePosition() != null ? order.getRoutePosition() : 1;
        }
        return requestedRoutePosition;
    }

    private List<OrderItem> persistOrderItems(Order savedOrder, List<OrderItemDraft> drafts) {
        List<OrderItem> entities = drafts.stream()
                .map(d -> OrderItem.builder()
                        .order(savedOrder)
                        .primaryProductId(d.primary().getId())
                        .primaryProductNameSnapshot(d.primary().getName())
                        .primaryProductSkuSnapshot(d.primary().getSku())
                        .primaryProductCategorySnapshot(d.primary().getCategory())
                        .primaryProductPromotionalSnapshot(d.primary().isPromotional())
                        .secondHalfProductId(d.secondHalf() != null ? d.secondHalf().getId() : null)
                        .secondHalfProductNameSnapshot(d.secondHalf() != null ? d.secondHalf().getName() : null)
                        .secondHalfProductSkuSnapshot(d.secondHalf() != null ? d.secondHalf().getSku() : null)
                        .productCrustId(d.crust() != null ? d.crust().getId() : null)
                        .productCrustNameSnapshot(d.crust() != null ? d.crust().getName() : null)
                        .quantity(d.quantity())
                        .unitPrice(d.unitPrice())
                        .crustUnitPrice(d.crustUnitPrice())
                        .lineTotal(d.lineTotal())
                        .notes(d.notes())
                        .build())
                .toList();
        return orderItemRepository.saveAllAndFlush(entities);
    }

    List<OrderPayment> persistOrderPayments(Order savedOrder, List<OrderPaymentDraft> drafts, OffsetDateTime now) {
        if (drafts.isEmpty()) {
            return List.of();
        }
        List<OrderPayment> entities = drafts.stream()
                .map(d -> OrderPayment.builder()
                        .order(savedOrder)
                        .paymentPhase(d.paymentPhase())
                        .paymentMethod(d.paymentMethod())
                        .amount(d.amount())
                        .cashReceived(d.cashReceived())
                        .pixChangeAmount(d.pixChangeAmount())
                        .createdAt(now)
                        .build())
                .toList();
        return orderPaymentRepository.saveAllAndFlush(entities);
    }

    private void validateActiveOperator(UUID userId) {
        if (userId == null || userRepository.findByIdAndActiveTrue(userId).isEmpty()) {
            throw new ResourceNotFoundException(OPERATOR_NOT_FOUND_MESSAGE);
        }
    }

    private String generateDeliveryConfirmationCode() {
        return String.format("%04d", SECURE_RANDOM.nextInt(10_000));
    }

    private String resolveInitialHistoryNote(OrderType orderType, OrderStatus initialStatus) {
        if (orderType == OrderType.COURTESY) {
            return "Pedido de cortesia confirmado e enviado para a cozinha";
        }
        if (initialStatus == OrderStatus.AWAITING_PAYMENT) {
            return "Pedido criado — aguardando confirmação do pagamento online";
        }
        return "Pedido confirmado automaticamente e enviado para a cozinha";
    }

    private String defaultTransitionNote(OrderStatus status, Integer routePosition) {
        return switch (status) {
            case PREPARING -> "Pedido em produção na cozinha";
            case READY_FOR_PICKUP -> "Pedido pronto para retirada no balcão";
            case OUT_FOR_DELIVERY -> "Pedido saiu para entrega"
                    + (routePosition != null ? " (" + routePosition + "º da rota)" : "");
            case COURIER_ARRIVED -> "Entregador chegou ao local de entrega";
            case FINALIZING_DELIVERY -> "Pedido sendo finalizado pelo entregador (validação de código)";
            case COMPLETED -> "Pedido concluído com sucesso";
            default -> "Status atualizado para " + status.name();
        };
    }

    private String normalizePhone(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            throw new BusinessRuleException("O telefone do cliente é obrigatório");
        }
        String digits = rawPhone.replaceAll("\\D", "");
        if (digits.length() < MIN_PHONE_DIGITS || digits.length() > MAX_PHONE_DIGITS) {
            throw new BusinessRuleException("Informe um telefone válido com DDD (entre 8 e 15 dígitos)");
        }
        return digits;
    }

    private BigDecimal normalizeOptionalNonNegativeMoney(BigDecimal value) {
        if (value == null) {
            return ZERO_MONEY;
        }
        return normalizeNonNegativeMoney(value, "O valor monetário informado é inválido");
    }

    private BigDecimal normalizeNonNegativeMoney(BigDecimal value, String requiredMessage) {
        if (value == null) {
            throw new BusinessRuleException(requiredMessage);
        }
        if (value.stripTrailingZeros().scale() > 2) {
            throw new BusinessRuleException("Valores monetários aceitam no máximo 2 casas decimais");
        }
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleException("Valores monetários não podem ser negativos");
        }
        if (value.compareTo(MAX_MONEY) > 0) {
            throw new BusinessRuleException("O valor monetário informado excede o limite suportado");
        }
        return value.setScale(2, RoundingMode.UNNECESSARY);
    }

    private BigDecimal normalizePositiveMoney(BigDecimal value, String requiredMessage) {
        BigDecimal normalized = normalizeNonNegativeMoney(value, requiredMessage);
        if (normalized.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleException(requiredMessage);
        }
        return normalized;
    }

    private String sanitizeRequiredText(String rawValue, String errorMessage) {
        if (rawValue == null || rawValue.isBlank()) {
            throw new BusinessRuleException(errorMessage);
        }
        return rawValue.trim();
    }

    private String sanitizeOptionalText(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return null;
        }
        return rawValue.trim();
    }

    private String normalizeOptionalUpper(String rawValue) {
        String trimmed = sanitizeOptionalText(rawValue);
        return trimmed != null ? trimmed.toUpperCase(Locale.ROOT) : null;
    }

    private record OrderItemDraft(
            Product primary,
            Product secondHalf,
            ProductCrust crust,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal crustUnitPrice,
            BigDecimal lineTotal,
            String notes
    ) {
    }

    private record ResolvedItems(
            List<OrderItemDraft> drafts,
            BigDecimal itemsSubtotal,
            boolean hasPromotionalItems,
            boolean containsPausedItems
    ) {
    }

    private record ResolvedAmounts(
            BigDecimal deliveryFee,
            BigDecimal courierDeliveryFee,
            BigDecimal discountAmount,
            BigDecimal totalAmount
    ) {
    }

    record OrderPaymentDraft(
            PaymentPhase paymentPhase,
            PaymentMethod paymentMethod,
            BigDecimal amount,
            BigDecimal cashReceived,
            BigDecimal pixChangeAmount
    ) {
    }

    private record ResolvedPaymentSetup(
            PaymentStatus paymentStatus,
            String paymentGateway,
            String externalPaymentId,
            List<OrderPaymentDraft> payments
    ) {
    }
}