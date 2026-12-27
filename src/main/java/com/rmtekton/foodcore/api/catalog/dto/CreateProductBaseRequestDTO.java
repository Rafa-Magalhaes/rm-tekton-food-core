package com.rmtekton.foodcore.api.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateProductBaseRequestDTO {

    @Schema(description = "Nome da base estrutural (tamanho)", example = "Pizza Grande")
    @NotBlank(message = "O nome da base estrutural é obrigatório")
    @Size(min = 2, max = 120, message = "O nome da base estrutural deve ter entre 2 e 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String name;

    @Schema(description = "Código único da base dentro do StockPool", example = "PIZZA-G")
    @NotBlank(message = "O código da base estrutural é obrigatório")
    @Size(min = 2, max = 50, message = "O código da base estrutural deve ter entre 2 e 50 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String code;

    @Schema(description = "Indica se pizzas desta base aceitam adição de borda recheada (opcional; padrão false)", example = "true")
    private Boolean allowCrust;

    @Schema(description = "Insumos fixos da base consumidos a 100% (ex.: 1 Massa G + 1 Caixa G)")
    @NotEmpty(message = "A base estrutural deve possuir pelo menos um insumo vinculado")
    @Size(max = 100, message = "A base estrutural aceita no máximo 100 insumos")
    @Valid
    private List<RecipeIngredientRequestDTO> items;
}