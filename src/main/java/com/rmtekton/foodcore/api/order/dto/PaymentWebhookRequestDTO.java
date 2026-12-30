package com.rmtekton.foodcore.api.order.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PaymentWebhookRequestDTO {

    @Schema(description = "UUID interno do pedido (opcional se externalPaymentId for informado)")
    private UUID orderId;

    @Schema(description = "Identificador da cobrança no gateway de pagamento (ex.: ID do Asaas)", example = "pay_000123456789")
    @Size(max = 120, message = "O identificador externo do pagamento deve ter no máximo 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String externalPaymentId;

    @JsonIgnore
    @AssertTrue(message = "Informe orderId ou externalPaymentId para processar o evento de pagamento")
    public boolean isOrderReferenceProvided() {
        return this.orderId != null
                || (this.externalPaymentId != null && !this.externalPaymentId.isBlank());
    }
}