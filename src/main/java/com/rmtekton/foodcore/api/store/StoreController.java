package com.rmtekton.foodcore.api.store;

import com.rmtekton.foodcore.api.store.dto.CreateStoreRequestDTO;
import com.rmtekton.foodcore.api.store.dto.StoreResponseDTO;
import com.rmtekton.foodcore.api.store.dto.UpdateStoreRequestDTO;
import com.rmtekton.foodcore.domain.store.Store;
import com.rmtekton.foodcore.domain.store.StoreService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/stores")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Lojas e Marcas (Multi-Loja)", description = "Gestão administrativa de lojas/marcas vinculadas aos centros de estoque")
public class StoreController {

    private final StoreService storeService;
    private final StoreConverter storeConverter;

    @PostMapping
    @Operation(summary = "Cadastrar loja", description = "Cria uma loja/marca ativa vinculada a um StockPool ativo e link opcional do iFood (exclusivo ADMIN).")
    public ResponseEntity<StoreResponseDTO> create(@Valid @RequestBody CreateStoreRequestDTO request) {
        Store created = storeService.create(
                request.getName(),
                request.getCode(),
                request.getStockPoolId(),
                request.getIfoodStoreUrl()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(storeConverter.toResponse(created));
    }

    @GetMapping
    @Operation(summary = "Listar lojas ativas", description = "Lista todas as lojas ativas, com filtro opcional por stockPoolId (exclusivo ADMIN).")
    public ResponseEntity<List<StoreResponseDTO>> listAll(@RequestParam(required = false) UUID stockPoolId) {
        List<StoreResponseDTO> response = storeService.findAllActive(stockPoolId).stream()
                .map(storeConverter::toResponse)
                .toList();
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{storeId}")
    @Operation(summary = "Consultar loja por ID", description = "Retorna os detalhes de uma loja ativa (exclusivo ADMIN).")
    public ResponseEntity<StoreResponseDTO> getById(@PathVariable UUID storeId) {
        Store store = storeService.findActiveById(storeId);
        return ResponseEntity.ok(storeConverter.toResponse(store));
    }

    @PatchMapping("/{storeId}")
    @Operation(summary = "Atualizar loja", description = "Atualiza dados cadastrais, link do iFood e vínculo de StockPool de uma loja ativa (exclusivo ADMIN).")
    public ResponseEntity<StoreResponseDTO> update(
            @PathVariable UUID storeId,
            @Valid @RequestBody UpdateStoreRequestDTO request
    ) {
        Store updated = storeService.update(
                storeId,
                request.getName(),
                request.getCode(),
                request.getStockPoolId(),
                request.getIfoodStoreUrl()
        );
        return ResponseEntity.ok(storeConverter.toResponse(updated));
    }

    @DeleteMapping("/{storeId}")
    @Operation(summary = "Desativar loja", description = "Executa Soft Delete na loja preservando histórico (exclusivo ADMIN).")
    public ResponseEntity<Void> deactivate(@PathVariable UUID storeId) {
        storeService.deactivate(storeId);
        return ResponseEntity.noContent().build();
    }
}