package com.rmtekton.foodcore.api.order;

import com.rmtekton.foodcore.domain.catalog.ProductBaseDetails;
import com.rmtekton.foodcore.domain.catalog.ProductBaseService;
import com.rmtekton.foodcore.domain.catalog.ProductCategory;
import com.rmtekton.foodcore.domain.catalog.ProductCrustDetails;
import com.rmtekton.foodcore.domain.catalog.ProductCrustService;
import com.rmtekton.foodcore.domain.catalog.ProductDetails;
import com.rmtekton.foodcore.domain.catalog.ProductService;
import com.rmtekton.foodcore.domain.catalog.RecipeIngredientInput;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemService;
import com.rmtekton.foodcore.domain.stock.StockMovementService;
import com.rmtekton.foodcore.domain.stock.StockMovementType;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolService;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.domain.store.StoreService;
import com.rmtekton.foodcore.domain.user.User;
import com.rmtekton.foodcore.domain.user.UserRepository;
import com.rmtekton.foodcore.domain.user.UserService;
import jakarta.servlet.Filter;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.payment-webhook.token=e2e-asaas-secret-2026")
class OrderEndToEndIntegrationTest {

    private static final String WEBHOOK_TOKEN = "e2e-asaas-secret-2026";
    private static final Pattern ID_PATTERN = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");
    private static final Pattern ORDER_ID_PATTERN = Pattern.compile("\"orderId\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");
    private static final Pattern TRACKING_TOKEN_PATTERN = Pattern.compile("\"trackingToken\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");
    private static final Pattern CONFIRMATION_CODE_PATTERN = Pattern.compile("\"deliveryConfirmationCode\"\\s*:\\s*\"(\\d{4})\"");

    private final WebApplicationContext webApplicationContext;
    private final Filter springSecurityFilterChain;
    private final UserService userService;
    private final UserRepository userRepository;
    private final StockPoolService stockPoolService;
    private final StoreService storeService;
    private final StockItemService stockItemService;
    private final StockMovementService stockMovementService;
    private final ProductBaseService productBaseService;
    private final ProductService productService;
    private final ProductCrustService productCrustService;
    private final JdbcTemplate jdbcTemplate;

    private MockMvc mockMvc;
    private final List<UUID> createdPoolIds = new ArrayList<>();
    private final List<String> createdEmails = new ArrayList<>();

    OrderEndToEndIntegrationTest(
            WebApplicationContext webApplicationContext,
            @Qualifier("springSecurityFilterChain") Filter springSecurityFilterChain,
            UserService userService,
            UserRepository userRepository,
            StockPoolService stockPoolService,
            StoreService storeService,
            StockItemService stockItemService,
            StockMovementService stockMovementService,
            ProductBaseService productBaseService,
            ProductService productService,
            ProductCrustService productCrustService,
            JdbcTemplate jdbcTemplate
    ) {
        this.webApplicationContext = webApplicationContext;
        this.springSecurityFilterChain = springSecurityFilterChain;
        this.userService = userService;
        this.userRepository = userRepository;
        this.stockPoolService = stockPoolService;
        this.storeService = storeService;
        this.stockItemService = stockItemService;
        this.stockMovementService = stockMovementService;
        this.productBaseService = productBaseService;
        this.productService = productService;
        this.productCrustService = productCrustService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilters(springSecurityFilterChain)
                .build();
    }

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

        for (String email : createdEmails) {
            jdbcTemplate.update("DELETE FROM users WHERE email = ?", email);
        }
        createdEmails.clear();
    }

    @Test
    @DisplayName("Fluxo Completo CASA Online: checkout público idempotente, webhook Asaas, ciclo de entrega com rastreio/mapa ao vivo, baixa única de estoque e validação de 4 dígitos")
    void shouldExecuteFullPublicOnlineOrderWebhookDeliveryAndStockDeductionFlow() throws Exception {
        TestScenario s = createScenario();
        String customerIp = uniqueTestIp();
        String webhookIp = uniqueTestIp();
        String operatorIp = uniqueTestIp();
        String idempotencyKey = "checkout-e2e-" + UUID.randomUUID();
        String externalPayId = "pay_asaas_e2e_" + UUID.randomUUID().toString().substring(0, 8);

        // 1) Checkout público (meio-a-meio 50.00 + 60.00 = 55.00 + borda 12.00 = 67.00 + frete 8.00 = 75.00) -> 201 Created
        String checkoutPayload = """
                {
                  "fulfillmentType": "DELIVERY",
                  "onlinePayment": true,
                  "paymentGateway": "ASAAS",
                  "externalPaymentId": "%s",
                  "customerName": "Ana Beatriz",
                  "customerPhone": "(81) 99999-4321",
                  "deliveryAddress": "Av. Bernardo Vieira de Melo, 2100",
                  "deliveryNeighborhood": "Piedade",
                  "deliveryFee": 8.00,
                  "couponCode": "DIADOSNAMORADOS",
                  "items": [
                    {
                      "primaryProductId": "%s",
                      "secondHalfProductId": "%s",
                      "productCrustId": "%s",
                      "quantity": 1,
                      "notes": "Bem assada"
                    }
                  ],
                  "payments": [
                    {"paymentMethod": "PIX", "amount": 75.00}
                  ]
                }
                """.formatted(externalPayId, s.calabresaId(), s.camaraoId(), s.crustId());

        MvcResult createdRes = mockMvc.perform(post("/api/v1/public/stores/{storeCode}/orders", s.store().getCode())
                        .with(remoteIp(customerIp))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AWAITING_PAYMENT"))
                .andExpect(jsonPath("$.paymentStatus").value("AWAITING_ONLINE_PAYMENT"))
                .andExpect(jsonPath("$.itemsSubtotal").value(67.00))
                .andExpect(jsonPath("$.deliveryFee").value(8.00))
                .andExpect(jsonPath("$.totalAmount").value(75.00))
                .andExpect(jsonPath("$.liveMapAvailable").value(false))
                .andExpect(jsonPath("$.statusHistory", hasSize(1)))
                .andReturn();

        String createdBody = createdRes.getResponse().getContentAsString();
        String trackingToken = extractRegex(TRACKING_TOKEN_PATTERN, createdBody, "trackingToken");
        String confirmationCode = extractRegex(CONFIRMATION_CODE_PATTERN, createdBody, "deliveryConfirmationCode");
        // Vitrine pública não pode vazar campos internos
        assertThat(createdBody).doesNotContain("stockPoolId").doesNotContain("courierDeliveryFee");

        // 2) Reenvio com a mesma Idempotency-Key -> 200 OK com mesmo trackingToken
        mockMvc.perform(post("/api/v1/public/stores/{storeCode}/orders", s.store().getCode())
                        .with(remoteIp(customerIp))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(checkoutPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trackingToken").value(trackingToken));

        // 3) Webhook sem token válido -> 401 Unauthorized
        mockMvc.perform(post("/api/v1/webhooks/payments/asaas")
                        .with(remoteIp(webhookIp))
                        .header("asaas-access-token", "token-invalido")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"externalPaymentId": "%s"}
                                """.formatted(externalPayId)))
                .andExpect(status().isUnauthorized());

        // 4) Webhook Asaas autenticado -> promove AWAITING_PAYMENT -> CONFIRMED + PAID
        MvcResult webhookRes = mockMvc.perform(post("/api/v1/webhooks/payments/asaas")
                        .with(remoteIp(webhookIp))
                        .header("asaas-access-token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"externalPaymentId": "%s"}
                                """.formatted(externalPayId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.alreadyProcessed").value(false))
                .andReturn();

        String orderId = extractRegex(ORDER_ID_PATTERN, webhookRes.getResponse().getContentAsString(), "orderId");

        // 4.1) Reenvio duplicado do webhook -> 200 OK com alreadyProcessed = true
        mockMvc.perform(post("/api/v1/webhooks/payments/asaas")
                        .with(remoteIp(webhookIp))
                        .header("X-Webhook-Token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"externalPaymentId": "%s"}
                                """.formatted(externalPayId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alreadyProcessed").value(true));

        // 5) Jornada completa até entrega + rastreio público + baixa consolidada única de estoque
        mockMvc.perform(patch("/api/v1/orders/{orderId}/status", orderId)
                        .cookie(s.userCookie())
                        .with(remoteIp(operatorIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "PREPARING"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockDeducted").value(false));

        // Sai para entrega como 2º da rota -> baixa estoque consolidada, mas liveMapAvailable continua false
        mockMvc.perform(patch("/api/v1/orders/{orderId}/status", orderId)
                        .cookie(s.userCookie())
                        .with(remoteIp(operatorIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "OUT_FOR_DELIVERY", "routePosition": 2}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockDeducted").value(true))
                .andExpect(jsonPath("$.routePosition").value(2))
                .andExpect(jsonPath("$.liveMapAvailable").value(false));

        // Vira o 1º da rota -> libera mapa ao vivo no link público
        mockMvc.perform(patch("/api/v1/orders/{orderId}/status", orderId)
                        .cookie(s.userCookie())
                        .with(remoteIp(operatorIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "OUT_FOR_DELIVERY", "routePosition": 1}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.liveMapAvailable").value(true));

        mockMvc.perform(get("/api/v1/public/orders/{trackingToken}", trackingToken)
                        .with(remoteIp(customerIp)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OUT_FOR_DELIVERY"))
                .andExpect(jsonPath("$.routePosition").value(1))
                .andExpect(jsonPath("$.liveMapAvailable").value(true));

        // COURIER_ARRIVED -> FINALIZING_DELIVERY -> tentativa com código errado (422) -> código certo (200)
        mockMvc.perform(patch("/api/v1/orders/{orderId}/status", orderId)
                        .cookie(s.userCookie())
                        .with(remoteIp(operatorIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "COURIER_ARRIVED"}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/orders/{orderId}/status", orderId)
                        .cookie(s.userCookie())
                        .with(remoteIp(operatorIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "FINALIZING_DELIVERY"}
                                """))
                .andExpect(status().isOk());

        String wrongCode = confirmationCode.equals("0000") ? "9999" : "0000";
        mockMvc.perform(patch("/api/v1/orders/{orderId}/status", orderId)
                        .cookie(s.userCookie())
                        .with(remoteIp(operatorIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "COMPLETED", "deliveryConfirmationCode": "%s"}
                                """.formatted(wrongCode)))
                .andExpect(status().is(422));

        mockMvc.perform(patch("/api/v1/orders/{orderId}/status", orderId)
                        .cookie(s.userCookie())
                        .with(remoteIp(operatorIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "COMPLETED", "deliveryConfirmationCode": "%s"}
                                """.formatted(confirmationCode)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.pendingAccounting").value(false));

        // 6) Filtros de cluster: buscar por 2ª metade (Camarão), bairro e cupom encontra exatamente este pedido
        mockMvc.perform(get("/api/v1/orders")
                        .cookie(s.userCookie())
                        .with(remoteIp(operatorIp))
                        .param("storeId", s.store().getId().toString())
                        .param("productId", s.camaraoId().toString())
                        .param("deliveryNeighborhood", "piedade")
                        .param("couponCode", "diadosnamorados")
                        .param("customerPhone", "(81) 99999-4321"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(orderId));
    }

    @Test
    @DisplayName("Antifraude em Rota, Prestação de Contas com Troca na Porta (Split + Troco PIX), Cortesias (Pizzas + Fretes), Marketplaces e RBAC")
    void shouldEnforceAntifraudAccountingCourtesySummaryMarketplacesAndRbac() throws Exception {
        TestScenario s = createScenario();
        String adminIp = uniqueTestIp();
        String userIp = uniqueTestIp();
        String publicIp = uniqueTestIp();

        // 0) Rotas internas bloqueiam anônimo (401); resumo de cortesias bloqueia ROLE_USER (403)
        mockMvc.perform(get("/api/v1/orders").with(remoteIp(publicIp)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/orders/courtesy-summary")
                        .cookie(s.userCookie())
                        .with(remoteIp(userIp)))
                .andExpect(status().isForbidden());

        // 1) Pedido CASA pago na entrega (planejado CREDIT_CARD 50.00) -> conclui entrega -> pendingAccounting=true
        //    Na prestação de contas, cliente mudou na porta para PIX 42.00 + CASH 8.00 (nota 10.00 -> troco PIX 2.00)
        MvcResult payOnDeliveryRes = mockMvc.perform(post("/api/v1/stores/{storeId}/orders", s.store().getId())
                        .cookie(s.userCookie())
                        .with(remoteIp(userIp))
                        .header("Idempotency-Key", "split-door-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channel": "CASA",
                                  "fulfillmentType": "PICKUP",
                                  "customerName": "Roberto Lima",
                                  "customerPhone": "81988881111",
                                  "items": [
                                    {"primaryProductId": "%s", "quantity": 1}
                                  ],
                                  "payments": [
                                    {"paymentMethod": "CREDIT_CARD", "amount": 50.00}
                                  ]
                                }
                                """.formatted(s.calabresaId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentStatus").value("PAY_ON_DELIVERY"))
                .andReturn();

        String splitOrderId = extractRegex(ID_PATTERN, payOnDeliveryRes.getResponse().getContentAsString(), "id");

        mockMvc.perform(patch("/api/v1/orders/{id}/status", splitOrderId)
                        .cookie(s.userCookie()).with(remoteIp(userIp))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"PREPARING\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/orders/{id}/status", splitOrderId)
                        .cookie(s.userCookie()).with(remoteIp(userIp))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"READY_FOR_PICKUP\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/orders/{id}/status", splitOrderId)
                        .cookie(s.userCookie()).with(remoteIp(userIp))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"COMPLETED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockDeducted").value(true))
                .andExpect(jsonPath("$.pendingAccounting").value(true));

        // Operador (ROLE_USER) faz prestação de contas com alteração real na porta (42.00 PIX + 8.00 CASH com nota 10.00 -> 2.00 PIX troco)
        mockMvc.perform(post("/api/v1/orders/{id}/payment-confirmations", splitOrderId)
                        .cookie(s.userCookie())
                        .with(remoteIp(userIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "confirmAsPlanned": false,
                                  "payments": [
                                    {"paymentMethod": "PIX", "amount": 42.00},
                                    {"paymentMethod": "CASH", "amount": 8.00, "cashReceived": 10.00}
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PAID"))
                .andExpect(jsonPath("$.pendingAccounting").value(false))
                .andExpect(jsonPath("$.payments", hasSize(3)))
                .andExpect(jsonPath("$.payments[?(@.paymentPhase == 'CONFIRMED' && @.paymentMethod == 'PIX' && @.amount == 42.00)]", hasSize(1)))
                .andExpect(jsonPath("$.payments[?(@.paymentPhase == 'CONFIRMED' && @.paymentMethod == 'CASH' && @.amount == 8.00 && @.cashReceived == 10.00 && @.pixChangeAmount == 2.00)]", hasSize(1)));

        // ROLE_USER não pode estornar (403); ADMIN pode marcar REFUNDED manualmente (200)
        mockMvc.perform(patch("/api/v1/orders/{id}/payment-status", splitOrderId)
                        .cookie(s.userCookie())
                        .with(remoteIp(userIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"paymentStatus": "REFUNDED", "reason": "Tentativa USER"}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/orders/{id}/payment-status", splitOrderId)
                        .cookie(s.adminCookie())
                        .with(remoteIp(adminIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"paymentStatus": "REFUNDED", "reason": "Estorno autorizado pelo gestor"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("REFUNDED"));

        // 2) Antifraude: cliente solicita cancelamento pelo link -> loja efetiva (força CUSTOMER) -> motoboy barrado na entrega
        MvcResult cancelFlowRes = mockMvc.perform(post("/api/v1/public/stores/{storeCode}/orders", s.store().getCode())
                        .with(remoteIp(publicIp))
                        .header("Idempotency-Key", "cancel-flow-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fulfillmentType": "DELIVERY",
                                  "customerName": "Lucas Souza",
                                  "customerPhone": "81977772222",
                                  "deliveryAddress": "Rua Prazeres, 88",
                                  "deliveryNeighborhood": "Prazeres",
                                  "deliveryFee": 6.00,
                                  "items": [{"primaryProductId": "%s", "quantity": 1}],
                                  "payments": [{"paymentMethod": "PIX", "amount": 56.00}]
                                }
                                """.formatted(s.calabresaId())))
                .andExpect(status().isCreated())
                .andReturn();

        String cancelTrackingToken = extractRegex(TRACKING_TOKEN_PATTERN, cancelFlowRes.getResponse().getContentAsString(), "trackingToken");
        String cancelCode = extractRegex(CONFIRMATION_CODE_PATTERN, cancelFlowRes.getResponse().getContentAsString(), "deliveryConfirmationCode");

        // Cliente abre solicitação pelo link -> status segue CONFIRMED (nunca cancela nem estorna sozinho)
        mockMvc.perform(post("/api/v1/public/orders/{trackingToken}/cancellation-request", cancelTrackingToken)
                        .with(remoteIp(publicIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason": "Precisei sair de casa"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.cancellationRequestStatus").value("PENDING"));

        // Recupera ID interno pelo filtro de telefone
        MvcResult listCancelRes = mockMvc.perform(get("/api/v1/orders")
                        .cookie(s.userCookie())
                        .with(remoteIp(userIp))
                        .param("storeId", s.store().getId().toString())
                        .param("customerPhone", "81977772222"))
                .andExpect(status().isOk())
                .andReturn();
        String cancelOrderId = extractRegex(ID_PATTERN, listCancelRes.getResponse().getContentAsString(), "id");

        // Loja efetiva cancelamento -> origem forçada CUSTOMER automaticamente
        mockMvc.perform(post("/api/v1/orders/{id}/cancel", cancelOrderId)
                        .cookie(s.userCookie())
                        .with(remoteIp(userIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "cancellationCategory": "CUSTOMER_REQUEST",
                                  "cancellationReason": "Cliente confirmou cancelamento"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledBy").value("CUSTOMER"))
                .andExpect(jsonPath("$.cancellationRequestStatus").value("APPROVED"));

        // Motoboy tenta concluir entrega na porta -> bloqueado com aviso para retornar com a pizza
        mockMvc.perform(patch("/api/v1/orders/{id}/status", cancelOrderId)
                        .cookie(s.userCookie())
                        .with(remoteIp(userIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "COMPLETED", "deliveryConfirmationCode": "%s"}
                                """.formatted(cancelCode)))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.message").value("Pedido cancelado pelo cliente — não entregue e retorne com o pedido para a base"));

        // 3) Cortesia: sem courtesyConfirmed -> 422; com courtesyConfirmed=true -> 201 + resumo de investimento (pizzas + fretes)
        mockMvc.perform(post("/api/v1/stores/{storeId}/orders", s.store().getId())
                        .cookie(s.userCookie())
                        .with(remoteIp(userIp))
                        .header("Idempotency-Key", "courtesy-fail-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channel": "CASA",
                                  "orderType": "COURTESY",
                                  "fulfillmentType": "DELIVERY",
                                  "customerName": "Influenciador",
                                  "customerPhone": "81966665555",
                                  "deliveryAddress": "Av. Boa Viagem, 900",
                                  "deliveryNeighborhood": "Boa Viagem",
                                  "courierDeliveryFee": 10.00,
                                  "courtesyConfirmed": false,
                                  "courtesyReason": "Divulgação Reels",
                                  "items": [{"primaryProductId": "%s", "quantity": 1}]
                                }
                                """.formatted(s.calabresaId())))
                .andExpect(status().is(422));

        MvcResult courtesyRes = mockMvc.perform(post("/api/v1/stores/{storeId}/orders", s.store().getId())
                        .cookie(s.userCookie())
                        .with(remoteIp(userIp))
                        .header("Idempotency-Key", "courtesy-ok-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channel": "CASA",
                                  "orderType": "COURTESY",
                                  "fulfillmentType": "DELIVERY",
                                  "customerName": "Influenciador",
                                  "customerPhone": "81966665555",
                                  "deliveryAddress": "Av. Boa Viagem, 900",
                                  "deliveryNeighborhood": "Boa Viagem",
                                  "courierDeliveryFee": 10.00,
                                  "courtesyConfirmed": true,
                                  "courtesyReason": "Divulgação Reels",
                                  "items": [{"primaryProductId": "%s", "quantity": 2}]
                                }
                                """.formatted(s.calabresaId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentStatus").value("WAIVED"))
                .andExpect(jsonPath("$.itemsSubtotal").value(100.00))
                .andExpect(jsonPath("$.deliveryFee").value(0.00))
                .andExpect(jsonPath("$.courierDeliveryFee").value(10.00))
                .andExpect(jsonPath("$.totalAmount").value(0.00))
                .andReturn();

        String courtesyOrderId = extractRegex(ID_PATTERN, courtesyRes.getResponse().getContentAsString(), "id");
        mockMvc.perform(patch("/api/v1/orders/{id}/status", courtesyOrderId)
                        .cookie(s.userCookie()).with(remoteIp(userIp))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"PREPARING\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/v1/orders/{id}/status", courtesyOrderId)
                        .cookie(s.userCookie()).with(remoteIp(userIp))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\": \"OUT_FOR_DELIVERY\", \"routePosition\": 1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockDeducted").value(true));

        // Confirma que a baixa no extrato foi gravada como COURTESY
        String movementTypeInDb = jdbcTemplate.queryForObject(
                "SELECT DISTINCT movement_type FROM stock_movements WHERE order_id = ?",
                String.class,
                UUID.fromString(courtesyOrderId)
        );
        assertThat(movementTypeInDb).isEqualTo("COURTESY");

        // ADMIN consulta resumo consolidado de cortesias: R$ 100.00 pizzas + R$ 10.00 frete = R$ 110.00 investimento total
        mockMvc.perform(get("/api/v1/orders/courtesy-summary")
                        .cookie(s.adminCookie())
                        .with(remoteIp(adminIp))
                        .param("storeId", s.store().getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.courtesyOrderCount").value(1))
                .andExpect(jsonPath("$.totalItemsValue").value(100.00))
                .andExpect(jsonPath("$.totalCourierDeliveryCost").value(10.00))
                .andExpect(jsonPath("$.totalCourtesyInvestment").value(110.00));

        // 4) Marketplaces: pausa Camarão -> iFood aceita item pausado herdando orderNumber; 99Food rejeita troco (422)
        productService.updateAvailability(s.pool().getId(), s.camaraoId(), false);

        mockMvc.perform(post("/api/v1/stores/{storeId}/orders", s.store().getId())
                        .cookie(s.adminCookie())
                        .with(remoteIp(adminIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channel": "IFOOD",
                                  "fulfillmentType": "DELIVERY",
                                  "externalOrderId": "ifood-e2e-%s",
                                  "marketplaceOrderNumber": "7412",
                                  "customerName": "Cliente iFood",
                                  "customerPhone": "81955554444",
                                  "deliveryAddress": "Rua Setúbal, 50",
                                  "deliveryNeighborhood": "Boa Viagem",
                                  "deliveryFee": 9.00,
                                  "courierDeliveryFee": 9.00,
                                  "marketplaceTotalAmount": 79.00,
                                  "items": [
                                    {"primaryProductId": "%s", "quantity": 1, "marketplaceUnitPrice": 70.00}
                                  ],
                                  "payments": [
                                    {"paymentMethod": "ONLINE_MARKETPLACE", "amount": 79.00}
                                  ]
                                }
                                """.formatted(UUID.randomUUID(), s.camaraoId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.channel").value("IFOOD"))
                .andExpect(jsonPath("$.orderNumber").value("7412"))
                .andExpect(jsonPath("$.containsPausedItems").value(true))
                .andExpect(jsonPath("$.paymentStatus").value("PAID"));

        mockMvc.perform(post("/api/v1/stores/{storeId}/orders", s.store().getId())
                        .cookie(s.adminCookie())
                        .with(remoteIp(adminIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "channel": "99FOOD",
                                  "fulfillmentType": "DELIVERY",
                                  "externalOrderId": "99food-e2e-%s",
                                  "marketplaceOrderNumber": "9988",
                                  "customerName": "Cliente 99Food",
                                  "customerPhone": "81944443333",
                                  "deliveryAddress": "Rua Recife, 10",
                                  "deliveryNeighborhood": "Candeias",
                                  "marketplaceTotalAmount": 50.00,
                                  "items": [
                                    {"primaryProductId": "%s", "quantity": 1, "marketplaceUnitPrice": 50.00}
                                  ],
                                  "payments": [
                                    {"paymentMethod": "CASH", "amount": 50.00, "cashReceived": 60.00}
                                  ]
                                }
                                """.formatted(UUID.randomUUID(), s.calabresaId())))
                .andExpect(status().is(422));
    }

    private TestScenario createScenario() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminEmail = "admin-order-e2e-" + suffix + "@rmtekton.com";
        String userEmail = "user-order-e2e-" + suffix + "@rmtekton.com";
        createdEmails.add(adminEmail);
        createdEmails.add(userEmail);

        userService.ensureAdminExists("Admin E2E", adminEmail, "AdminSenha2026");
        User admin = userRepository.findByEmailAndActiveTrue(adminEmail).orElseThrow();
        userService.register("Operador E2E", userEmail, "UserSenha2026");

        Cookie adminCookie = loginAndExtractCookie(adminEmail, "AdminSenha2026", uniqueTestIp());
        Cookie userCookie = loginAndExtractCookie(userEmail, "UserSenha2026", uniqueTestIp());

        StockPool pool = stockPoolService.create("Pool Order E2E " + suffix, "E2E Slice 4A");
        createdPoolIds.add(pool.getId());

        Store store = storeService.create(
                "Bella E2E " + suffix,
                "BELLA-E2E-" + suffix,
                pool.getId(),
                "https://www.ifood.com.br/delivery/recife-pe/bella-pizza"
        );

        StockItem cheese = stockItemService.create(pool.getId(), "Mussarela E2E", "MUSS-E-" + suffix, StockUnitOfMeasure.KG, new BigDecimal("1.000"), null);
        StockItem box = stockItemService.create(pool.getId(), "Caixa G E2E", "CX-E-" + suffix, StockUnitOfMeasure.UNIT, new BigDecimal("5.000"), null);
        StockItem catupiry = stockItemService.create(pool.getId(), "Catupiry E2E", "CAT-E-" + suffix, StockUnitOfMeasure.KG, new BigDecimal("0.500"), null);

        stockMovementService.registerMovement(pool.getId(), cheese.getId(), null, admin.getId(), StockMovementType.RESTOCK, new BigDecimal("10.000"), "Carga E2E");
        stockMovementService.registerMovement(pool.getId(), box.getId(), null, admin.getId(), StockMovementType.RESTOCK, new BigDecimal("50.000"), "Carga E2E");
        stockMovementService.registerMovement(pool.getId(), catupiry.getId(), null, admin.getId(), StockMovementType.RESTOCK, new BigDecimal("5.000"), "Carga E2E");

        ProductBaseDetails base = productBaseService.create(
                pool.getId(),
                "Pizza Grande E2E",
                "PIZ-G-E-" + suffix,
                true,
                List.of(RecipeIngredientInput.builder().stockItemId(box.getId()).quantity(new BigDecimal("1.000")).build())
        );

        ProductDetails calabresa = productService.create(
                pool.getId(),
                base.getBase().getId(),
                "Calabresa G",
                "CAL-E-" + suffix,
                ProductCategory.SAVORY_PIZZA,
                "Calabresa",
                null,
                new BigDecimal("50.00"),
                true,
                false,
                List.of(RecipeIngredientInput.builder().stockItemId(cheese.getId()).quantity(new BigDecimal("0.250")).build())
        );

        ProductDetails camarao = productService.create(
                pool.getId(),
                base.getBase().getId(),
                "Camarão c/ Cream Cheese",
                "CAM-E-" + suffix,
                ProductCategory.SAVORY_PIZZA,
                "Camarão",
                null,
                new BigDecimal("60.00"),
                true,
                false,
                List.of(RecipeIngredientInput.builder().stockItemId(cheese.getId()).quantity(new BigDecimal("0.300")).build())
        );

        ProductCrustDetails crust = productCrustService.create(
                pool.getId(),
                base.getBase().getId(),
                "Borda Catupiry",
                "BORDA-CAT-E-" + suffix,
                "Catupiry original",
                new BigDecimal("12.00"),
                List.of(RecipeIngredientInput.builder().stockItemId(catupiry.getId()).quantity(new BigDecimal("0.150")).build())
        );

        return new TestScenario(pool, store, calabresa.getProduct().getId(), camarao.getProduct().getId(), crust.getCrust().getId(), adminCookie, userCookie);
    }

    private Cookie loginAndExtractCookie(String email, String password, String ip) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "%s"}
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();

        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).isNotNull().contains("access_token=");
        String tokenValue = setCookie.split(";", 2)[0].substring("access_token=".length());
        return new Cookie("access_token", tokenValue);
    }

    private String extractRegex(Pattern pattern, String body, String fieldName) {
        Matcher matcher = pattern.matcher(body);
        assertThat(matcher.find()).as("Campo '" + fieldName + "' ausente no JSON: " + body).isTrue();
        return matcher.group(1);
    }

    private String uniqueTestIp() {
        int octet3 = ThreadLocalRandom.current().nextInt(1, 250);
        int octet4 = ThreadLocalRandom.current().nextInt(1, 250);
        return "10.254." + octet3 + "." + octet4;
    }

    private RequestPostProcessor remoteIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    private record TestScenario(
            StockPool pool,
            Store store,
            UUID calabresaId,
            UUID camaraoId,
            UUID crustId,
            Cookie adminCookie,
            Cookie userCookie
    ) {
    }
}