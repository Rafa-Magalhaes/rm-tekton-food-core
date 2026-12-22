package com.rmtekton.foodcore.api.stock.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateStockItemRequestDTO {

    @Schema(description = "Nome do insumo", example = "Molho de Tomate")
    @NotBlank(message = "O nome do insumo é obrigatório")
    @Size(min = 2, max = 120, message = "O nome do insumo deve ter entre 2 e 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String name;

    @Schema(description = "SKU único do insumo dentro do StockPool", example = "MOLHO-TOM-01")
    @NotBlank(message = "O SKU do insumo é obrigatório")
    @Size(min = 2, max = 60, message = "O SKU do insumo deve ter entre 2 e 60 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String sku;

    @Schema(description = "Unidade de medida (KG, G, L, ML, UNIT)", example = "L")
    @NotBlank(message = "A unidade de medida é obrigatória")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String unitOfMeasure;

    @Schema(description = "Quantidade mínima de alerta na unidade base (opcional, padrão 0.000)", example = "2.700")
    @DecimalMin(value = "0.000", message = "A quantidade mínima não pode ser negativa")
    @Digits(integer = 9, fraction = 3, message = "A quantidade mínima aceita até 9 dígitos inteiros e 3 casas decimais")
    private BigDecimal minimumQuantity;

    @Schema(description = "Medida da embalagem padrão na mesma unidade base (opcional; ex.: 0.900 para sachê de 900ml em L)", example = "0.900")
    @DecimalMin(value = "0.001", message = "A medida da embalagem deve ser maior que zero")
    @Digits(integer = 9, fraction = 3, message = "A medida da embalagem aceita até 9 dígitos inteiros e 3 casas decimais")
    private BigDecimal packageQuantity;
}