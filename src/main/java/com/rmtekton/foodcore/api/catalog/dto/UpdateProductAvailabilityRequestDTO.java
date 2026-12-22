package com.rmtekton.foodcore.api.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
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
public class UpdateProductAvailabilityRequestDTO {

    @Schema(description = "Define se o produto está visível/disponível para venda no cardápio (false pausa imediatamente)", example = "false")
    @NotNull(message = "O status de disponibilidade é obrigatório")
    private Boolean available;
}