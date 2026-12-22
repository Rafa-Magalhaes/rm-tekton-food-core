package com.rmtekton.foodcore.api.stock;

import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemService;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolService;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import com.rmtekton.foodcore.domain.user.User;
import com.rmtekton.foodcore.domain.user.UserRepository;
import com.rmtekton.foodcore.domain.user.UserService;
import jakarta.servlet.Filter;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class MultiStoreAndStockPoolEndToEndIntegrationTest {

    private static final Pattern ID_FIELD_PATTERN = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private StockPoolService stockPoolService;

    @Autowired
    private StockItemService stockItemService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MockMvc mockMvc;
    private final List<UUID> createdPoolIds = new ArrayList<>();
    private final List<String> createdEmails = new ArrayList<>();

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
    @DisplayName("Deve retornar 401 para anônimo, liberar somente leitura de StockPool/StockItem para ROLE_USER e bloquear escrita, lojas e movimentações com 403")
    void shouldEnforcePermissionsForAnonymousAndRegularUserAcrossSlice2Endpoints() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String userEmail = "user-slice2-" + suffix + "@rmtekton.com";
        createdEmails.add(userEmail);
        userService.register("Operador Cozinha", userEmail, "SenhaUser2026");

        StockPool pool = stockPoolService.create("Pool Leitura USER " + suffix, "Visível para equipe");
        createdPoolIds.add(pool.getId());
        StockItem item = stockItemService.create(
                pool.getId(), "Mussarela Leitura", "MUSS-RO-" + suffix,
                StockUnitOfMeasure.KG, new BigDecimal("2.000"), new BigDecimal("4.000")
        );

        String ip = uniqueTestIp();
        Cookie userCookie = loginAndExtractCookie(userEmail, "SenhaUser2026", ip);
        UUID randomStoreId = UUID.randomUUID();

        // 1) Anônimo -> 401 Unauthorized
        mockMvc.perform(get("/api/v1/stock-pools").with(remoteIp(ip)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/v1/stores").with(remoteIp(ip)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/items", pool.getId()).with(remoteIp(ip)))
                .andExpect(status().isUnauthorized());

        // 2) ROLE_USER autenticado -> leitura liberada (200 OK) em StockPool e StockItem
        mockMvc.perform(get("/api/v1/stock-pools").cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}", pool.getId()).cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(pool.getId().toString()));

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/items", pool.getId()).cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(item.getId().toString()))
                .andExpect(jsonPath("$[0].healthStatus").value("BELOW_MINIMUM"));

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/items/{itemId}", pool.getId(), item.getId())
                        .cookie(userCookie)
                        .with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.packageQuantity").value(4.0));

        // 3) ROLE_USER autenticado -> 403 Forbidden em escrita de StockPool/StockItem, em todas as rotas de Store e em todo StockMovement
        mockMvc.perform(post("/api/v1/stock-pools")
                        .cookie(userCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pool Proibido", "description": "Tentativa USER"}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("Acesso negado. Você não tem permissão para realizar esta operação."));

        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}", pool.getId())
                        .cookie(userCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Pool Editado USER", "description": "Proibido"}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}", pool.getId()).cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items", pool.getId())
                        .cookie(userCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Insumo Proibido", "sku": "PROIB-01", "unitOfMeasure": "KG", "minimumQuantity": 1.000}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/items/{itemId}", pool.getId(), item.getId())
                        .cookie(userCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Mussarela Alterada", "sku": "MUSS-RO-%s", "unitOfMeasure": "KG", "minimumQuantity": 0.000}
                                """.formatted(suffix)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}/items/{itemId}", pool.getId(), item.getId())
                        .cookie(userCookie)
                        .with(remoteIp(ip)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/stores").cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/stores")
                        .cookie(userCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Loja Proibida", "code": "PROIBIDA", "stockPoolId": "%s"}
                                """.formatted(pool.getId())))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/stores/{id}", randomStoreId).cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", pool.getId(), item.getId())
                        .cookie(userCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "RESTOCK", "quantity": 5.000, "reason": "Tentativa USER"}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", pool.getId(), item.getId())
                        .cookie(userCookie)
                        .with(remoteIp(ip)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Deve executar ciclo completo Multi-Loja + StockPool + Saldo Negativo + Bloqueios Anti-XSS/Enum/SoftDelete como ROLE_ADMIN")
    void shouldExecuteFullMultiStoreAndStockLifecycleAsAdmin() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminEmail = "admin-slice2-" + suffix + "@rmtekton.com";
        createdEmails.add(adminEmail);
        userService.ensureAdminExists("Admin Pizzaria", adminEmail, "SenhaAdmin2026");
        User adminUser = userRepository.findByEmailAndActiveTrue(adminEmail).orElseThrow();

        String ip = uniqueTestIp();
        Cookie adminCookie = loginAndExtractCookie(adminEmail, "SenhaAdmin2026", ip);

        // 1) Bloqueio Anti-XSS no cadastro de StockPool -> 400
        mockMvc.perform(post("/api/v1/stock-pools")
                        .cookie(adminCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "<script>alert(1)</script>", "description": "XSS"}
                                """))
                .andExpect(status().isBadRequest());

        // 2) Criar StockPool válido -> 201
        MvcResult poolResult = mockMvc.perform(post("/api/v1/stock-pools")
                        .cookie(adminCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Cozinha E2E %s", "description": "Compartilhada"}
                                """.formatted(suffix)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Cozinha E2E " + suffix))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();

        UUID poolId = extractId(poolResult);
        createdPoolIds.add(poolId);

        // 3) Criar 2 lojas no mesmo StockPool (ADR-004) -> 201
        MvcResult storeAResult = mockMvc.perform(post("/api/v1/stores")
                        .cookie(adminCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Bella Pizza E2E", "code": "bella-e2e-%s", "stockPoolId": "%s"}
                                """.formatted(suffix, poolId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(("BELLA-E2E-" + suffix).toUpperCase()))
                .andExpect(jsonPath("$.stockPoolId").value(poolId.toString()))
                .andReturn();
        UUID storeAId = extractId(storeAResult);

        MvcResult storeBResult = mockMvc.perform(post("/api/v1/stores")
                        .cookie(adminCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "TB Pizza E2E", "code": "tb-e2e-%s", "stockPoolId": "%s"}
                                """.formatted(suffix, poolId)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID storeBId = extractId(storeBResult);

        // Listar lojas filtrando por stockPoolId (sem LazyInitializationException)
        mockMvc.perform(get("/api/v1/stores")
                        .param("stockPoolId", poolId.toString())
                        .cookie(adminCookie)
                        .with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // 4) Bloquear enum inválido na criação de insumo -> 4xx
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items", poolId)
                        .cookie(adminCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Mussarela", "sku": "MUSS-%s", "unitOfMeasure": "TONELADA", "minimumQuantity": 2.000}
                                """.formatted(suffix)))
                .andExpect(status().is4xxClientError())
                .andExpect(jsonPath("$.message").value("Unidade de medida inválida. Valores aceitos: KG, G, L, ML, UNIT"));

        // 5) Criar insumo válido (saldo nasce 0.000, belowMinimum=true, healthStatus=BELOW_MINIMUM) -> 201
        MvcResult itemResult = mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items", poolId)
                        .cookie(adminCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Mussarela Ralada", "sku": "muss-%s", "unitOfMeasure": "kg", "minimumQuantity": 2.000}
                                """.formatted(suffix)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value(("MUSS-" + suffix).toUpperCase()))
                .andExpect(jsonPath("$.currentQuantity").value(0.0))
                .andExpect(jsonPath("$.belowMinimum").value(true))
                .andExpect(jsonPath("$.healthStatus").value("BELOW_MINIMUM"))
                .andReturn();
        UUID itemId = extractId(itemResult);

        // 6) Reposição (+1.000) -> 201
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolId, itemId)
                        .cookie(adminCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "RESTOCK", "quantity": 1.000, "reason": "Compra NF 101"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.performedByUserId").value(adminUser.getId().toString()))
                .andExpect(jsonPath("$.balanceBefore").value(0.0))
                .andExpect(jsonPath("$.balanceAfter").value(1.0));

        // 7) Baixa por venda excedendo saldo (-2.500 -> saldo final -1.500, ADR-003 não-bloqueante) -> 201
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolId, itemId)
                        .cookie(adminCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "SALE_DEDUCTION", "quantity": 2.500, "storeId": "%s", "reason": "Pedido #900"}
                                """.formatted(storeAId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.storeId").value(storeAId.toString()))
                .andExpect(jsonPath("$.quantityDelta").value(-2.5))
                .andExpect(jsonPath("$.balanceBefore").value(1.0))
                .andExpect(jsonPath("$.balanceAfter").value(-1.5))
                .andExpect(jsonPath("$.stockItemNameSnapshot").value("Mussarela Ralada"));

        // 8) Renomear insumo via PATCH não altera saldo e preserva snapshot antigo no extrato
        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/items/{itemId}", poolId, itemId)
                        .cookie(adminCookie)
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Mussarela Búfala", "sku": "muss-%s", "unitOfMeasure": "KG", "minimumQuantity": 3.000}
                                """.formatted(suffix)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Mussarela Búfala"))
                .andExpect(jsonPath("$.currentQuantity").value(-1.5))
                .andExpect(jsonPath("$.healthStatus").value("NEGATIVE"));

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolId, itemId)
                        .cookie(adminCookie)
                        .with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].stockItemNameSnapshot").value("Mussarela Ralada"));

        // 9) Tentativa de desativar StockPool com lojas ativas deve falhar -> 4xx
        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}", poolId)
                        .cookie(adminCookie)
                        .with(remoteIp(ip)))
                .andExpect(status().is4xxClientError());

        // 10) Desativar item e lojas primeiro, depois desativar StockPool -> 204 No Content
        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}/items/{itemId}", poolId, itemId)
                        .cookie(adminCookie).with(remoteIp(ip)))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/v1/stores/{storeId}", storeAId)
                        .cookie(adminCookie).with(remoteIp(ip)))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/v1/stores/{storeId}", storeBId)
                        .cookie(adminCookie).with(remoteIp(ip)))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}", poolId)
                        .cookie(adminCookie).with(remoteIp(ip)))
                .andExpect(status().isNoContent());

        // StockPool desativado retorna 404 na consulta
        mockMvc.perform(get("/api/v1/stock-pools/{poolId}", poolId)
                        .cookie(adminCookie).with(remoteIp(ip)))
                .andExpect(status().isNotFound());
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

    private UUID extractId(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        Matcher matcher = ID_FIELD_PATTERN.matcher(body);
        assertThat(matcher.find()).as("Campo UUID 'id' ausente no JSON: " + body).isTrue();
        return UUID.fromString(matcher.group(1));
    }

    private String uniqueTestIp() {
        int octet3 = ThreadLocalRandom.current().nextInt(1, 250);
        int octet4 = ThreadLocalRandom.current().nextInt(1, 250);
        return "10.251." + octet3 + "." + octet4;
    }

    private RequestPostProcessor remoteIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}