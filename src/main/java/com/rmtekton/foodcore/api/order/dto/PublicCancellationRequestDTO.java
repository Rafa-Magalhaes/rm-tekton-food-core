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
public class PublicCancellationRequestDTO {

    @Schema(description = "Motivo informado pelo cliente ao solicitar cancelamento pelo link do pedido", example = "Imprevisto pessoal, precisei sair de casa")
    @NotBlank(message = "Informe o motivo da solicitação de cancelamento")
    @Size(min = 3, max = 255, message = "O motivo deve ter entre 3 e 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String reason;
}