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
public class UpdateProductBaseRequestDTO {

    @Schema(description = "Novo nome da base estrutural", example = "Pizza Grande 8 Fatias")
    @NotBlank(message = "O nome da base estrutural é obrigatório")
    @Size(min = 2, max = 120, message = "O nome da base estrutural deve ter entre 2 e 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String name;

    @Schema(description = "Novo código da base dentro do StockPool", example = "PIZZA-G")
    @NotBlank(message = "O código da base estrutural é obrigatório")
    @Size(min = 2, max = 50, message = "O código da base estrutural deve ter entre 2 e 50 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String code;

    @Schema(description = "Define se pizzas desta base aceitam borda recheada (opcional; padrão false; bloqueado alterar para false se houver bordas ativas vinculadas)", example = "true")
    private Boolean allowCrust;

    @Schema(description = "Nova composição completa de insumos fixos da base estrutural")
    @NotEmpty(message = "A base estrutural deve possuir pelo menos um insumo vinculado")
    @Size(max = 100, message = "A base estrutural aceita no máximo 100 insumos")
    @Valid
    private List<RecipeIngredientRequestDTO> items;
}