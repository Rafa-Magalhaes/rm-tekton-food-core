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
public class CreateStockPoolRequestDTO {

    @Schema(description = "Nome do centro de estoque", example = "Cozinha Central")
    @NotBlank(message = "O nome do centro de estoque é obrigatório")
    @Size(min = 2, max = 120, message = "O nome do centro de estoque deve ter entre 2 e 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String name;

    @Schema(description = "Descrição opcional do centro de estoque", example = "Estoque compartilhado das marcas Matriz")
    @Size(max = 255, message = "A descrição deve ter no máximo 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String description;
}