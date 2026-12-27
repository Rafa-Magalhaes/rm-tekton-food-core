package com.rmtekton.foodcore.api.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateProductCrustRequestDTO {

    @Schema(description = "UUID da base estrutural (deve possuir allowCrust = true, ex.: Pizza Grande)")
    @NotNull(message = "A base estrutural da borda é obrigatória")
    private UUID productBaseId;

    @Schema(description = "Nome comercial da borda recheada", example = "Borda de Catupiry")
    @NotBlank(message = "O nome da borda recheada é obrigatório")
    @Size(min = 2, max = 120, message = "O nome da borda recheada deve ter entre 2 e 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String name;

    @Schema(description = "SKU único da borda dentro do StockPool", example = "BORDA-G-CATUPIRY")
    @NotBlank(message = "O SKU da borda recheada é obrigatório")
    @Size(min = 2, max = 60, message = "O SKU da borda recheada deve ter entre 2 e 60 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String sku;

    @Schema(description = "Descrição opcional da borda exibida ao cliente", example = "Borda recheada com requeijão cremoso original")
    @Size(max = 500, message = "A descrição deve ter no máximo 500 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String description;

    @Schema(description = "Preço adicional da borda (aceita 0.00 para borda cortesia)", example = "12.00")
    @NotNull(message = "O preço da borda recheada é obrigatório")
    @DecimalMin(value = "0.00", message = "O preço da borda não pode ser negativo")
    @Digits(integer = 8, fraction = 2, message = "O preço da borda aceita até 8 dígitos inteiros e 2 casas decimais")
    private BigDecimal price;

    @Schema(description = "Ficha técnica obrigatória da borda (mínimo 1 insumo do mesmo StockPool)")
    @NotEmpty(message = "Toda borda recheada deve possuir obrigatoriamente uma ficha técnica com pelo menos um insumo")
    @Size(max = 100, message = "A ficha técnica aceita no máximo 100 insumos")
    @Valid
    private List<RecipeIngredientRequestDTO> recipeItems;
}