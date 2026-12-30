package com.rmtekton.foodcore.infrastructure.payment;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TokenPaymentWebhookAuthenticatorTest {

    @Test
    @DisplayName("Deve operar em postura fail-closed quando nenhum token estiver configurado")
    void shouldRejectWhenConfiguredTokenIsBlank() {
        PaymentWebhookProperties properties = new PaymentWebhookProperties();
        properties.setToken("");
        TokenPaymentWebhookAuthenticator authenticator = new TokenPaymentWebhookAuthenticator(properties);

        assertThat(authenticator.isAuthorized("ASAAS", "qualquer-token")).isFalse();
        assertThat(authenticator.isAuthorized("ASAAS", "")).isFalse();
        assertThat(authenticator.isAuthorized("ASAAS", null)).isFalse();
    }

    @Test
    @DisplayName("Deve autorizar apenas quando o token informado corresponder exatamente ao segredo configurado")
    void shouldAuthorizeOnlyMatchingToken() {
        PaymentWebhookProperties properties = new PaymentWebhookProperties();
        properties.setToken("segredo-asaas-2026");
        TokenPaymentWebhookAuthenticator authenticator = new TokenPaymentWebhookAuthenticator(properties);

        assertThat(authenticator.isAuthorized("ASAAS", "segredo-asaas-2026")).isTrue();
        assertThat(authenticator.isAuthorized("ASAAS", "  segredo-asaas-2026  ")).isTrue();
        assertThat(authenticator.isAuthorized("ASAAS", "segredo-errado")).isFalse();
        assertThat(authenticator.isAuthorized("ASAAS", null)).isFalse();
    }
}