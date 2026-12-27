package com.rmtekton.foodcore.api.catalog;

import com.rmtekton.foodcore.api.catalog.dto.BatchSimulationRequestDTO;
import com.rmtekton.foodcore.api.catalog.dto.BatchSimulationResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.ProductCapacityResponseDTO;
import com.rmtekton.foodcore.domain.catalog.BatchSimulationResult;
import com.rmtekton.foodcore.domain.catalog.ConsumptionAndCapacityService;
import com.rmtekton.foodcore.domain.catalog.ProductCapacityResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/stock-pools/{poolId}")
@RequiredArgsConstructor
@Tag(name = "Capacidade Produtiva e Simulador Teórico", description = "Cálculo instantâneo de capacidade por produto (inteira, meio-a-meio e com borda opcional) e simulador de consumo em lote (ADMIN e USER)")
public class CatalogCapacityController {

    private final ConsumptionAndCapacityService consumptionAndCapacityService;
    private final CatalogConverter catalogConverter;

    @GetMapping("/products/{productId}/capacity")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Calcular capacidade produtiva do produto", description = "Informa quantas unidades cabem no saldo atual e quais insumos são gargalo. Aceita secondHalfProductId (meio-a-meio) e productCrustId (borda opcional para pizzas oficiais) (ADMIN e USER).")
    public ResponseEntity<ProductCapacityResponseDTO> calculateCapacity(
            @PathVariable UUID poolId,
            @PathVariable UUID productId,
            @RequestParam(required = false) UUID secondHalfProductId,
            @RequestParam(required = false) UUID productCrustId
    ) {
        ProductCapacityResult result = consumptionAndCapacityService.calculateCapacity(
                poolId,
                productId,
                secondHalfProductId,
                productCrustId
        );
        return ResponseEntity.ok(catalogConverter.toCapacityResponse(result));
    }

    @PostMapping("/consumption-simulations")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Simular consumo teórico em lote", description = "Consolida o consumo teórico de uma combinação de itens (inteiros, meio-a-meio e com bordas) contra o estoque atual sem alterar saldos (ADMIN e USER).")
    public ResponseEntity<BatchSimulationResponseDTO> simulateBatch(
            @PathVariable UUID poolId,
            @Valid @RequestBody BatchSimulationRequestDTO request
    ) {
        BatchSimulationResult result = consumptionAndCapacityService.simulateBatch(
                poolId,
                catalogConverter.toBatchSimulationInputs(request.getItems())
        );
        return ResponseEntity.ok(catalogConverter.toBatchSimulationResponse(result));
    }
}