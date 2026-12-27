package com.rmtekton.foodcore.api.catalog;

import com.rmtekton.foodcore.api.catalog.dto.PublicMenuCrustResponseDTO;
import com.rmtekton.foodcore.api.catalog.dto.PublicMenuProductResponseDTO;
import com.rmtekton.foodcore.domain.catalog.ProductCrustService;
import com.rmtekton.foodcore.domain.catalog.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/public/stores")
@RequiredArgsConstructor
@Tag(name = "Cardápio Virtual Público", description = "Vitrine pública de produtos e bordas disponíveis da loja (sem exposição de estoque ou ficha técnica)")
public class PublicMenuController {

    private final ProductService productService;
    private final ProductCrustService productCrustService;
    private final CatalogConverter catalogConverter;

    @GetMapping("/{storeCode}/menu")
    @Operation(
            summary = "Consultar cardápio virtual público da loja",
            description = "Retorna apenas produtos ativos e disponíveis (available = true) da loja informada. Itens pausados individualmente ou em lote ficam ocultos imediatamente.",
            security = {}
    )
    public ResponseEntity<List<PublicMenuProductResponseDTO>> getPublicMenu(@PathVariable String storeCode) {
        List<PublicMenuProductResponseDTO> menu = productService.findPublicMenuByStoreCode(storeCode).stream()
                .map(catalogConverter::toPublicMenuResponse)
                .toList();
        return ResponseEntity.ok(menu);
    }

    @GetMapping("/{storeCode}/crusts")
    @Operation(
            summary = "Consultar bordas recheadas públicas disponíveis da loja",
            description = "Retorna apenas bordas ativas e disponíveis (available = true) da loja informada (sem ficha técnica nem estoque). Aplicáveis apenas a pizzas não promocionais cuja base possui allowCrust = true.",
            security = {}
    )
    public ResponseEntity<List<PublicMenuCrustResponseDTO>> getPublicCrusts(@PathVariable String storeCode) {
        List<PublicMenuCrustResponseDTO> crusts = productCrustService.findPublicCrustsByStoreCode(storeCode).stream()
                .map(catalogConverter::toPublicCrustResponse)
                .toList();
        return ResponseEntity.ok(crusts);
    }
}