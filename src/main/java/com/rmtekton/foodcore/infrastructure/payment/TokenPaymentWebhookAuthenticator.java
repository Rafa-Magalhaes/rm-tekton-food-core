package com.rmtekton.foodcore.infrastructure.payment;

import com.rmtekton.foodcore.domain.order.PaymentWebhookAuthenticator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
@RequiredArgsConstructor
public class TokenPaymentWebhookAuthenticator implements PaymentWebhookAuthenticator {

    private final PaymentWebhookProperties properties;

    @Override
    public boolean isAuthorized(String gateway, String providedToken) {
        String expectedToken = properties.getToken();
        if (expectedToken == null || expectedToken.isBlank()) {
            // Fail-closed: sem segredo configurado no ambiente, nenhuma chamada externa de webhook é aceita
            return false;
        }
        if (providedToken == null || providedToken.isBlank()) {
            return false;
        }

        byte[] expectedBytes = expectedToken.trim().getBytes(StandardCharsets.UTF_8);
        byte[] providedBytes = providedToken.trim().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedBytes, providedBytes);
    }
}