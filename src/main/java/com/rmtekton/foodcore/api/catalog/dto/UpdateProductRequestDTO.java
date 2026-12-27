package com.rmtekton.foodcore.api.catalog.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateProductRequestDTO {

    @Schema(description = "UUID opcional da base estrutural (obrigatório quando allowHalfAndHalf = true)")
    private UUID productBaseId;

    @Schema(description = "Novo nome comercial do produto", example = "Pizza Calabresa Especial G")
    @NotBlank(message = "O nome do produto é obrigatório")
    @Size(min = 2, max = 120, message = "O nome do produto deve ter entre 2 e 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String name;

    @Schema(description = "Novo SKU do produto dentro do StockPool", example = "PIZ-G-CALABRESA")
    @NotBlank(message = "O SKU do produto é obrigatório")
    @Size(min = 2, max = 60, message = "O SKU do produto deve ter entre 2 e 60 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String sku;

    @Schema(description = "Categoria do produto (SAVORY_PIZZA, SWEET_PIZZA, DRINK, COMBO)", example = "SAVORY_PIZZA")
    @NotBlank(message = "A categoria do produto é obrigatória")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String category;

    @Schema(description = "Nova descrição opcional para o cardápio virtual", example = "Molho de tomate artesanal, mussarela, calabresa fatiada e orégano")
    @Size(max = 500, message = "A descrição deve ter no máximo 500 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String description;

    @Schema(description = "Nova URL opcional da imagem (http:// ou https://)", example = "https://cdn.rmtekton.com/pizzas/calabresa-v2.jpg")
    @Size(max = 500, message = "A URL da imagem deve ter no máximo 500 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String imageUrl;

    @Schema(description = "Novo preço público de vitrine (2 casas decimais)", example = "52.90")
    @NotNull(message = "O preço de venda do produto é obrigatório")
    @DecimalMin(value = "0.00", message = "O preço de venda não pode ser negativo")
    @Digits(integer = 8, fraction = 2, message = "O preço de venda aceita até 8 dígitos inteiros e 2 casas decimais")
    private BigDecimal price;

    @Schema(description = "Indica se este sabor pode ser combinado em pizzas meio-a-meio (bloqueado quando promotional = true)", example = "true")
    @NotNull(message = "Informe se o produto permite montagem meio-a-meio")
    private Boolean allowHalfAndHalf;

    @Schema(description = "Indica se o produto ou combo é promocional/temporário (opcional; padrão false; bloqueia meio-a-meio e borda recheada)", example = "false")
    private Boolean promotional;

    @Schema(description = "Nova ficha técnica completa do produto (substitui integralmente a composição anterior)")
    @NotEmpty(message = "Todo produto deve possuir obrigatoriamente uma ficha técnica com pelo menos um insumo")
    @Size(max = 100, message = "A ficha técnica aceita no máximo 100 insumos")
    @Valid
    private List<RecipeIngredientRequestDTO> recipeItems;
}