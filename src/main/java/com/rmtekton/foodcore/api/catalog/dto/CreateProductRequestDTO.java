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
public class CreateProductRequestDTO {

    @Schema(description = "UUID opcional da base estrutural (obrigatório quando allowHalfAndHalf = true; nulo para bebidas/combos)")
    private UUID productBaseId;

    @Schema(description = "Nome comercial do produto exibido no cardápio", example = "Pizza Calabresa G")
    @NotBlank(message = "O nome do produto é obrigatório")
    @Size(min = 2, max = 120, message = "O nome do produto deve ter entre 2 e 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String name;

    @Schema(description = "SKU único do produto dentro do StockPool", example = "PIZ-G-CALABRESA")
    @NotBlank(message = "O SKU do produto é obrigatório")
    @Size(min = 2, max = 60, message = "O SKU do produto deve ter entre 2 e 60 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String sku;

    @Schema(description = "Categoria do produto (SAVORY_PIZZA, SWEET_PIZZA, DRINK, COMBO)", example = "SAVORY_PIZZA")
    @NotBlank(message = "A categoria do produto é obrigatória")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String category;

    @Schema(description = "Descrição opcional exibida ao cliente no cardápio virtual", example = "Molho de tomate, mussarela, calabresa fatiada e orégano")
    @Size(max = 500, message = "A descrição deve ter no máximo 500 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String description;

    @Schema(description = "URL opcional da foto do produto (deve iniciar com http:// ou https://)", example = "https://cdn.rmtekton.com/pizzas/calabresa.jpg")
    @Size(max = 500, message = "A URL da imagem deve ter no máximo 500 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String imageUrl;

    @Schema(description = "Preço público de vitrine do produto (2 casas decimais)", example = "49.90")
    @NotNull(message = "O preço de venda do produto é obrigatório")
    @DecimalMin(value = "0.00", message = "O preço de venda não pode ser negativo")
    @Digits(integer = 8, fraction = 2, message = "O preço de venda aceita até 8 dígitos inteiros e 2 casas decimais")
    private BigDecimal price;

    @Schema(description = "Indica se este sabor pode ser combinado em pizzas meio-a-meio (bloqueado quando promotional = true)", example = "true")
    @NotNull(message = "Informe se o produto permite montagem meio-a-meio")
    private Boolean allowHalfAndHalf;

    @Schema(description = "Indica se o produto ou combo é promocional/temporário (opcional; padrão false; bloqueia meio-a-meio e borda recheada)", example = "false")
    private Boolean promotional;

    @Schema(description = "Ficha técnica obrigatória do produto (insumos do sabor/item; nunca incluir caixa/massa se já estiverem na base)")
    @NotEmpty(message = "Todo produto deve possuir obrigatoriamente uma ficha técnica com pelo menos um insumo")
    @Size(max = 100, message = "A ficha técnica aceita no máximo 100 insumos")
    @Valid
    private List<RecipeIngredientRequestDTO> recipeItems;
}