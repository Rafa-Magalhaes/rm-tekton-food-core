package com.rmtekton.foodcore.api.catalog;

import com.rmtekton.foodcore.api.catalog.dto.CreateProductCrustRequestDTO;
import com.rmtekton.foodcore.api.catalog.dto.ProductCrustResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.UpdateProductAvailabilityRequestDTO;
import com.rmtekton.foodcore.api.catalog.dto.UpdateProductCrustRequestDTO;
import com.rmtekton.foodcore.domain.catalog.ProductCrustDetails;
import com.rmtekton.foodcore.domain.catalog.ProductCrustService;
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
@RequestMapping("/api/v1/stock-pools/{poolId}/product-crusts")
@RequiredArgsConstructor
@Tag(name = "Bordas Recheadas", description = "Gestão de bordas recheadas com ficha técnica obrigatória (escrita exclusivo ADMIN; leitura e pausa individual ADMIN/USER)")
public class ProductCrustController {

    private final ProductCrustService productCrustService;
    private final CatalogConverter catalogConverter;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Cadastrar borda recheada", description = "Cria uma borda ativa vinculada a uma base estrutural com allowCrust = true e ficha técnica obrigatória (exclusivo ADMIN).")
    public ResponseEntity<ProductCrustResponseDTO> create(
            @PathVariable UUID poolId,
            @Valid @RequestBody CreateProductCrustRequestDTO request
    ) {
        ProductCrustDetails created = productCrustService.create(
                poolId,
                request.getProductBaseId(),
                request.getName(),
                request.getSku(),
                request.getDescription(),
                request.getPrice(),
                catalogConverter.toIngredientInputs(request.getRecipeItems())
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(catalogConverter.toCrustResponse(created));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Listar bordas ativas com ficha técnica", description = "Lista todas as bordas ativas do StockPool com receita, saldos e motivos de pausa (ADMIN e USER).")
    public ResponseEntity<List<ProductCrustResponseDTO>> listByPool(@PathVariable UUID poolId) {
        List<ProductCrustResponseDTO> response = productCrustService.findAllActiveByPool(poolId).stream()
                .map(catalogConverter::toCrustResponse)
                .toList();
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{crustId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Consultar borda recheada por ID", description = "Retorna os detalhes da borda, ficha técnica, saldos de estoque e motivos de pausa (ADMIN e USER).")
    public ResponseEntity<ProductCrustResponseDTO> getById(
            @PathVariable UUID poolId,
            @PathVariable UUID crustId
    ) {
        ProductCrustDetails details = productCrustService.findActiveByIdAndPool(poolId, crustId);
        return ResponseEntity.ok(catalogConverter.toCrustResponse(details));
    }

    @PatchMapping("/{crustId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Atualizar borda recheada e ficha técnica", description = "Atualiza dados cadastrais, base estrutural, preço e ficha técnica completa da borda (exclusivo ADMIN).")
    public ResponseEntity<ProductCrustResponseDTO> update(
            @PathVariable UUID poolId,
            @PathVariable UUID crustId,
            @Valid @RequestBody UpdateProductCrustRequestDTO request
    ) {
        ProductCrustDetails updated = productCrustService.update(
                poolId,
                crustId,
                request.getProductBaseId(),
                request.getName(),
                request.getSku(),
                request.getDescription(),
                request.getPrice(),
                catalogConverter.toIngredientInputs(request.getRecipeItems())
        );
        return ResponseEntity.ok(catalogConverter.toCrustResponse(updated));
    }

    @PatchMapping("/{crustId}/availability")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Pausar ou despausar borda individualmente", description = "Pausa gravando trava MANUAL somente nesta borda ou executa despausa soberana removendo todas as travas desta borda (ADMIN e USER).")
    public ResponseEntity<ProductCrustResponseDTO> updateAvailability(
            @PathVariable UUID poolId,
            @PathVariable UUID crustId,
            @Valid @RequestBody UpdateProductAvailabilityRequestDTO request
    ) {
        ProductCrustDetails updated = productCrustService.updateAvailability(
                poolId,
                crustId,
                Boolean.TRUE.equals(request.getAvailable())
        );
        return ResponseEntity.ok(catalogConverter.toCrustResponse(updated));
    }

    @DeleteMapping("/{crustId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Desativar borda recheada", description = "Executa Soft Delete na borda e remove-a imediatamente do cardápio público (exclusivo ADMIN).")
    public ResponseEntity<Void> deactivate(
            @PathVariable UUID poolId,
            @PathVariable UUID crustId
    ) {
        productCrustService.deactivate(poolId, crustId);
        return ResponseEntity.noContent().build();
    }
}