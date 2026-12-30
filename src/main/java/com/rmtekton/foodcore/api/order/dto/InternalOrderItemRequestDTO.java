package com.rmtekton.foodcore.api.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class InternalOrderItemRequestDTO {

    @Schema(description = "UUID do produto principal (pizza inteira, 1º sabor, bebida ou combo)")
    @NotNull(message = "O produto principal é obrigatório")
    private UUID primaryProductId;

    @Schema(description = "UUID opcional do segundo sabor (preencher apenas em pizza meio-a-meio)")
    private UUID secondHalfProductId;

    @Schema(description = "UUID opcional da borda recheada (exclusivo do canal CASA)")
    private UUID productCrustId;

    @Schema(description = "Quantidade inteira de unidades (entre 1 e 100)", example = "1")
    @NotNull(message = "A quantidade do item é obrigatória")
    @Min(value = 1, message = "A quantidade deve ser maior ou igual a 1")
    @Max(value = 100, message = "A quantidade máxima por item é 100")
    private Integer quantity;

    @Schema(description = "Preço unitário bruto informado pelo marketplace (obrigatório em IFOOD e 99FOOD; ignorado no canal CASA)", example = "59.90")
    @DecimalMin(value = "0.00", message = "O preço unitário não pode ser negativo")
    @Digits(integer = 8, fraction = 2, message = "O preço unitário aceita até 8 dígitos inteiros e 2 casas decimais")
    private BigDecimal marketplaceUnitPrice;

    @Schema(description = "Observação opcional do item", example = "Enviar 3 sachês de ketchup")
    @Size(max = 255, message = "A observação do item deve ter no máximo 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String notes;
}