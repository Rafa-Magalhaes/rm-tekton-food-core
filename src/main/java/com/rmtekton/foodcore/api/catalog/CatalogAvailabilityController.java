package com.rmtekton.foodcore.api.catalog;

import com.rmtekton.foodcore.api.catalog.dto.StockItemAvailabilityBatchResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.UpdateStockItemAvailabilityRequestDTO;
import com.rmtekton.foodcore.domain.catalog.CatalogAvailabilityService;
import com.rmtekton.foodcore.domain.catalog.StockItemAvailabilityBatchResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/stock-pools/{poolId}/items/{itemId}/catalog-availability")
@RequiredArgsConstructor
@Tag(name = "Disponibilidade em Lote por Insumo", description = "Pausa e despausa em cascata de produtos e bordas por insumo faltante com controle de múltiplos motivos (ADMIN e USER)")
public class CatalogAvailabilityController {

    private final CatalogAvailabilityService catalogAvailabilityService;
    private final CatalogConverter catalogConverter;

    @PatchMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(
            summary = "Pausar ou despausar em lote por insumo",
            description = "Com available = false, adiciona trava MISSING_STOCK_ITEM e pausa todos os produtos e bordas que usam o insumo. Com available = true, remove a trava deste insumo e reativa apenas os itens sem outras travas ativas (ADMIN e USER)."
    )
    public ResponseEntity<StockItemAvailabilityBatchResponseDTO> updateCatalogAvailabilityByStockItem(
            @PathVariable UUID poolId,
            @PathVariable UUID itemId,
            @Valid @RequestBody UpdateStockItemAvailabilityRequestDTO request
    ) {
        StockItemAvailabilityBatchResult result = catalogAvailabilityService.updateAvailabilityByStockItem(
                poolId,
                itemId,
                Boolean.TRUE.equals(request.getAvailable())
        );
        return ResponseEntity.ok(catalogConverter.toStockItemAvailabilityBatchResponse(result));
    }
}