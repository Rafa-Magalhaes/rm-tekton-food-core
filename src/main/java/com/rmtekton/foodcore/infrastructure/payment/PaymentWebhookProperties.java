package com.rmtekton.foodcore.infrastructure.payment;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.payment-webhook")
public class PaymentWebhookProperties {

    private String token = "";
}