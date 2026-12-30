package com.rmtekton.foodcore.api.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CancelOrderRequestDTO {

    @Schema(description = "Categoria padronizada do cancelamento (OUT_OF_STOCK, CUSTOMER_REQUEST, DELIVERY_ISSUE, PAYMENT_FAILED, OTHER)", example = "OUT_OF_STOCK")
    @NotBlank(message = "A categoria do cancelamento é obrigatória")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String cancellationCategory;

    @Schema(description = "Justificativa detalhada em texto livre", example = "Falta de camarão e cliente não aceitou substituição")
    @NotBlank(message = "A justificativa detalhada do cancelamento é obrigatória")
    @Size(min = 3, max = 255, message = "A justificativa deve ter entre 3 e 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String cancellationReason;

    @Schema(description = "Marque true apenas quando o cancelamento foi originado pelo iFood ou 99Food (se o cliente solicitou pelo link da casa, a origem será sempre CUSTOMER)", example = "false")
    private Boolean marketplaceInitiated;
}