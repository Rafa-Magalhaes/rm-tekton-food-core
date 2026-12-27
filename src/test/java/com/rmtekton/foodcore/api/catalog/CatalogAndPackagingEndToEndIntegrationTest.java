package com.rmtekton.foodcore.api.catalog;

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
import static org.hamcrest.Matchers.containsInAnyOrder;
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
    private StockMovementService stockMovementService;

    @Autowired
    private ProductBaseService productBaseService;

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductCrustService productCrustService;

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
                    "DELETE FROM product_crust_pause_reasons WHERE product_crust_id IN (SELECT id FROM product_crusts WHERE stock_pool_id = ?)",
                    poolId
            );
            jdbcTemplate.update(
                    "DELETE FROM product_crust_recipe_items WHERE product_crust_id IN (SELECT id FROM product_crusts WHERE stock_pool_id = ?)",
                    poolId
            );
            jdbcTemplate.update("DELETE FROM product_crusts WHERE stock_pool_id = ?", poolId);
            jdbcTemplate.update(
                    "DELETE FROM product_pause_reasons WHERE product_id IN (SELECT id FROM products WHERE stock_pool_id = ?)",
                    poolId
            );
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

        UUID boxId = createItem(adminCookie, ip, poolId, "Caixa G", "CX-G-" + suffix, "UNIT", "5.000", "1.000");
        UUID doughId = createItem(adminCookie, ip, poolId, "Massa G", "MAS-G-" + suffix, "UNIT", "5.000", "1.000");
        UUID sauceId = createItem(adminCookie, ip, poolId, "Molho Tomate", "MOLHO-" + suffix, "L", "2.700", "0.900");
        UUID oreganoId = createItem(adminCookie, ip, poolId, "Orégano", "OREG-" + suffix, "KG", "0.050", "0.100");
        UUID chocoId = createItem(adminCookie, ip, poolId, "Chocolate", "CHOC-" + suffix, "KG", "1.000", "1.000");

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

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolId, sauceId)
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "RESTOCK", "packageCount": 2, "overridePackageQuantity": 5.000, "reason": "Galões Emergenciais"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quantityDelta").value(10.0))
                .andExpect(jsonPath("$.balanceAfter").value(19.0));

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

        restockDirect(adminCookie, ip, poolId, boxId, "10.000");
        restockDirect(adminCookie, ip, poolId, doughId, "10.000");
        restockDirect(adminCookie, ip, poolId, oreganoId, "0.500");
        restockDirect(adminCookie, ip, poolId, chocoId, "1.500");

        MvcResult baseResult = mockMvc.perform(post("/api/v1/stock-pools/{poolId}/product-bases", poolId)
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Pizza Grande",
                                  "code": "pizza-g-%s",
                                  "allowCrust": true,
                                  "items": [
                                    {"stockItemId": "%s", "quantity": 1.000},
                                    {"stockItemId": "%s", "quantity": 1.000}
                                  ]
                                }
                                """.formatted(suffix, boxId, doughId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(("PIZZA-G-" + suffix).toUpperCase()))
                .andExpect(jsonPath("$.allowCrust").value(true))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn();
        UUID baseId = extractId(baseResult);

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
                .andExpect(jsonPath("$.promotional").value(false))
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

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/product-bases", poolId)
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/products/{productId}", poolId, savoryId)
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipeItems[0].currentStockQuantity").exists());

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

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/products/{productId}/capacity", poolId, savoryId)
                        .param("secondHalfProductId", savoryId.toString())
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.halfAndHalf").value(false))
                .andExpect(jsonPath("$.secondHalfProductId").value(nullValue()))
                .andExpect(jsonPath("$.ingredients[3].stockItemName").value("Orégano"))
                .andExpect(jsonPath("$.ingredients[3].requiredQuantity").value(0.005));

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

        mockMvc.perform(get("/api/v1/public/stores/{storeCode}/menu", storeCode).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].recipeItems").doesNotExist())
                .andExpect(jsonPath("$[0].baseItems").doesNotExist())
                .andExpect(jsonPath("$[0].stockPoolId").doesNotExist())
                .andExpect(jsonPath("$[0].sku").doesNotExist());

        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/products/{productId}/availability", poolId, sweetId)
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"available": false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.pauseReasons.length()").value(1))
                .andExpect(jsonPath("$.pauseReasons[0].reasonType").value("MANUAL"));

        mockMvc.perform(get("/api/v1/public/stores/{storeCode}/menu", storeCode).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(savoryId.toString()));
    }

    @Test
    @DisplayName("Slice 3.5 E2E: bordas (paga e cortesia 0.00), acumulador único, pausa/despausa em lote multi-trava, override soberano e /public/stores/{code}/crusts")
    void shouldExecuteSlice35CrustsCapacitySimulationAndMultiLockAvailabilityEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminEmail = "admin-s35-e2e-" + suffix + "@rmtekton.com";
        String userEmail = "user-s35-e2e-" + suffix + "@rmtekton.com";
        createdEmails.add(adminEmail);
        createdEmails.add(userEmail);

        userService.ensureAdminExists("Admin S35", adminEmail, "SenhaAdmin2026");
        User operator = userService.register("Operador S35", userEmail, "SenhaUser2026");

        StockPool pool = stockPoolService.create("Cozinha S35 " + suffix, "Bordas e Lote");
        createdPoolIds.add(pool.getId());
        Store store = storeService.create("Bella S35", "BELLA-S35-" + suffix, pool.getId());

        StockItem box = stockItemService.create(pool.getId(), "Caixa G", "CX-S35-" + suffix, StockUnitOfMeasure.UNIT, new BigDecimal("2.000"), BigDecimal.ONE);
        StockItem chicken = stockItemService.create(pool.getId(), "Frango", "FRG-S35-" + suffix, StockUnitOfMeasure.KG, new BigDecimal("1.000"), BigDecimal.ONE);
        StockItem catupiry = stockItemService.create(pool.getId(), "Catupiry", "CAT-S35-" + suffix, StockUnitOfMeasure.KG, new BigDecimal("0.500"), BigDecimal.ONE);
        StockItem calabresa = stockItemService.create(pool.getId(), "Calabresa", "CAL-S35-" + suffix, StockUnitOfMeasure.KG, new BigDecimal("1.000"), BigDecimal.ONE);
        StockItem chocolate = stockItemService.create(pool.getId(), "Chocolate", "CHOC-S35-" + suffix, StockUnitOfMeasure.KG, new BigDecimal("1.000"), BigDecimal.ONE);

        // Catupiry fica propositalmente com 0.250 kg (recheio 0.150 + borda 0.150 = 0.300 -> capacidade deve ser 0)
        stockMovementService.registerMovement(pool.getId(), box.getId(), null, operator.getId(), StockMovementType.RESTOCK, new BigDecimal("10.000"), "Init");
        stockMovementService.registerMovement(pool.getId(), chicken.getId(), null, operator.getId(), StockMovementType.RESTOCK, new BigDecimal("3.000"), "Init");
        stockMovementService.registerMovement(pool.getId(), catupiry.getId(), null, operator.getId(), StockMovementType.RESTOCK, new BigDecimal("0.250"), "Init");
        stockMovementService.registerMovement(pool.getId(), calabresa.getId(), null, operator.getId(), StockMovementType.RESTOCK, new BigDecimal("3.000"), "Init");
        stockMovementService.registerMovement(pool.getId(), chocolate.getId(), null, operator.getId(), StockMovementType.RESTOCK, new BigDecimal("3.000"), "Init");

        ProductBaseDetails baseG = productBaseService.create(pool.getId(), "Pizza G", "PIZZA-G-35-" + suffix, true, List.of(
                RecipeIngredientInput.builder().stockItemId(box.getId()).quantity(BigDecimal.ONE).build()
        ));

        ProductDetails frangoCat = productService.create(
                pool.getId(), baseG.getBase().getId(), "Frango c/ Catupiry", "FC-35-" + suffix,
                ProductCategory.SAVORY_PIZZA, "Frango e Catupiry", null, new BigDecimal("54.90"), true, false,
                List.of(
                        RecipeIngredientInput.builder().stockItemId(chicken.getId()).quantity(new BigDecimal("0.150")).build(),
                        RecipeIngredientInput.builder().stockItemId(catupiry.getId()).quantity(new BigDecimal("0.150")).build()
                )
        );
        ProductDetails pizzaCalabresa = productService.create(
                pool.getId(), baseG.getBase().getId(), "Calabresa G", "CAL-35-" + suffix,
                ProductCategory.SAVORY_PIZZA, "Calabresa", null, new BigDecimal("49.90"), true, false,
                List.of(RecipeIngredientInput.builder().stockItemId(calabresa.getId()).quantity(new BigDecimal("0.150")).build())
        );

        String ip = uniqueTestIp();
        Cookie adminCookie = loginAndExtractCookie(adminEmail, "SenhaAdmin2026", ip);
        Cookie userCookie = loginAndExtractCookie(userEmail, "SenhaUser2026", ip);

        // 1) ADMIN cria 2 bordas: Borda Catupiry (R$ 12.00) e Borda Cortesia Chocolate (R$ 0.00)
        MvcResult bordaCatResult = mockMvc.perform(post("/api/v1/stock-pools/{poolId}/product-crusts", pool.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "productBaseId": "%s",
                                  "name": "Borda de Catupiry",
                                  "sku": "borda-cat-35-%s",
                                  "description": "Requeijão cremoso",
                                  "price": 12.00,
                                  "recipeItems": [{"stockItemId": "%s", "quantity": 0.150}]
                                }
                                """.formatted(baseG.getBase().getId(), suffix, catupiry.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.price").value(12.0))
                .andReturn();
        UUID bordaCatId = extractId(bordaCatResult);

        MvcResult bordaChocResult = mockMvc.perform(post("/api/v1/stock-pools/{poolId}/product-crusts", pool.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "productBaseId": "%s",
                                  "name": "Borda Cortesia Chocolate",
                                  "sku": "borda-choc-35-%s",
                                  "description": "Cortesia da casa",
                                  "price": 0.00,
                                  "recipeItems": [{"stockItemId": "%s", "quantity": 0.120}]
                                }
                                """.formatted(baseG.getBase().getId(), suffix, chocolate.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.price").value(0.0))
                .andReturn();
        UUID bordaChocId = extractId(bordaChocResult);

        // 2) Capacidade com acumulador único: Frango c/ Catupiry (0.150) + Borda Catupiry (0.150) = 0.300 > 0.250 -> 0 unidades
        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/products/{productId}/capacity", pool.getId(), frangoCat.getProduct().getId())
                        .param("productCrustId", bordaCatId.toString())
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productCrustId").value(bordaCatId.toString()))
                .andExpect(jsonPath("$.productCrustName").value("Borda de Catupiry"))
                .andExpect(jsonPath("$.maxProducibleUnits").value(0))
                .andExpect(jsonPath("$.bottleneckStockItemIds[0]").value(catupiry.getId().toString()));

        // 3) Simulador em lote com borda: projeta déficit exato de 0.050 kg de Catupiry
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/consumption-simulations", pool.getId())
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "items": [
                                    {"primaryProductId": "%s", "productCrustId": "%s", "quantity": 1}
                                  ]
                                }
                                """.formatted(frangoCat.getProduct().getId(), bordaCatId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allSufficient").value(false))
                .andExpect(jsonPath("$.ingredients[1].stockItemName").value("Catupiry"))
                .andExpect(jsonPath("$.ingredients[1].requiredQuantity").value(0.3))
                .andExpect(jsonPath("$.ingredients[1].shortage").value(0.05));

        // 4) Rota pública /crusts anônima exibe 2 bordas sem vazar SKU, estoque ou ficha técnica
        mockMvc.perform(get("/api/v1/public/stores/{storeCode}/crusts", store.getCode()).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].recipeItems").doesNotExist())
                .andExpect(jsonPath("$[0].sku").doesNotExist())
                .andExpect(jsonPath("$[0].stockPoolId").doesNotExist());

        // 5) ROLE_USER pausa Frango em lote -> Frango c/ Catupiry pausada; Calabresa e Bordas intactas
        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/items/{itemId}/catalog-availability", pool.getId(), chicken.getId())
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"available": false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedProductIds.length()").value(1))
                .andExpect(jsonPath("$.affectedProductIds[0]").value(frangoCat.getProduct().getId().toString()))
                .andExpect(jsonPath("$.affectedCrustIds.length()").value(0));

        // 6) ROLE_USER pausa Catupiry em lote -> Frango c/ Catupiry acumula 2 travas; Borda Catupiry pausa; Calabresa continua livre
        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/items/{itemId}/catalog-availability", pool.getId(), catupiry.getId())
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"available": false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedProductIds[0]").value(frangoCat.getProduct().getId().toString()))
                .andExpect(jsonPath("$.affectedCrustIds[0]").value(bordaCatId.toString()));

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/products/{productId}", pool.getId(), frangoCat.getProduct().getId())
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.pauseReasons.length()").value(2))
                .andExpect(jsonPath("$.pauseReasons[*].stockItemName", containsInAnyOrder("Frango", "Catupiry")));

        // Vitrine pública: Calabresa segue no /menu; apenas Borda Chocolate segue no /crusts
        mockMvc.perform(get("/api/v1/public/stores/{storeCode}/menu", store.getCode()).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(pizzaCalabresa.getProduct().getId().toString()));

        mockMvc.perform(get("/api/v1/public/stores/{storeCode}/crusts", store.getCode()).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(bordaChocId.toString()));

        // 7) Chegou Catupiry -> unpause em lote libera Borda Catupiry, mas Frango c/ Catupiry segue em stillPausedProductIds
        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/items/{itemId}/catalog-availability", pool.getId(), catupiry.getId())
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"available": true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectedProductIds.length()").value(0))
                .andExpect(jsonPath("$.stillPausedProductIds[0]").value(frangoCat.getProduct().getId().toString()))
                .andExpect(jsonPath("$.affectedCrustIds[0]").value(bordaCatId.toString()))
                .andExpect(jsonPath("$.stillPausedCrustIds.length()").value(0));

        // 8) Override soberano individual em Frango c/ Catupiry (queimar restinho da cozinha) -> limpa trava de Frango e volta ao /menu
        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/products/{productId}/availability", pool.getId(), frangoCat.getProduct().getId())
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"available": true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.pauseReasons.length()").value(0));

        mockMvc.perform(get("/api/v1/public/stores/{storeCode}/menu", store.getCode()).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // 9) Pausa individual de borda grava MANUAL e remove da vitrine /crusts
        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/product-crusts/{crustId}/availability", pool.getId(), bordaChocId)
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"available": false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.pauseReasons[0].reasonType").value("MANUAL"));

        mockMvc.perform(get("/api/v1/public/stores/{storeCode}/crusts", store.getCode()).with(remoteIp(ip)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(bordaCatId.toString()));
    }

    @Test
    @DisplayName("Slice 3.5 Segurança e Cisnes Negros: permissões em bordas/lote, bloqueio de SIDE/OTHER, promocional sem meio-a-meio/borda, Brotinho sem borda e travas anti-quebra")
    void shouldEnforceSlice35PermissionsPromotionalRulesCategoryRestrictionsAndAntiBreakageLocks() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminEmail = "admin-s35-sec-" + suffix + "@rmtekton.com";
        String userEmail = "user-s35-sec-" + suffix + "@rmtekton.com";
        createdEmails.add(adminEmail);
        createdEmails.add(userEmail);

        userService.ensureAdminExists("Admin S35 Sec", adminEmail, "SenhaAdmin2026");
        userService.register("Operador S35 Sec", userEmail, "SenhaUser2026");

        StockPool pool = stockPoolService.create("Pool S35 Sec " + suffix, null);
        createdPoolIds.add(pool.getId());
        Store store = storeService.create("Loja S35 Sec", "S35-SEC-" + suffix, pool.getId());

        StockItem box = stockItemService.create(pool.getId(), "Caixa", "CX-35S-" + suffix, StockUnitOfMeasure.UNIT, BigDecimal.ONE, BigDecimal.ONE);
        StockItem catupiry = stockItemService.create(pool.getId(), "Catupiry", "CAT-35S-" + suffix, StockUnitOfMeasure.KG, BigDecimal.ONE, BigDecimal.ONE);
        StockItem choco = stockItemService.create(pool.getId(), "Chocolate", "CHOC-35S-" + suffix, StockUnitOfMeasure.KG, BigDecimal.ONE, BigDecimal.ONE);

        ProductBaseDetails baseG = productBaseService.create(pool.getId(), "Pizza G", "PG-35S-" + suffix, true, List.of(
                RecipeIngredientInput.builder().stockItemId(box.getId()).quantity(BigDecimal.ONE).build()
        ));
        ProductBaseDetails baseBrotinho = productBaseService.create(pool.getId(), "Brotinho", "BROT-35S-" + suffix, false, List.of(
                RecipeIngredientInput.builder().stockItemId(box.getId()).quantity(BigDecimal.ONE).build()
        ));

        ProductDetails promoPizza = productService.create(
                pool.getId(), baseG.getBase().getId(), "Pizza Promo Terça", "PROMO-35S-" + suffix,
                ProductCategory.SAVORY_PIZZA, "Promo", null, new BigDecimal("35.00"), false, true,
                List.of(RecipeIngredientInput.builder().stockItemId(catupiry.getId()).quantity(new BigDecimal("0.100")).build())
        );
        ProductDetails brotinhoDoce = productService.create(
                pool.getId(), baseBrotinho.getBase().getId(), "Brotinho Chocolate", "BROT-CHOC-" + suffix,
                ProductCategory.SWEET_PIZZA, "Doce", null, new BigDecimal("25.00"), true, false,
                List.of(RecipeIngredientInput.builder().stockItemId(choco.getId()).quantity(new BigDecimal("0.080")).build())
        );
        ProductCrustDetails bordaCat = productCrustService.create(
                pool.getId(), baseG.getBase().getId(), "Borda Catupiry", "BC-35S-" + suffix,
                null, new BigDecimal("12.00"),
                List.of(RecipeIngredientInput.builder().stockItemId(catupiry.getId()).quantity(new BigDecimal("0.150")).build())
        );

        String ip = uniqueTestIp();
        Cookie adminCookie = loginAndExtractCookie(adminEmail, "SenhaAdmin2026", ip);
        Cookie userCookie = loginAndExtractCookie(userEmail, "SenhaUser2026", ip);

        // 1) Anônimo barrado com 401 em POST /public/stores/{code}/crusts e em pausa em lote
        mockMvc.perform(post("/api/v1/public/stores/{storeCode}/crusts", store.getCode())
                        .with(remoteIp(ip)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/items/{itemId}/catalog-availability", pool.getId(), catupiry.getId())
                        .with(remoteIp(ip)).contentType(MediaType.APPLICATION_JSON).content("{\"available\": false}"))
                .andExpect(status().isUnauthorized());

        // 2) ROLE_USER barrado com 403 ao criar/editar/desativar bordas
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/product-crusts", pool.getId())
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "productBaseId": "%s",
                                  "name": "Borda Hack",
                                  "sku": "HACK-B",
                                  "price": 1.00,
                                  "recipeItems": [{"stockItemId": "%s", "quantity": 0.100}]
                                }
                                """.formatted(baseG.getBase().getId(), catupiry.getId())))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}/product-crusts/{crustId}", pool.getId(), bordaCat.getCrust().getId())
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().isForbidden());

        // 3) JSON vazio {} em pausa em lote e pausa de borda -> 400 (nunca pausa silenciosamente)
        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/items/{itemId}/catalog-availability", pool.getId(), catupiry.getId())
                        .cookie(userCookie).with(remoteIp(ip)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/product-crusts/{crustId}/availability", pool.getId(), bordaCat.getCrust().getId())
                        .cookie(userCookie).with(remoteIp(ip)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        // 4) Categorias removidas (SIDE e OTHER) -> 422; pizza promocional com allowHalfAndHalf=true -> 422
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/products", pool.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Porção Proibida",
                                  "sku": "SIDE-ERR",
                                  "category": "SIDE",
                                  "price": 15.00,
                                  "allowHalfAndHalf": false,
                                  "recipeItems": [{"stockItemId": "%s", "quantity": 0.100}]
                                }
                                """.formatted(catupiry.getId())))
                .andExpect(status().is(422));

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/products", pool.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "productBaseId": "%s",
                                  "name": "Promo Meio a Meio",
                                  "sku": "PROMO-MM-ERR",
                                  "category": "SAVORY_PIZZA",
                                  "price": 35.00,
                                  "allowHalfAndHalf": true,
                                  "promotional": true,
                                  "recipeItems": [{"stockItemId": "%s", "quantity": 0.100}]
                                }
                                """.formatted(baseG.getBase().getId(), catupiry.getId())))
                .andExpect(status().is(422));

        // 5) Borda em base Brotinho (allowCrust=false) -> 422; borda na capacidade de promocional ou Brotinho -> 422
        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/product-crusts", pool.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "productBaseId": "%s",
                                  "name": "Borda Brotinho",
                                  "sku": "BORDA-BROT-ERR",
                                  "price": 8.00,
                                  "recipeItems": [{"stockItemId": "%s", "quantity": 0.080}]
                                }
                                """.formatted(baseBrotinho.getBase().getId(), choco.getId())))
                .andExpect(status().is(422));

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/products/{productId}/capacity", pool.getId(), promoPizza.getProduct().getId())
                        .param("productCrustId", bordaCat.getCrust().getId().toString())
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().is(422));

        mockMvc.perform(get("/api/v1/stock-pools/{poolId}/products/{productId}/capacity", pool.getId(), brotinhoDoce.getProduct().getId())
                        .param("productCrustId", bordaCat.getCrust().getId().toString())
                        .cookie(userCookie).with(remoteIp(ip)))
                .andExpect(status().is(422));

        // 6) Travas anti-quebra: desabilitar allowCrust com borda ativa -> 422; desativar insumo usado por borda -> 422
        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/product-bases/{baseId}", pool.getId(), baseG.getBase().getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Pizza G",
                                  "code": "PG-35S-%s",
                                  "allowCrust": false,
                                  "items": [{"stockItemId": "%s", "quantity": 1.000}]
                                }
                                """.formatted(suffix, box.getId())))
                .andExpect(status().is(422));

        productService.deactivate(pool.getId(), promoPizza.getProduct().getId());
        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}/items/{itemId}", pool.getId(), catupiry.getId())
                        .cookie(adminCookie).with(remoteIp(ip)))
                .andExpect(status().is(422));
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

        mockMvc.perform(patch("/api/v1/stock-pools/{poolId}/products/{productId}/availability", pool.getId(), product.getProduct().getId())
                        .cookie(userCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        assertThat(productService.findActiveByIdAndPool(pool.getId(), product.getProduct().getId()).getProduct().isAvailable()).isTrue();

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

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolA.getId(), bulkItemA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "RESTOCK", "quantity": 2.000, "packageCount": 2, "reason": "Ambíguo"}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolA.getId(), bulkItemA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "RESTOCK", "reason": "Vazio"}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolA.getId(), bulkItemA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "SALE_DEDUCTION", "packageCount": 1, "reason": "Tipo proibido"}
                                """))
                .andExpect(status().is(422));

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/items/{itemId}/movements", poolA.getId(), bulkItemA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"movementType": "RESTOCK", "packageCount": 3, "reason": "Sem embalagem padrão"}
                                """))
                .andExpect(status().is(422));

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/products", poolA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Sem Receita", "sku": "SR-1", "category": "COMBO", "price": 10.00, "allowHalfAndHalf": false, "recipeItems": []}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/products", poolA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Combo URL Maliciosa",
                                  "sku": "MAL-1",
                                  "category": "COMBO",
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
                                  "category": "COMBO",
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

        mockMvc.perform(post("/api/v1/stock-pools/{poolId}/products", poolA.getId())
                        .cookie(adminCookie).with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Combo Contrabando",
                                  "sku": "CROSS-1",
                                  "category": "COMBO",
                                  "price": 20.00,
                                  "allowHalfAndHalf": false,
                                  "recipeItems": [{"stockItemId": "%s", "quantity": 0.100}]
                                }
                                """.formatted(foreignItemB.getId())))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}/items/{itemId}", poolA.getId(), boxItemA.getId())
                        .cookie(adminCookie).with(remoteIp(ip)))
                .andExpect(status().is(422));

        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}/items/{itemId}", poolA.getId(), bulkItemA.getId())
                        .cookie(adminCookie).with(remoteIp(ip)))
                .andExpect(status().is(422));

        mockMvc.perform(delete("/api/v1/stock-pools/{poolId}/product-bases/{baseId}", poolA.getId(), baseA.getBase().getId())
                        .cookie(adminCookie).with(remoteIp(ip)))
                .andExpect(status().is(422));

        mockMvc.perform(get("/api/v1/public/stores/LOJA-INEXISTENTE-999/menu").with(remoteIp(ip)))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/public/stores/LOJA-INEXISTENTE-999/crusts").with(remoteIp(ip)))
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