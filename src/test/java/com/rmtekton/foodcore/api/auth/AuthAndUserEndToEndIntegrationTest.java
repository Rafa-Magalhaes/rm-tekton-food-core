package com.rmtekton.foodcore.api.auth;

import com.rmtekton.foodcore.domain.user.UserRole;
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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class AuthAndUserEndToEndIntegrationTest {

    private final WebApplicationContext webApplicationContext;
    private final Filter springSecurityFilterChain;
    private final UserService userService;
    private final JdbcTemplate jdbcTemplate;

    private MockMvc mockMvc;
    private final List<String> createdEmails = new ArrayList<>();

    AuthAndUserEndToEndIntegrationTest(
            WebApplicationContext webApplicationContext,
            @Qualifier("springSecurityFilterChain") Filter springSecurityFilterChain,
            UserService userService,
            JdbcTemplate jdbcTemplate
    ) {
        this.webApplicationContext = webApplicationContext;
        this.springSecurityFilterChain = springSecurityFilterChain;
        this.userService = userService;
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
        for (String email : createdEmails) {
            jdbcTemplate.update("DELETE FROM users WHERE email = ?", email);
        }
        createdEmails.clear();
    }

    @Test
    @DisplayName("Deve restringir POST /users a ADMIN, bloquear Mass Assignment, entregar JWT só via Cookie HttpOnly, recusar Bearer/Cookie Tossing e liberar reuso pós-Soft Delete")
    void shouldEnforceFullSlice1SecurityContractEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String adminEmail = "admin-slice1-" + suffix + "@rmtekton.com";
        String email = "e2e-slice1-" + suffix + "@rmtekton.com";
        createdEmails.add(adminEmail);
        createdEmails.add(email);

        String adminIp = uniqueTestIp();
        String operatorIp = uniqueTestIp();

        userService.ensureAdminExists("Admin E2E", adminEmail, "AdminSenha2026");
        Cookie adminCookie = loginAndExtractCookie(adminEmail, "AdminSenha2026", adminIp);

        // 0) Cadastro anônimo em POST /api/v1/users deve ser bloqueado -> 401 Unauthorized
        mockMvc.perform(post("/api/v1/users")
                        .with(remoteIp(operatorIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Intruso", "email": "%s", "password": "SenhaForte2026"}
                                """.formatted(email)))
                .andExpect(status().isUnauthorized());

        // 1) ADMIN cadastra operador tentando Mass Assignment ("role": "ADMIN") -> nasce estritamente USER
        mockMvc.perform(post("/api/v1/users")
                        .cookie(adminCookie)
                        .with(remoteIp(adminIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Operador Teste",
                                  "email": "%s",
                                  "password": "SenhaForte2026",
                                  "role": "ADMIN",
                                  "active": false
                                }
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value(UserRole.USER.name()));

        // 2) Login -> JWT exclusivamente no Set-Cookie (HttpOnly + SameSite=Strict) e ausente no corpo JSON
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(remoteIp(operatorIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "SenhaForte2026"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andReturn();

        String setCookie = loginResult.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        String loginBody = loginResult.getResponse().getContentAsString();
        assertThat(setCookie)
                .isNotNull()
                .contains("access_token=")
                .contains("HttpOnly")
                .contains("SameSite=Strict")
                .contains("Path=/");

        String jwtToken = setCookie.split(";", 2)[0].substring("access_token=".length());
        assertThat(jwtToken).isNotBlank();
        assertThat(loginBody).doesNotContain(jwtToken);

        Cookie validCookie = new Cookie("access_token", jwtToken);

        // 2.1) Operador (ROLE_USER) tentando cadastrar outro usuário -> 403 Forbidden
        mockMvc.perform(post("/api/v1/users")
                        .cookie(validCookie)
                        .with(remoteIp(operatorIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Outro Operador", "email": "outro-%s@rmtekton.com", "password": "SenhaForte2026"}
                                """.formatted(suffix)))
                .andExpect(status().isForbidden());

        // 3) GET /api/v1/users/me com Cookie válido -> 200 OK
        mockMvc.perform(get("/api/v1/users/me")
                        .cookie(validCookie)
                        .with(remoteIp(operatorIp)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("USER"));

        // 4) Authorization: Bearer sem Cookie deve ser ignorado -> 401 Unauthorized
        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtToken)
                        .with(remoteIp(operatorIp)))
                .andExpect(status().isUnauthorized());

        // 5) Ataque de Cookie Tossing (2 cookies access_token simultâneos) -> 401 Unauthorized
        mockMvc.perform(get("/api/v1/users/me")
                        .cookie(validCookie, new Cookie("access_token", "token-envenenado"))
                        .with(remoteIp(operatorIp)))
                .andExpect(status().isUnauthorized());

        // 6) Logout -> expira cookie com Max-Age=0
        MvcResult logoutResult = mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(validCookie)
                        .with(remoteIp(operatorIp)))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(logoutResult.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .isNotNull()
                .contains("access_token=")
                .contains("Max-Age=0");

        // 7) Soft Delete (DELETE /api/v1/users/me) -> 204 No Content + expira cookie
        MvcResult deleteResult = mockMvc.perform(delete("/api/v1/users/me")
                        .cookie(validCookie)
                        .with(remoteIp(operatorIp)))
                .andExpect(status().isNoContent())
                .andReturn();
        assertThat(deleteResult.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .isNotNull()
                .contains("Max-Age=0");

        // 8) Reuso do cookie antigo após Soft Delete revalida active=true no PostgreSQL -> 404
        mockMvc.perform(get("/api/v1/users/me")
                        .cookie(validCookie)
                        .with(remoteIp(operatorIp)))
                .andExpect(status().isNotFound());

        // 9) Mesmo e-mail liberado para novo cadastro pelo ADMIN (Migration V2) -> 201 Created
        mockMvc.perform(post("/api/v1/users")
                        .cookie(adminCookie)
                        .with(remoteIp(adminIp))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Operador Recadastrado", "email": "%s", "password": "NovaSenha2026"}
                                """.formatted(email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Operador Recadastrado"));
    }

    @Test
    @DisplayName("Deve acionar Rate Limit real no Redis retornando HTTP 429 e cabeçalho Retry-After na 6ª tentativa de login")
    void shouldReturnHttp429WithRetryAfterWhenAuthRateLimitIsExceeded() throws Exception {
        String ip = uniqueTestIp();
        String payload = """
                {"email": "inexistente-ratelimit@rmtekton.com", "password": "SenhaInvalida123"}
                """;

        // 5 primeiras tentativas consomem o balde AUTH_STRICT (5 req/min) -> 401
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .with(remoteIp(ip))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isUnauthorized());
        }

        // 6ª tentativa no mesmo minuto -> 429 Too Many Requests + Retry-After
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(remoteIp(ip))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.status").value(429));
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