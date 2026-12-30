package com.rmtekton.foodcore.api.stock.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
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

    @Schema(description = "Tipo da movimentação (RESTOCK, SALE_DEDUCTION, WASTE_OR_LOSS, INVENTORY_ADJUSTMENT, COURTESY)", example = "RESTOCK")
    @NotBlank(message = "O tipo de movimentação é obrigatório")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String movementType;

    @Schema(description = "Quantidade direta na unidade base (obrigatória quando packageCount não for informado)", example = "10.000")
    @Digits(integer = 9, fraction = 3, message = "A quantidade aceita até 9 dígitos inteiros e 3 casas decimais")
    private BigDecimal quantity;

    @Schema(description = "Quantidade inteira de embalagens (exclusivo de RESTOCK; mutuamente exclusivo com quantity)", example = "10")
    @Min(value = 1, message = "A quantidade de embalagens deve ser maior ou igual a 1")
    private Integer packageCount;

    @Schema(description = "Medida avulsa de cada embalagem nesta entrada (opcional; substitui o packageQuantity padrão apenas neste lançamento)", example = "0.900")
    @DecimalMin(value = "0.001", message = "A medida da embalagem deve ser maior que zero")
    @Digits(integer = 9, fraction = 3, message = "A medida da embalagem aceita até 9 dígitos inteiros e 3 casas decimais")
    private BigDecimal overridePackageQuantity;

    @Schema(description = "UUID da loja (obrigatório em SALE_DEDUCTION; opcional nos demais tipos)")
    private UUID storeId;

    @Schema(description = "Justificativa auditável da movimentação", example = "Compra semanal fornecedor NF 4521")
    @NotBlank(message = "O motivo da movimentação é obrigatório")
    @Size(min = 2, max = 255, message = "O motivo deve ter entre 2 e 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String reason;

    @JsonIgnore
    @AssertTrue(message = "Informe a quantidade direta ou a quantidade de embalagens, nunca ambos simultaneamente")
    public boolean isQuantityOrPackageSelectionValid() {
        boolean hasDirectQuantity = this.quantity != null;
        boolean hasPackageCount = this.packageCount != null;
        return hasDirectQuantity != hasPackageCount;
    }
}