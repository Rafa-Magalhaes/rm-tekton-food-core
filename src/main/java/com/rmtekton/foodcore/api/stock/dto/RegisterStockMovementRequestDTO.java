package com.rmtekton.foodcore.api.stock.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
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
public class RegisterStockMovementRequestDTO {

    @Schema(description = "Tipo da movimentação (RESTOCK, SALE_DEDUCTION, WASTE_OR_LOSS, INVENTORY_ADJUSTMENT)", example = "RESTOCK")
    @NotBlank(message = "O tipo de movimentação é obrigatório")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String movementType;

    @Schema(description = "Quantidade da movimentação (até 3 casas decimais; positiva para RESTOCK/SALE_DEDUCTION/WASTE_OR_LOSS; positiva ou negativa em INVENTORY_ADJUSTMENT)", example = "10.000")
    @NotNull(message = "A quantidade da movimentação é obrigatória")
    @Digits(integer = 9, fraction = 3, message = "A quantidade aceita até 9 dígitos inteiros e 3 casas decimais")
    private BigDecimal quantity;

    @Schema(description = "UUID da loja (obrigatório em SALE_DEDUCTION; opcional nos demais tipos)")
    private UUID storeId;

    @Schema(description = "Justificativa auditável da movimentação", example = "Compra semanal fornecedor NF 4521")
    @NotBlank(message = "O motivo da movimentação é obrigatório")
    @Size(min = 2, max = 255, message = "O motivo deve ter entre 2 e 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String reason;
}