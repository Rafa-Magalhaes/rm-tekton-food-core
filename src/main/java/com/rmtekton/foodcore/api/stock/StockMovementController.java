package com.rmtekton.foodcore.api.stock;

import com.rmtekton.foodcore.api.stock.dto.RegisterStockMovementRequestDTO;
import com.rmtekton.foodcore.api.stock.dto.StockMovementResponseDTO;
import com.rmtekton.foodcore.domain.stock.StockMovement;
import com.rmtekton.foodcore.domain.stock.StockMovementService;
import com.rmtekton.foodcore.domain.stock.StockMovementType;
import com.rmtekton.foodcore.infrastructure.security.JwtAuthenticationToken;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/stock-pools/{poolId}/items/{itemId}/movements")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Movimentações de Estoque (Ledger)", description = "Registro auditável com lock pessimista, suporte a embalagens e extrato imutável (exclusivo ADMIN)")
public class StockMovementController {

    private final StockMovementService stockMovementService;
    private final StockConverter stockConverter;

    @PostMapping
    @Operation(summary = "Registrar movimentação de estoque", description = "Aplica entrada direta ou por embalagens (RESTOCK), saída por venda, perda ou ajuste de inventário sob lock pessimista (ADR-003).")
    public ResponseEntity<StockMovementResponseDTO> register(
            @PathVariable UUID poolId,
            @PathVariable UUID itemId,
            @Valid @RequestBody RegisterStockMovementRequestDTO request,
            JwtAuthenticationToken authentication
    ) {
        StockMovementType movementType = stockConverter.parseMovementType(request.getMovementType());
        StockMovement movement = stockMovementService.registerMovement(
                poolId,
                itemId,
                request.getStoreId(),
                authentication.getUserId(),
                movementType,
                request.getQuantity(),
                request.getPackageCount(),
                request.getOverridePackageQuantity(),
                request.getReason()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(stockConverter.toMovementResponse(movement));
    }

    @GetMapping
    @Operation(summary = "Consultar extrato de movimentações do insumo", description = "Retorna o histórico imutável (mais recente primeiro) com snapshots preservados.")
    public ResponseEntity<List<StockMovementResponseDTO>> listHistory(
            @PathVariable UUID poolId,
            @PathVariable UUID itemId
    ) {
        List<StockMovementResponseDTO> history = stockMovementService.findItemHistory(poolId, itemId).stream()
                .map(stockConverter::toMovementResponse)
                .toList();
        return ResponseEntity.ok(history);
    }
}