package com.rmtekton.foodcore.api.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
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
public class BatchSimulationRequestDTO {

    @Schema(description = "Lista de itens (inteiros ou meio-a-meio) para simular o consumo teórico consolidado no estoque")
    @NotEmpty(message = "Informe pelo menos um item para simular o consumo teórico")
    @Size(max = 100, message = "A simulação aceita no máximo 100 itens por requisição")
    @Valid
    private List<BatchSimulationItemRequestDTO> items;
}