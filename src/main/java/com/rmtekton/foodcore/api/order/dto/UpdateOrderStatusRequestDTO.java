package com.rmtekton.foodcore.api.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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
public class UpdateOrderStatusRequestDTO {

    @Schema(description = "Próxima etapa do pedido (PREPARING, READY_FOR_PICKUP, OUT_FOR_DELIVERY, COURIER_ARRIVED, FINALIZING_DELIVERY ou COMPLETED)", example = "OUT_FOR_DELIVERY")
    @NotBlank(message = "O novo status do pedido é obrigatório")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String status;

    @Schema(description = "Posição do pedido na fila de entrega do motoboy (1 = próxima entrega, libera mapa ao vivo no link do cliente)", example = "1")
    @Min(value = 1, message = "A posição na rota deve ser maior ou igual a 1")
    @Max(value = 1000, message = "A posição na rota não pode exceder 1000")
    private Integer routePosition;

    @Schema(description = "Código aleatório de 4 dígitos informado pelo cliente (obrigatório ao concluir entrega DELIVERY da CASA)", example = "4821")
    @Size(max = 10, message = "O código de confirmação deve ter no máximo 10 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String deliveryConfirmationCode;

    @Schema(description = "Observação opcional registrada na linha do tempo", example = "Saiu com motoboy Carlos")
    @Size(max = 255, message = "A observação deve ter no máximo 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String notes;
}