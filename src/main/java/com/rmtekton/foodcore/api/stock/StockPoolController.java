package com.rmtekton.foodcore.api.stock;

import com.rmtekton.foodcore.api.stock.dto.CreateStockPoolRequestDTO;
import com.rmtekton.foodcore.api.stock.dto.StockPoolResponseDTO;
import com.rmtekton.foodcore.api.stock.dto.UpdateStockPoolRequestDTO;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/stock-pools")
@RequiredArgsConstructor
@Tag(name = "Centros de Estoque (StockPools)", description = "Gestão de centros físicos de estoque compartilhado ou isolado (leitura ADMIN/USER; escrita exclusivo ADMIN)")
public class StockPoolController {

    private final StockPoolService stockPoolService;
    private final StockConverter stockConverter;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Criar centro de estoque", description = "Cadastra um novo StockPool ativo (exclusivo ADMIN).")
    public ResponseEntity<StockPoolResponseDTO> create(@Valid @RequestBody CreateStockPoolRequestDTO request) {
        StockPool created = stockPoolService.create(request.getName(), request.getDescription());
        return ResponseEntity.status(HttpStatus.CREATED).body(stockConverter.toPoolResponse(created));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Listar centros de estoque ativos", description = "Retorna todos os StockPools ativos ordenados por nome (ADMIN e USER).")
    public ResponseEntity<List<StockPoolResponseDTO>> listAll() {
        List<StockPoolResponseDTO> response = stockPoolService.findAllActive().stream()
                .map(stockConverter::toPoolResponse)
                .toList();
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{poolId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Consultar centro de estoque por ID", description = "Retorna os detalhes de um StockPool ativo (ADMIN e USER).")
    public ResponseEntity<StockPoolResponseDTO> getById(@PathVariable UUID poolId) {
        StockPool pool = stockPoolService.findActiveById(poolId);
        return ResponseEntity.ok(stockConverter.toPoolResponse(pool));
    }

    @PatchMapping("/{poolId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Atualizar centro de estoque", description = "Atualiza nome e descrição de um StockPool ativo (exclusivo ADMIN).")
    public ResponseEntity<StockPoolResponseDTO> update(
            @PathVariable UUID poolId,
            @Valid @RequestBody UpdateStockPoolRequestDTO request
    ) {
        StockPool updated = stockPoolService.update(poolId, request.getName(), request.getDescription());
        return ResponseEntity.ok(stockConverter.toPoolResponse(updated));
    }

    @DeleteMapping("/{poolId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Desativar centro de estoque", description = "Executa Soft Delete em um StockPool sem lojas ou insumos ativos vinculados (exclusivo ADMIN).")
    public ResponseEntity<Void> deactivate(@PathVariable UUID poolId) {
        stockPoolService.deactivate(poolId);
        return ResponseEntity.noContent().build();
    }
}