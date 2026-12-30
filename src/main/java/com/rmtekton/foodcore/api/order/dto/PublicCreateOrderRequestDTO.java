package com.rmtekton.foodcore.api.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class PublicCreateOrderRequestDTO {

    @Schema(description = "Modalidade do pedido (DELIVERY ou PICKUP)", example = "DELIVERY")
    @NotBlank(message = "A modalidade do pedido é obrigatória")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String fulfillmentType;

    @Schema(description = "Indica se o cliente pagará online antecipadamente (ex.: PIX via Asaas); padrão false (pagamento na entrega)", example = "true")
    private Boolean onlinePayment;

    @Schema(description = "Gateway opcional quando onlinePayment = true (ex.: ASAAS)", example = "ASAAS")
    @Size(max = 30, message = "O nome do gateway deve ter no máximo 30 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String paymentGateway;

    @Schema(description = "Identificador opcional da cobrança externa gerada no gateway", example = "pay_000123456789")
    @Size(max = 120, message = "O identificador externo do pagamento deve ter no máximo 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String externalPaymentId;

    @Schema(description = "Nome completo do cliente", example = "Maria Silva")
    @NotBlank(message = "O nome do cliente é obrigatório")
    @Size(min = 2, max = 120, message = "O nome do cliente deve ter entre 2 e 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String customerName;

    @Schema(description = "Telefone/WhatsApp com DDD", example = "(81) 99999-1234")
    @NotBlank(message = "O telefone do cliente é obrigatório")
    @Size(min = 8, max = 20, message = "O telefone deve ter entre 8 e 20 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String customerPhone;

    @Schema(description = "Endereço completo de entrega (obrigatório em DELIVERY)", example = "Av. Bernardo Vieira de Melo, 1500")
    @Size(max = 255, message = "O endereço deve ter no máximo 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String deliveryAddress;

    @Schema(description = "Bairro de entrega (obrigatório em DELIVERY)", example = "Piedade")
    @Size(max = 120, message = "O bairro deve ter no máximo 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String deliveryNeighborhood;

    @Schema(description = "Complemento opcional (apto, bloco, casa)", example = "Apto 402")
    @Size(max = 120, message = "O complemento deve ter no máximo 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String deliveryComplement;

    @Schema(description = "Ponto de referência opcional", example = "Próximo ao supermercado")
    @Size(max = 255, message = "O ponto de referência deve ter no máximo 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String deliveryReference;

    @Schema(description = "Observações gerais e solicitação de sachês cortesia", example = "Enviar sachês de ketchup e maionese")
    @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String notes;

    @Schema(description = "Taxa de entrega aplicável em DELIVERY (0.00 ou omitida em PICKUP)", example = "8.00")
    @DecimalMin(value = "0.00", message = "A taxa de entrega não pode ser negativa")
    @Digits(integer = 8, fraction = 2, message = "A taxa de entrega aceita até 8 dígitos inteiros e 2 casas decimais")
    private BigDecimal deliveryFee;

    @Schema(description = "Código de cupom opcional (validação completa acoplada no Slice 4B)", example = "INFLUENCIADOR")
    @Size(max = 60, message = "O código do cupom deve ter no máximo 60 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String couponCode;

    @Schema(description = "Lista de itens do pedido")
    @NotEmpty(message = "O pedido deve conter pelo menos um item")
    @Size(max = 100, message = "O pedido aceita no máximo 100 itens")
    @Valid
    private List<PublicOrderItemRequestDTO> items;

    @Schema(description = "Parcelas de pagamento (1 parcela de 100% se online; até 4 parcelas se na entrega)")
    @Size(max = 4, message = "Um pedido aceita no máximo 4 parcelas de pagamento")
    @Valid
    private List<OrderPaymentRequestDTO> payments;
}