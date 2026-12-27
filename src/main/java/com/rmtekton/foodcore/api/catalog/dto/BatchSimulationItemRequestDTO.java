package com.rmtekton.foodcore.api.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BatchSimulationItemRequestDTO {

    @Schema(description = "UUID do produto principal (pizza inteira, primeiro sabor da meio-a-meio, bebida ou combo)")
    @NotNull(message = "O produto principal é obrigatório")
    private UUID primaryProductId;

    @Schema(description = "UUID opcional do segundo sabor (preencher apenas quando o item simulado for uma pizza meio-a-meio)")
    private UUID secondHalfProductId;

    @Schema(description = "UUID opcional da borda recheada (aceito apenas para pizzas não promocionais vinculadas a uma base com allowCrust = true)")
    private UUID productCrustId;

    @Schema(description = "Quantidade inteira de unidades a simular (entre 1 e 10000)", example = "10")
    @NotNull(message = "A quantidade é obrigatória")
    @Min(value = 1, message = "A quantidade deve ser maior ou igual a 1")
    @Max(value = 10000, message = "A quantidade máxima por item na simulação é 10000")
    private Integer quantity;
}