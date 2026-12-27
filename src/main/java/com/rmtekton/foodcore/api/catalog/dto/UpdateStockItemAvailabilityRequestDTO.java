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
public class UpdateStockItemAvailabilityRequestDTO {

    @Schema(
            description = "false pausa em cascata todos os produtos e bordas ativos que usam este insumo; true remove a trava deste insumo e reativa automaticamente apenas os itens sem outras travas ativas",
            example = "false"
    )
    @NotNull(message = "O status de disponibilidade é obrigatório")
    private Boolean available;
}