package com.rmtekton.foodcore.api.catalog;

import com.rmtekton.foodcore.domain.catalog.ProductBaseDetails;
import com.rmtekton.foodcore.domain.catalog.ProductBaseService;
import com.rmtekton.foodcore.domain.catalog.ProductCategory;
import com.rmtekton.foodcore.domain.catalog.ProductDetails;
import com.rmtekton.foodcore.domain.catalog.ProductService;
import com.rmtekton.foodcore.domain.catalog.RecipeIngredientInput;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemService;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolService;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.domain.store.StoreService;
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
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class CatalogAndPackagingEndToEndIntegrationTest {

    private static final Pattern ID_FIELD_PATTERN = Pattern.compile("\"id\"\\s*:\\s*\"([0-9a-fA-F-]{36})\"");

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;

    @Autowired
    private UserService userService;

    @Autowired
    private StockPoolService stockPoolService;

    @Autowired
    private StoreService storeService;

    @Autowired
    private StockItemService stockItemService;

    @Autowired
    private ProductBaseService productBaseService;

    @Autowired
    private ProductService productService;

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

        for (String email : createdEmails) {
            jdbcTemplate.update("DELETE FROM users WHERE email = ?", email);
        }
        createdEmails.clear();
    }

    @Test
    @DisplayName("Deve executar fluxo E2E completo: 3 modos de embalagem, base única, meio-a-meio salgada+doce, metades idênticas, simulador, pausa por USER e cardápio público blindado")
    void shouldExecuteFullCatalogPackagingHalfAndHalfAndPublicMenuLifecycle() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminEmail = "admin-s3-e2e-" + suffix + "@rmtekton.com";
        String userEmail = "user-s3-e2e-" + suffix + "@rmtekton.com";
        createdEmails.add(adminEmail);
        createdEmails.add(userEmail);

        userService.ensureAdminExists("Admin S3", adminEmail, "SenhaAdmin2026");
        userService.register("Operador S3", userEmail, "SenhaUser2026");

        String ip = uniqueTestIp();
        Cookie adminCookie = loginAndExtractCookie(adminEmail, "SenhaAdmin2026", ip);
        Cookie userCookie = loginAndExtractCookie(userEmail, "SenhaUser2026", ip);

        // 1) Criar StockPool e Loja
        MvcResult poolResult = mockMvc.perform(post("/api/v1/stock-pools")
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Cozinha S3 E2E %s", "description": "Slice 3"}
                                """.formatted(suffix)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID poolId = extractId(poolResult);
        createdPoolIds.add(poolId);

        String storeCode = ("BELLA-S3-" + suffix).toUpperCase();
        mockMvc.perform(post("/api/v1/stores")
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Bella S3", "code": "%s", "stockPoolId": "%s"}
                                """.formatted(storeCode, poolId)))
                .andExpect(status().isCreated());

        // 2) Criar 5 insumos (com packageQuantity)
        UUID boxId = createItem(adminCookie, ip, poolId, "Caixa G", "CX-G-" + suffix, "UNIT", "5.000", "1.000");
        UUID doughId = createItem(adminCookie, ip, poolId, "Massa G", "MAS-G-" + suffix, "UNIT", "5.000", "1.000");
        UUID sauceId = createItem(adminCookie, ip, poolId, "Molho Tomate", "MOLHO-" + suffix, "L", "2.700", "0.900");
        UUID oreganoId = createItem(adminCookie, ip, poolId, "Orégano", "OREG-" + suffix, "KG", "0.050", "0.100");
        UUID chocoId = createItem(adminCookie, ip, poolId, "Chocolate", "CHOC-" + suffix, "KG", "1.000", "1.000");

        // 3) Testar os 3 modos de RESTOCK via HTTP:
        // Modo 1: Embalagem padrão (10 x 0.900 L = 9.000 L)
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolId, sauceId)
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "RESTOCK", "packageCount": 10, "reason": "Compra Molho"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantityDelta").value(9.0))
                .andExpect(jsonPath("$.balanceAfter").value(9.0))
                .andExpect(jsonPath("$.reason").value("Compra Molho (10x 0.900 L)"));

        // Modo 2: Embalagem avulsa (2 x 5.000 L = 10.000 L -> saldo 19.000 L)
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolId, sauceId)
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "RESTOCK", "packageCount": 2, "overridePackageQuantity": 5.000, "reason": "Galões Emergenciais"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantityDelta").value(10.0))
                .andExpect(jsonPath("$.balanceAfter").value(19.0));

        // Alterar packageQuantity para 0.850 NUNCA mexe no saldo atual (19.000 L)
        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/items/{itemId}", poolId, sauceId)
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Molho Tomate Novo", "sku": "MOLHO-%s", "unitOfMeasure": "L", "minimumQuantity": 2.550, "packageQuantity": 0.850}
                                """.formatted(suffix)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentQuantity").value(19.0))
                .andExpect(jsonPath("$.packageQuantity").value(0.85))
                .andExpect(jsonPath("$.healthStatus").value("OK"));

        // Modo 3: Quantidade direta nos demais insumos
        restockDirect(adminCookie, ip, poolId, boxId, "10.000");
        restockDirect(adminCookie, ip, poolId, doughId, "10.000");
        restockDirect(adminCookie, ip, poolId, oreganoId, "0.500");
        restockDirect(adminCookie, ip, poolId, chocoId, "1.500");

        // 4) Criar Base Estrutural Pizza G (somente Caixa + Massa)
        MvcResult baseResult = mockMvc.perform(post("/api/v1/stock-pools/{poolId}/product-bases", poolId)
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Pizza Grande",
                                  "code": "pizza-g-%s",
                                  "items": [
                                    {"stockItemId": "%s", "quantity": 1.000},
                                    {"stockItemId": "%s", "quantity": 1.000}
                                  ]
                                }
                                """.formatted(suffix, boxId, doughId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(("PIZZA-G-" + suffix).toUpperCase()))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn();
        UUID baseId = extractId(baseResult);

        // 5) Criar 2 produtos (Salgada + Doce) com ficha técnica obrigatória
        MvcResult savoryResult = mockMvc.perform(post("/api/v1/stock-pools/{poolId}/products", poolId)
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "productBaseId": "%s",
                                  "name": "Marguerita G",
                                  "sku": "marg-g-%s",
                                  "category": "savory_pizza",
                                  "description": "Molho de tomate e orégano",
                                  "imageUrl": "https://cdn.rmtekton.com/marg.jpg",
                                  "price": 49.90,
                                  "allowHalfAndHalf": true,
                                  "recipeItems": [
                                    {"stockItemId": "%s", "quantity": 0.080},
                                    {"stockItemId": "%s", "quantity": 0.005}
                                  ]
                                }
                                """.formatted(baseId, suffix, sauceId, oreganoId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.baseItems.length()").value(2))
                .andExpect(jsonPath("$.recipeItems.length()").value(2))
                .andReturn();
        UUID savoryId = extractId(savoryResult);

        MvcResult sweetResult = mockMvc.perform(post("/api/v1/stock-pools/{poolId}/products", poolId)
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "productBaseId": "%s",
                                  "name": "Chocolate G",
                                  "sku": "choc-g-%s",
                                  "category": "SWEET_PIZZA",
                                  "description": "Chocolate ao leite",
                                  "imageUrl": "https://cdn.rmtekton.com/choc.jpg",
                                  "price": 54.90,
                                  "allowHalfAndHalf": true,
                                  "recipeItems": [
                                    {"stockItemId": "%s", "quantity": 0.150}
                                  ]
                                }
                                """.formatted(baseId, suffix, chocoId)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID sweetId = extractId(sweetResult);

        // 6) ROLE_USER consulta base, produto (com ficha técnica e saldo), capacidade meio-a-meio (salgada+doce) e metades idênticas
        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/product-bases", poolId)
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/products/{productId}", poolId, savoryId)
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipeItems[0].currentStockQuantity").exists());

        // Meio-a-meio Salgada + Doce: 1 Caixa, 1 Massa, 0.040 Molho, 0.003 Orégano (CEILING), 0.075 Chocolate -> max 10 pizzas
        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/products/{productId}/capacity", poolId, savoryId)
                        .param("secondHalfProductId", sweetId.toString())
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.halfAndHalf").value(true))
                .andExpect(jsonPath("$.maxProducibleUnits").value(10))
                .andExpect(jsonPath("$.ingredients[0].stockItemName").value("Caixa G"))
                .andExpect(jsonPath("$.ingredients[0].requiredQuantity").value(1.0))
                .andExpect(jsonPath("$.ingredients[1].stockItemName").value("Chocolate"))
                .andExpect(jsonPath("$.ingredients[1].requiredQuantity").value(0.075))
                .andExpect(jsonPath("$.ingredients[2].stockItemName").value("Massa G"))
                .andExpect(jsonPath("$.ingredients[2].requiredQuantity").value(1.0))
                .andExpect(jsonPath("$.ingredients[3].stockItemName").value("Molho Tomate Novo"))
                .andExpect(jsonPath("$.ingredients[3].requiredQuantity").value(0.04))
                .andExpect(jsonPath("$.ingredients[4].stockItemName").value("Orégano"))
                .andExpect(jsonPath("$.ingredients[4].requiredQuantity").value(0.003));

        // Metades idênticas (1/2 Marguerita + 1/2 Marguerita): normaliza para 1 pizza inteira (halfAndHalf=false, orégano=0.005)
        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/products/{productId}/capacity", poolId, savoryId)
                        .param("secondHalfProductId", savoryId.toString())
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.halfAndHalf").value(false))
                .andExpect(jsonPath("$.secondHalfProductId").value(nullValue()))
                .andExpect(jsonPath("$.ingredients[3].stockItemName").value("Orégano"))
                .andExpect(jsonPath("$.ingredients[3].requiredQuantity").value(0.005));

        // 7) Simulador em lote (2 inteiras + 2 meio-a-meio = 4 caixas -> Caixa cai de 10 OK para 6 AT_RISK)
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/consumption-simulations", poolId)
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "items": [
                                    {"primaryProductId": "%s", "quantity": 2},
                                    {"primaryProductId": "%s", "secondHalfProductId": "%s", "quantity": 2}
                                  ]
                                }
                                """.formatted(savoryId, savoryId, sweetId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allSufficient").value(true))
                .andExpect(jsonPath("$.ingredients[0].stockItemName").value("Caixa G"))
                .andExpect(jsonPath("$.ingredients[0].requiredQuantity").value(4.0))
                .andExpect(jsonPath("$.ingredients[0].projectedBalance").value(6.0))
                .andExpect(jsonPath("$.ingredients[0].currentHealthStatus").value("OK"))
                .andExpect(jsonPath("$.ingredients[0].projectedHealthStatus").value("AT_RISK"));

        // 8) Cardápio público ANÔNIMO vê 2 produtos e ZERO dados internos (nem ficha técnica, nem estoque, nem SKU)
        mockMvc.perform(get("/api/v1/public/stores/{storeCode}/menu", storeCode).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].recipeItems").doesNotExist())
                .andExpect(jsonPath("$[0].baseItems").doesNotExist())
                .andExpect(jsonPath("$[0].stockPoolId").doesNotExist())
                .andExpect(jsonPath("$[0].sku").doesNotExist());

        // 9) ROLE_USER pausa Chocolate G -> some imediatamente do cardápio público, mas continua visível na listagem interna
        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/products/{productId}/availability", poolId, sweetId)
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"available": false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));

        mockMvc.perform(get("/api/v1/public/stores/{storeCode}/menu", storeCode).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(savoryId.toString()));
    }

    @Test
    @DisplayName("Deve blindar permissões (401/403), bloquear Mass Assignment na pausa manual e rejeitar JSON vazio {} sem pausar produto")
    void shouldEnforceRolePermissionsAndPreventMassAssignmentAndSilentPause() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String userEmail = "user-sec-" + suffix + "@rmtekton.com";
        createdEmails.add(userEmail);
        userService.register("Operador Sec", userEmail, "SenhaUser2026");

        StockPool pool = stockPoolService.create("Pool Sec " + suffix, null);
        createdPoolIds.add(pool.getId());
        Store store = storeService.create("Loja Sec", "SEC-" + suffix, pool.getId());
        StockItem cheese = stockItemService.create(pool.getId(), "Mussarela", "MUSS-SEC-" + suffix, StockUnitOfMeasure.KG, BigDecimal.ONE, BigDecimal.ONE);
        ProductBaseDetails base = productBaseService.create(pool.getId(), "Pizza G", "BASE-SEC-" + suffix, List.of(
                RecipeIngredientInput.builder().stockItemId(cheese.getId()).quantity(new BigDecimal("0.100")).build()
        ));
        ProductDetails product = productService.create(
                pool.getId(), base.getBase().getId(), "Mussarela G", "PROD-SEC-" + suffix,
                ProductCategory.SAVORY_PIZZA, "Desc", null, new BigDecimal("49.90"), true,
                List.of(RecipeIngredientInput.builder().stockItemId(cheese.getId()).quantity(new BigDecimal("0.130")).build())
        );

        String ip = uniqueTestIp();
        Cookie userCookie = loginAndExtractCookie(userEmail, "SenhaUser2026", ip);

        // 1) Anônimo barrado com 401 em rotas internas e em tentativa de POST na rota pública
        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/products", pool.getId()).with(remoteIp(ip)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/products/{productId}/availability", pool.getId(), product.getProduct().getId())
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"available": false}
                                """))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/public/stores/{storeCode}/menu", store.getCode())
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());

        // 2) ROLE_USER barrado com 403 ao tentar criar/editar/desativar bases e produtos
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/product-bases", pool.getId())
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Base USER", "code": "BASE-U", "items": [{"stockItemId": "%s", "quantity": 1.000}]}
                                """.formatted(cheese.getId())))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/products/{productId}", pool.getId(), product.getProduct().getId())
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "productBaseId": "%s",
                                  "name": "Hack Preço",
                                  "sku": "PROD-SEC-%s",
                                  "category": "SAVORY_PIZZA",
                                  "price": 0.01,
                                  "allowHalfAndHalf": true,
                                  "recipeItems": [{"stockItemId": "%s", "quantity": 0.130}]
                                }
                                """.formatted(base.getBase().getId(), suffix, cheese.getId())))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}/products/{productId}", pool.getId(), product.getProduct().getId())
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isForbidden());

        // 3) Cisne Negro: JSON vazio {} na pausa manual retorna 400 e NÃO pausa o produto silenciosamente
        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/products/{productId}/availability", pool.getId(), product.getProduct().getId())
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        assertThat(productService.findActiveByIdAndPool(pool.getId(), product.getProduct().getId()).getProduct().isAvailable()).isTrue();

        // 4) Tentativa de Mass Assignment enviando "price": 0.01 no PATCH /availability é ignorada — preço permanece 49.90
        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/products/{productId}/availability", pool.getId(), product.getProduct().getId())
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"available": false, "price": 0.01, "active": false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.price").value(49.9));
    }

    @Test
    @DisplayName("Deve bloquear Cisnes Negros HTTP: RESTOCK ambíguo, XSS/javascript:, contrabando entre pools, travas de Soft Delete e loja inexistente")
    void shouldBlockBlackSwanScenariosAcrossPackagingRecipesCrossPoolAndSoftDeletes() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminEmail = "admin-bs-" + suffix + "@rmtekton.com";
        createdEmails.add(adminEmail);
        userService.ensureAdminExists("Admin BS", adminEmail, "SenhaAdmin2026");

        StockPool poolA = stockPoolService.create("Pool A " + suffix, null);
        StockPool poolB = stockPoolService.create("Pool B " + suffix, null);
        createdPoolIds.add(poolA.getId());
        createdPoolIds.add(poolB.getId());

        StockItem bulkItemA = stockItemService.create(poolA.getId(), "Coalho Granel", "COALHO-" + suffix, StockUnitOfMeasure.KG, BigDecimal.ONE, null);
        StockItem boxItemA = stockItemService.create(poolA.getId(), "Caixa A", "CX-A-" + suffix, StockUnitOfMeasure.UNIT, BigDecimal.ONE, BigDecimal.ONE);
        StockItem foreignItemB = stockItemService.create(poolB.getId(), "Insumo Pool B", "FOR-B-" + suffix, StockUnitOfMeasure.KG, BigDecimal.ONE, BigDecimal.ONE);

        ProductBaseDetails baseA = productBaseService.create(poolA.getId(), "Base A", "BASE-A-" + suffix, List.of(
                RecipeIngredientInput.builder().stockItemId(boxItemA.getId()).quantity(BigDecimal.ONE).build()
        ));
        productService.create(
                poolA.getId(), baseA.getBase().getId(), "Pizza Coalho", "PIZ-COALHO-" + suffix,
                ProductCategory.SAVORY_PIZZA, null, null, new BigDecimal("55.00"), true,
                List.of(RecipeIngredientInput.builder().stockItemId(bulkItemA.getId()).quantity(new BigDecimal("0.150")).build())
        );

        String ip = uniqueTestIp();
        Cookie adminCookie = loginAndExtractCookie(adminEmail, "SenhaAdmin2026", ip);

        // 1) RESTOCK com quantity + packageCount juntos -> 400
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolA.getId(), bulkItemA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "RESTOCK", "quantity": 2.000, "packageCount": 2, "reason": "Ambíguo"}
                                """))
                .andExpect(status().isBadRequest());

        // 2) RESTOCK sem quantity nem packageCount -> 400
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolA.getId(), bulkItemA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "RESTOCK", "reason": "Vazio"}
                                """))
                .andExpect(status().isBadRequest());

        // 3) packageCount em SALE_DEDUCTION -> 422
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolA.getId(), bulkItemA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "SALE_DEDUCTION", "packageCount": 1, "reason": "Tipo proibido"}
                                """))
                .andExpect(status().is(422));

        // 4) packageCount sem override em insumo a granel (packageQuantity = null) -> 422
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolA.getId(), bulkItemA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "RESTOCK", "packageCount": 3, "reason": "Sem embalagem padrão"}
                                """))
                .andExpect(status().is(422));

        // 5) Produto sem ficha técnica -> 400; URL javascript: -> 422; XSS no nome -> 400; meio-a-meio sem base -> 422
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/products", poolA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Sem Receita", "sku": "SR-1", "category": "SIDE", "price": 10.00, "allowHalfAndHalf": false, "recipeItems": []}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/products", poolA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Pizza URL Maliciosa",
                                  "sku": "MAL-1",
                                  "category": "SIDE",
                                  "imageUrl": "javascript:alert(1)",
                                  "price": 10.00,
                                  "allowHalfAndHalf": false,
                                  "recipeItems": [{"stockItemId": "%s", "quantity": 0.100}]
                                }
                                """.formatted(bulkItemA.getId())))
                .andExpect(status().is(422));

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/products", poolA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "<img src=x onerror=alert(1)>",
                                  "sku": "XSS-1",
                                  "category": "SIDE",
                                  "price": 10.00,
                                  "allowHalfAndHalf": false,
                                  "recipeItems": [{"stockItemId": "%s", "quantity": 0.100}]
                                }
                                """.formatted(bulkItemA.getId())))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/products", poolA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Bebida Meio a Meio",
                                  "sku": "BEB-MM",
                                  "category": "DRINK",
                                  "price": 12.00,
                                  "allowHalfAndHalf": true,
                                  "recipeItems": [{"stockItemId": "%s", "quantity": 1.000}]
                                }
                                """.formatted(bulkItemA.getId())))
                .andExpect(status().is(422));

        // 6) Contrabando entre pools: produto no Pool A tentando usar insumo do Pool B -> 404
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/products", poolA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Produto Contrabando",
                                  "sku": "CROSS-1",
                                  "category": "SIDE",
                                  "price": 20.00,
                                  "allowHalfAndHalf": false,
                                  "recipeItems": [{"stockItemId": "%s", "quantity": 0.100}]
                                }
                                """.formatted(foreignItemB.getId())))
                .andExpect(status().isNotFound());

        // 7) Travas anti-quebra de Soft Delete (insumo em base ativa, insumo em receita ativa e base em produto ativo) -> 422
        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}/items/{itemId}", poolA.getId(), boxItemA.getId())
                        .cookie(adminCookie).with(remoteIp(ip)))
                .andExpect(status().is(422));

        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}/items/{itemId}", poolA.getId(), bulkItemA.getId())
                        .cookie(adminCookie).with(remoteIp(ip)))
                .andExpect(status().is(422));

        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}/product-bases/{baseId}", poolA.getId(), baseA.getBase().getId())
                        .cookie(adminCookie).with(remoteIp(ip)))
                .andExpect(status().is(422));

        // 8) Cardápio público para loja inexistente -> 404
        mockMvc.perform(get("/api/v1/public/stores/LOJA-INEXISTENTE-999/menu").with(remoteIp(ip)))
                .andExpect(status().isNotFound());
    }

    private UUID createItem(
            Cookie adminCookie,
            String ip,
            UUID poolId,
            String name,
            String sku,
            String unit,
            String minimum,
            String packageQty
    ) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items", poolId)
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "%s",
                                  "sku": "%s",
                                  "unitOfMeasure": "%s",
                                  "minimumQuantity": %s,
                                  "packageQuantity": %s
                                }
                                """.formatted(name, sku, unit, minimum, packageQty)))
                .andExpect(status().isCreated())
                .andReturn();
        return extractId(result);
    }

    private void restockDirect(Cookie adminCookie, String ip, UUID poolId, UUID itemId, String quantity) throws Exception {
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolId, itemId)
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "RESTOCK", "quantity": %s, "reason": "Reposição inicial"}
                                """.formatted(quantity)))
                .andExpect(status().isCreated());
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
        return "10.252." + octet3 + "." + octet4;
    }

    private RequestPostProcessor remoteIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}