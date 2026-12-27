package com.rmtekton.foodcore.api.catalog;

import com.rmtekton.foodcore.api.catalog.dto.CreateProductRequestDTO;
import com.rmtekton.foodcore.api.catalog.dto.ProductResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.UpdateProductAvailabilityRequestDTO;
import com.rmtekton.foodcore.api.catalog.dto.UpdateProductRequestDTO;
import com.rmtekton.foodcore.domain.catalog.ProductCategory;
import com.rmtekton.foodcore.domain.catalog.ProductDetails;
import com.rmtekton.foodcore.domain.catalog.ProductService;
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
@RequestMapping("/api/v1/stock-pools/{poolId}/products")
@RequiredArgsConstructor
@Tag(name = "Cardápio e Fichas Técnicas", description = "Gestão de produtos com ficha técnica obrigatória (escrita exclusivo ADMIN; leitura e pausa manual ADMIN/USER)")
public class ProductController {

    private final ProductService productService;
    private final CatalogConverter catalogConverter;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Cadastrar produto com ficha técnica", description = "Cria um produto ativo já vinculado à sua ficha técnica obrigatória, base estrutural opcional e flag promotional (exclusivo ADMIN).")
    public ResponseEntity<ProductResponseDTO> create(
            @PathVariable UUID poolId,
            @Valid @RequestBody CreateProductRequestDTO request
    ) {
        ProductCategory category = catalogConverter.parseCategory(request.getCategory());
        ProductDetails created = productService.create(
                poolId,
                request.getProductBaseId(),
                request.getName(),
                request.getSku(),
                category,
                request.getDescription(),
                request.getImageUrl(),
                request.getPrice(),
                Boolean.TRUE.equals(request.getAllowHalfAndHalf()),
                Boolean.TRUE.equals(request.getPromotional()),
                catalogConverter.toIngredientInputs(request.getRecipeItems())
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(catalogConverter.toProductResponse(created));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Listar produtos ativos com ficha técnica", description = "Lista todos os produtos ativos do StockPool com base, ficha técnica, saldos atuais e motivos de pausa (ADMIN e USER).")
    public ResponseEntity<List<ProductResponseDTO>> listByPool(@PathVariable UUID poolId) {
        List<ProductResponseDTO> response = productService.findAllActiveByPool(poolId).stream()
                .map(catalogConverter::toProductResponse)
                .toList();
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{productId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Consultar produto e ficha técnica por ID", description = "Retorna os detalhes do produto, insumos da base, ficha técnica, saldos de estoque e motivos de pausa (ADMIN e USER).")
    public ResponseEntity<ProductResponseDTO> getById(
            @PathVariable UUID poolId,
            @PathVariable UUID productId
    ) {
        ProductDetails details = productService.findActiveByIdAndPool(poolId, productId);
        return ResponseEntity.ok(catalogConverter.toProductResponse(details));
    }

    @PatchMapping("/{productId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Atualizar produto e ficha técnica", description = "Atualiza dados de vitrine, preço, base estrutural, flag promotional e ficha técnica completa do produto (exclusivo ADMIN).")
    public ResponseEntity<ProductResponseDTO> update(
            @PathVariable UUID poolId,
            @PathVariable UUID productId,
            @Valid @RequestBody UpdateProductRequestDTO request
    ) {
        ProductCategory category = catalogConverter.parseCategory(request.getCategory());
        ProductDetails updated = productService.update(
                poolId,
                productId,
                request.getProductBaseId(),
                request.getName(),
                request.getSku(),
                category,
                request.getDescription(),
                request.getImageUrl(),
                request.getPrice(),
                Boolean.TRUE.equals(request.getAllowHalfAndHalf()),
                Boolean.TRUE.equals(request.getPromotional()),
                catalogConverter.toIngredientInputs(request.getRecipeItems())
        );
        return ResponseEntity.ok(catalogConverter.toProductResponse(updated));
    }

    @PatchMapping("/{productId}/availability")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Pausar ou despausar item individualmente no cardápio (ADR-003)", description = "Com available = false grava trava MANUAL somente neste produto; com available = true executa despausa soberana removendo todas as travas deste produto (ADMIN e USER).")
    public ResponseEntity<ProductResponseDTO> updateAvailability(
            @PathVariable UUID poolId,
            @PathVariable UUID productId,
            @Valid @RequestBody UpdateProductAvailabilityRequestDTO request
    ) {
        productService.updateAvailability(poolId, productId, Boolean.TRUE.equals(request.getAvailable()));
        ProductDetails refreshed = productService.findActiveByIdAndPool(poolId, productId);
        return ResponseEntity.ok(catalogConverter.toProductResponse(refreshed));
    }

    @DeleteMapping("/{productId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Desativar produto", description = "Executa Soft Delete no produto e remove-o imediatamente do cardápio virtual (exclusivo ADMIN).")
    public ResponseEntity<Void> deactivate(
            @PathVariable UUID poolId,
            @PathVariable UUID productId
    ) {
        productService.deactivate(poolId, productId);
        return ResponseEntity.noContent().build();
    }
}