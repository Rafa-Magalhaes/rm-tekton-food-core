package com.rmtekton.foodcore.api.stock;

import com.rmtekton.foodcore.api.stock.dto.CreateStockItemRequestDTO;
import com.rmtekton.foodcore.api.stock.dto.StockItemResponseDTO;
import com.rmtekton.foodcore.api.stock.dto.UpdateStockItemRequestDTO;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemService;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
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
@RequestMapping("/api/v1/stock-pools/{poolId}/items")
@RequiredArgsConstructor
@Tag(name = "Insumos do Estoque", description = "Cadastro (exclusivo ADMIN) e consulta de saldos e saúde de insumos (ADMIN e USER)")
public class StockItemController {

    private final StockItemService stockItemService;
    private final StockConverter stockConverter;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Cadastrar insumo no StockPool", description = "Cria um insumo com saldo inicial 0.000 e medida de embalagem padrão opcional (exclusivo ADMIN).")
    public ResponseEntity<StockItemResponseDTO> create(
            @PathVariable UUID poolId,
            @Valid @RequestBody CreateStockItemRequestDTO request
    ) {
        StockUnitOfMeasure unit = stockConverter.parseUnitOfMeasure(request.getUnitOfMeasure());
        StockItem created = stockItemService.create(
                poolId,
                request.getName(),
                request.getSku(),
                unit,
                request.getMinimumQuantity(),
                request.getPackageQuantity()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(stockConverter.toItemResponse(created));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Listar insumos ativos do StockPool", description = "Lista insumos ativos com saldo atual, mínimo, embalagem padrão e status de saúde (ADMIN e USER).")
    public ResponseEntity<List<StockItemResponseDTO>> listByPool(@PathVariable UUID poolId) {
        List<StockItemResponseDTO> response = stockItemService.findAllActiveByPool(poolId).stream()
                .map(stockConverter::toItemResponse)
                .toList();
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{itemId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Consultar insumo por ID no StockPool", description = "Retorna saldo, embalagem padrão e saúde de um insumo ativo pertencente ao StockPool (ADMIN e USER).")
    public ResponseEntity<StockItemResponseDTO> getById(@PathVariable UUID poolId, @PathVariable UUID itemId) {
        StockItem item = stockItemService.findActiveByIdAndPool(poolId, itemId);
        return ResponseEntity.ok(stockConverter.toItemResponse(item));
    }

    @PatchMapping("/{itemId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Atualizar dados cadastrais do insumo", description = "Atualiza nome, SKU, unidade, mínimo e medida da embalagem padrão sem alterar o saldo atual (exclusivo ADMIN).")
    public ResponseEntity<StockItemResponseDTO> update(
            @PathVariable UUID poolId,
            @PathVariable UUID itemId,
            @Valid @RequestBody UpdateStockItemRequestDTO request
    ) {
        StockUnitOfMeasure unit = stockConverter.parseUnitOfMeasure(request.getUnitOfMeasure());
        StockItem updated = stockItemService.update(
                poolId,
                itemId,
                request.getName(),
                request.getSku(),
                unit,
                request.getMinimumQuantity(),
                request.getPackageQuantity()
        );
        return ResponseEntity.ok(stockConverter.toItemResponse(updated));
    }

    @DeleteMapping("/{itemId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Desativar insumo", description = "Executa Soft Delete no insumo caso não esteja vinculado a bases ou receitas ativas (exclusivo ADMIN).")
    public ResponseEntity<Void> deactivate(@PathVariable UUID poolId, @PathVariable UUID itemId) {
        stockItemService.deactivate(poolId, itemId);
        return ResponseEntity.noContent().build();
    }
}