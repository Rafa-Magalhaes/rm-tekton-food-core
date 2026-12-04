package com.rmtekton.foodcore.infrastructure.security;

import com.rmtekton.foodcore.domain.user.AdminBootstrapResult;
import com.rmtekton.foodcore.domain.user.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Pattern ANTI_XSS_PATTERN = Pattern.compile("^[^<>]*$");
    private static final Pattern SIMPLE_EMAIL_PATTERN = Pattern.compile("^[^\\s@<>]+@[^\\s@<>]+\\.[^\\s@<>]+$");
    private static final int MIN_NAME_LENGTH = 2;
    private static final int MAX_NAME_LENGTH = 120;
    private static final int MAX_EMAIL_LENGTH = 180;
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_LENGTH = 128;

    private final AdminBootstrapProperties properties;
    private final UserService userService;

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isEnabled()) {
            return;
        }

        validateConfiguration();

        String normalizedEmailForLog = properties.getEmail().trim().toLowerCase(Locale.ROOT);
        AdminBootstrapResult result = userService.ensureAdminExists(
                properties.getName(),
                properties.getEmail(),
                properties.getPassword()
        );

        switch (result) {
            case CREATED -> log.info(
                    "Administrador inicial provisionado com sucesso para o e-mail {}",
                    normalizedEmailForLog
            );
            case ALREADY_EXISTS -> log.info(
                    "Administrador inicial já existente para o e-mail {}. Nenhuma alteração aplicada.",
                    normalizedEmailForLog
            );
            case SKIPPED_NON_ADMIN_CONFLICT -> log.warn(
                    "Bootstrap de administrador ignorado: já existe uma conta ativa com perfil não-administrador para o e-mail {}",
                    normalizedEmailForLog
            );
        }
    }

    private void validateConfiguration() {
        String name = properties.getName();
        if (name == null || name.isBlank()) {
            throw new IllegalStateException("A variável BOOTSTRAP_ADMIN_NAME é obrigatória quando o bootstrap estiver ativo");
        }
        String trimmedName = name.trim();
        if (trimmedName.length() < MIN_NAME_LENGTH || trimmedName.length() > MAX_NAME_LENGTH) {
            throw new IllegalStateException("A variável BOOTSTRAP_ADMIN_NAME deve ter entre 2 e 120 caracteres");
        }
        if (!ANTI_XSS_PATTERN.matcher(trimmedName).matches()) {
            throw new IllegalStateException("Caracteres inválidos detectados em BOOTSTRAP_ADMIN_NAME");
        }

        String email = properties.getEmail();
        if (email == null || email.isBlank()) {
            throw new IllegalStateException("A variável BOOTSTRAP_ADMIN_EMAIL é obrigatória quando o bootstrap estiver ativo");
        }
        String trimmedEmail = email.trim();
        if (trimmedEmail.length() > MAX_EMAIL_LENGTH || !SIMPLE_EMAIL_PATTERN.matcher(trimmedEmail).matches()) {
            throw new IllegalStateException("A variável BOOTSTRAP_ADMIN_EMAIL deve conter um endereço de e-mail válido");
        }

        String password = properties.getPassword();
        if (password == null || password.isBlank()) {
            throw new IllegalStateException("A variável BOOTSTRAP_ADMIN_PASSWORD é obrigatória quando o bootstrap estiver ativo");
        }
        if (password.length() < MIN_PASSWORD_LENGTH || password.length() > MAX_PASSWORD_LENGTH) {
            throw new IllegalStateException("A variável BOOTSTRAP_ADMIN_PASSWORD deve ter entre 8 e 128 caracteres");
        }
    }
}