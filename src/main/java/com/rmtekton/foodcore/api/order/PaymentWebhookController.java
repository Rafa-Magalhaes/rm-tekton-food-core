package com.rmtekton.foodcore.api.order;

import com.rmtekton.foodcore.api.order.dto.PaymentWebhookRequestDTO;
import com.rmtekton.foodcore.api.order.dto.PaymentWebhookResponseDTO;
import com.rmtekton.foodcore.domain.order.PaymentWebhookResult;
import com.rmtekton.foodcore.domain.order.PaymentWebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/webhooks/payments")
@RequiredArgsConstructor
@Tag(name = "Webhooks de Pagamento", description = "Recepção idempotente e plugável de confirmações de pagamento online (ex.: Asaas)")
public class PaymentWebhookController {

    private final PaymentWebhookService paymentWebhookService;
    private final OrderConverter orderConverter;

    @PostMapping("/{gateway}")
    @Operation(
            summary = "Receber confirmação de pagamento online via webhook",
            description = "Autentica via cabeçalho X-Webhook-Token ou asaas-access-token (fail-closed), marca o pedido como PAID e promove AWAITING_PAYMENT para CONFIRMED de forma 100% idempotente.",
            security = {}
    )
    public ResponseEntity<PaymentWebhookResponseDTO> confirmOnlinePayment(
            @PathVariable String gateway,
            @Parameter(description = "Token de autenticação do webhook (cabeçalho padrão)")
            @RequestHeader(name = "X-Webhook-Token", required = false) String webhookToken,
            @Parameter(description = "Cabeçalho nativo do Asaas (alternativa direta ao X-Webhook-Token)")
            @RequestHeader(name = "asaas-access-token", required = false) String asaasAccessToken,
            @Valid @RequestBody PaymentWebhookRequestDTO request
    ) {
        String effectiveToken = (webhookToken != null && !webhookToken.isBlank())
                ? webhookToken
                : asaasAccessToken;

        PaymentWebhookResult result = paymentWebhookService.processPaymentConfirmation(
                gateway,
                effectiveToken,
                request.getOrderId(),
                request.getExternalPaymentId()
        );
        return ResponseEntity.ok(orderConverter.toWebhookResponse(result));
    }
}