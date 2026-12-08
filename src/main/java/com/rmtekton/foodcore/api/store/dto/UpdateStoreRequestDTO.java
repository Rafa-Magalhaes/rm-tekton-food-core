package com.rmtekton.foodcore.api.store.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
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
public class UpdateStoreRequestDTO {

    @Schema(description = "Novo nome comercial da loja/marca", example = "Bella Pizza Matriz")
    @NotBlank(message = "O nome da loja é obrigatório")
    @Size(min = 2, max = 120, message = "O nome da loja deve ter entre 2 e 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String name;

    @Schema(description = "Novo código identificador da loja", example = "BELLA-MATRIZ")
    @NotBlank(message = "O código da loja é obrigatório")
    @Size(min = 2, max = 50, message = "O código da loja deve ter entre 2 e 50 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String code;

    @Schema(description = "Identificador UUID do centro de estoque (StockPool) vinculado")
    @NotNull(message = "O centro de estoque é obrigatório")
    private UUID stockPoolId;
}