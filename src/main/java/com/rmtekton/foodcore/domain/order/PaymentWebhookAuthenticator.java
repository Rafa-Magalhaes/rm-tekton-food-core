package com.rmtekton.foodcore.domain.order;

public interface PaymentWebhookAuthenticator {

    boolean isAuthorized(String gateway, String providedToken);
}