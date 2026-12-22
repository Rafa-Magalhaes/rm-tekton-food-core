package com.rmtekton.foodcore.api.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecipeIngredientRequestDTO {

    @Schema(description = "UUID do insumo (StockItem) pertencente ao mesmo StockPool")
    @NotNull(message = "O insumo é obrigatório")
    private UUID stockItemId;

    @Schema(description = "Quantidade consumida na unidade base do insumo (maior que zero, até 3 casas decimais)", example = "0.130")
    @NotNull(message = "A quantidade do insumo é obrigatória")
    @DecimalMin(value = "0.001", message = "A quantidade do insumo deve ser maior que zero")
    @Digits(integer = 9, fraction = 3, message = "A quantidade do insumo aceita até 9 dígitos inteiros e 3 casas decimais")
    private BigDecimal quantity;
}