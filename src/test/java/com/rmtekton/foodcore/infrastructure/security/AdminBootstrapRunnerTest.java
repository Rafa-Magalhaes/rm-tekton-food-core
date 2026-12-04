package com.rmtekton.foodcore.infrastructure.security;

import com.rmtekton.foodcore.domain.user.AdminBootstrapResult;
import com.rmtekton.foodcore.domain.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapRunnerTest {

    @Mock
    private UserService userService;

    private AdminBootstrapProperties properties;
    private AdminBootstrapRunner runner;

    @BeforeEach
    void setUp() {
        properties = new AdminBootstrapProperties();
        runner = new AdminBootstrapRunner(properties, userService);
    }

    @Nested
    @DisplayName("Cenários Padrão do AdminBootstrapRunner")
    class StandardScenarios {

        @Test
        @DisplayName("Não deve executar bootstrap quando enabled estiver false")
        void shouldDoNothingWhenBootstrapIsDisabled() {
            properties.setEnabled(false);

            runner.run(new DefaultApplicationArguments());

            verify(userService, never()).ensureAdminExists(anyString(), anyString(), anyString());
        }

        @Test
        @DisplayName("Deve acionar ensureAdminExists quando enabled estiver true e configuração for válida")
        void shouldProvisionAdminWhenEnabledWithValidConfiguration() {
            properties.setEnabled(true);
            properties.setName("Administrador RM");
            properties.setEmail("admin@rmtekton.com");
            properties.setPassword("SenhaAdmin2026");

            when(userService.ensureAdminExists("Administrador RM", "admin@rmtekton.com", "SenhaAdmin2026"))
                    .thenReturn(AdminBootstrapResult.CREATED);

            assertThatCode(() -> runner.run(new DefaultApplicationArguments())).doesNotThrowAnyException();

            verify(userService).ensureAdminExists("Administrador RM", "admin@rmtekton.com", "SenhaAdmin2026");
        }

        @Test
        @DisplayName("Deve concluir sem erro nos cenários idempotentes ALREADY_EXISTS e SKIPPED_NON_ADMIN_CONFLICT")
        void shouldHandleAlreadyExistsAndNonAdminConflictGracefully() {
            properties.setEnabled(true);
            properties.setName("Administrador RM");
            properties.setEmail("admin@rmtekton.com");
            properties.setPassword("SenhaAdmin2026");

            when(userService.ensureAdminExists(anyString(), anyString(), anyString()))
                    .thenReturn(AdminBootstrapResult.ALREADY_EXISTS)
                    .thenReturn(AdminBootstrapResult.SKIPPED_NON_ADMIN_CONFLICT);

            assertThatCode(() -> runner.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
            assertThatCode(() -> runner.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros do AdminBootstrapRunner")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve falhar imediatamente (fail-fast) quando enabled=true mas faltarem nome, e-mail ou senha")
        void shouldFailFastWhenRequiredBootstrapPropertiesAreMissing() {
            properties.setEnabled(true);

            properties.setName("   ");
            properties.setEmail("admin@rmtekton.com");
            properties.setPassword("SenhaAdmin2026");
            assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("BOOTSTRAP_ADMIN_NAME");

            properties.setName("Admin");
            properties.setEmail(null);
            assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("BOOTSTRAP_ADMIN_EMAIL");

            properties.setEmail("admin@rmtekton.com");
            properties.setPassword("   ");
            assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("BOOTSTRAP_ADMIN_PASSWORD");

            verify(userService, never()).ensureAdminExists(anyString(), anyString(), anyString());
        }

        @Test
        @DisplayName("Deve rejeitar senha curta (<8), senha gigante (>128), e-mail inválido e payload XSS")
        void shouldRejectWeakPasswordInvalidEmailAndXssInBootstrapConfig() {
            properties.setEnabled(true);
            properties.setName("Admin");
            properties.setEmail("admin@rmtekton.com");

            properties.setPassword("1234567");
            assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                    .isInstanceOf(IllegalStateException.class);

            properties.setPassword("A".repeat(129));
            assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                    .isInstanceOf(IllegalStateException.class);

            properties.setPassword("SenhaAdmin2026");
            properties.setEmail("email-sem-arroba");
            assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                    .isInstanceOf(IllegalStateException.class);

            properties.setEmail("admin@rmtekton.com");
            properties.setName("<script>alert(1)</script>");
            assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Caracteres inválidos");

            verify(userService, never()).ensureAdminExists(anyString(), anyString(), anyString());
        }
    }
}