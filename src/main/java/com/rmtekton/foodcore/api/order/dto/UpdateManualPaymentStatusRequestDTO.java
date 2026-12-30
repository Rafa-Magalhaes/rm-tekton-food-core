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
public class UpdateManualPaymentStatusRequestDTO {

    @Schema(description = "Novo status financeiro manual (REFUNDED ou FAILED — exclusivo ADMIN)", example = "REFUNDED")
    @NotBlank(message = "O status financeiro de destino é obrigatório")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String paymentStatus;

    @Schema(description = "Motivo auditável do estorno ou falha de pagamento", example = "Estorno PIX aprovado pelo gestor após cancelamento pré-entrega")
    @NotBlank(message = "O motivo da alteração de status financeiro é obrigatório")
    @Size(min = 3, max = 255, message = "O motivo deve ter entre 3 e 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String reason;
}