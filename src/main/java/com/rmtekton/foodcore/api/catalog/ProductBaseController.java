package com.rmtekton.foodcore.api.catalog;

import com.rmtekton.foodcore.api.catalog.dto.CreateProductBaseRequestDTO;
import com.rmtekton.foodcore.api.catalog.dto.ProductBaseResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.UpdateProductBaseRequestDTO;
import com.rmtekton.foodcore.domain.catalog.ProductBaseDetails;
import com.rmtekton.foodcore.domain.catalog.ProductBaseService;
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
@RequestMapping("/api/v1/stock-pools/{poolId}/product-bases")
@RequiredArgsConstructor
@Tag(name = "Bases Estruturais", description = "Gestão de bases estruturais (ex.: Pizza G = Massa G + Caixa G) por centro de estoque (leitura ADMIN/USER; escrita exclusivo ADMIN)")
public class ProductBaseController {

    private final ProductBaseService productBaseService;
    private final CatalogConverter catalogConverter;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Criar base estrutural", description = "Cadastra uma base estrutural com insumos fixos consumidos a 100% e flag opcional allowCrust (exclusivo ADMIN).")
    public ResponseEntity<ProductBaseResponseDTO> create(
            @PathVariable UUID poolId,
            @Valid @RequestBody CreateProductBaseRequestDTO request
    ) {
        ProductBaseDetails created = productBaseService.create(
                poolId,
                request.getName(),
                request.getCode(),
                Boolean.TRUE.equals(request.getAllowCrust()),
                catalogConverter.toIngredientInputs(request.getItems())
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(catalogConverter.toBaseResponse(created));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Listar bases estruturais ativas", description = "Retorna todas as bases estruturais ativas do StockPool com seus insumos e saldos (ADMIN e USER).")
    public ResponseEntity<List<ProductBaseResponseDTO>> listByPool(@PathVariable UUID poolId) {
        List<ProductBaseResponseDTO> response = productBaseService.findAllActiveByPool(poolId).stream()
                .map(catalogConverter::toBaseResponse)
                .toList();
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{baseId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Consultar base estrutural por ID", description = "Retorna uma base estrutural ativa do StockPool com sua composição (ADMIN e USER).")
    public ResponseEntity<ProductBaseResponseDTO> getById(
            @PathVariable UUID poolId,
            @PathVariable UUID baseId
    ) {
        ProductBaseDetails details = productBaseService.findActiveByIdAndPool(poolId, baseId);
        return ResponseEntity.ok(catalogConverter.toBaseResponse(details));
    }

    @PatchMapping("/{baseId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Atualizar base estrutural", description = "Atualiza nome, código, flag allowCrust e composição completa de insumos fixos da base (exclusivo ADMIN).")
    public ResponseEntity<ProductBaseResponseDTO> update(
            @PathVariable UUID poolId,
            @PathVariable UUID baseId,
            @Valid @RequestBody UpdateProductBaseRequestDTO request
    ) {
        ProductBaseDetails updated = productBaseService.update(
                poolId,
                baseId,
                request.getName(),
                request.getCode(),
                Boolean.TRUE.equals(request.getAllowCrust()),
                catalogConverter.toIngredientInputs(request.getItems())
        );
        return ResponseEntity.ok(catalogConverter.toBaseResponse(updated));
    }

    @DeleteMapping("/{baseId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Desativar base estrutural", description = "Executa Soft Delete na base caso não existam produtos ou bordas ativas vinculados (exclusivo ADMIN).")
    public ResponseEntity<Void> deactivate(
            @PathVariable UUID poolId,
            @PathVariable UUID baseId
    ) {
        productBaseService.deactivate(poolId, baseId);
        return ResponseEntity.noContent().build();
    }
}