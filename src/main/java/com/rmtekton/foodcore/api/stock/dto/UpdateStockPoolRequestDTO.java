package com.rmtekton.foodcore.api.stock.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateStockPoolRequestDTO {

    @Schema(description = "Novo nome do centro de estoque", example = "Cozinha Central Matriz")
    @NotBlank(message = "O nome do centro de estoque é obrigatório")
    @Size(min = 2, max = 120, message = "O nome do centro de estoque deve ter entre 2 e 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String name;

    @Schema(description = "Nova descrição opcional do centro de estoque", example = "Operação unificada de 2 marcas")
    @Size(max = 255, message = "A descrição deve ter no máximo 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String description;
}