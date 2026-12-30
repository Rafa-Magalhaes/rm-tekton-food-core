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
public class CreateInternalOrderRequestDTO {

    @Schema(description = "Canal de origem do pedido (CASA, IFOOD ou 99FOOD)", example = "CASA")
    @NotBlank(message = "O canal do pedido é obrigatório")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String channel;

    @Schema(description = "Tipo do pedido (COMMERCIAL ou COURTESY; padrão COMMERCIAL; COURTESY exclusivo de CASA)", example = "COMMERCIAL")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String orderType;

    @Schema(description = "Modalidade do pedido (DELIVERY ou PICKUP)", example = "DELIVERY")
    @NotBlank(message = "A modalidade do pedido é obrigatória")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String fulfillmentType;

    @Schema(description = "Chave de idempotência para canal CASA (também aceita via header Idempotency-Key)", example = "whatsapp-20261230-001")
    @Size(max = 120, message = "A chave de idempotência deve ter no máximo 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String idempotencyKey;

    @Schema(description = "Identificador único externo do pedido no marketplace (obrigatório em IFOOD e 99FOOD)", example = "ifood-uuid-987654")
    @Size(max = 120, message = "O identificador externo deve ter no máximo 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String externalOrderId;

    @Schema(description = "Número curto herdado do marketplace exibido na cozinha (obrigatório em IFOOD e 99FOOD)", example = "4829")
    @Size(max = 40, message = "O número do pedido no marketplace deve ter no máximo 40 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String marketplaceOrderNumber;

    @Schema(description = "Indica se o pedido do canal CASA aguarda pagamento online antecipado", example = "false")
    private Boolean onlinePayment;

    @Schema(description = "Gateway de pagamento opcional (ex.: ASAAS)", example = "ASAAS")
    @Size(max = 30, message = "O nome do gateway deve ter no máximo 30 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String paymentGateway;

    @Schema(description = "Identificador opcional da cobrança externa no gateway", example = "pay_000123456789")
    @Size(max = 120, message = "O identificador externo do pagamento deve ter no máximo 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String externalPaymentId;

    @Schema(description = "Nome completo do cliente ou destinatário da cortesia", example = "João Pereira")
    @NotBlank(message = "O nome do cliente é obrigatório")
    @Size(min = 2, max = 120, message = "O nome do cliente deve ter entre 2 e 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String customerName;

    @Schema(description = "Telefone com DDD", example = "81988887777")
    @NotBlank(message = "O telefone do cliente é obrigatório")
    @Size(min = 8, max = 20, message = "O telefone deve ter entre 8 e 20 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String customerPhone;

    @Schema(description = "Endereço completo de entrega (obrigatório em DELIVERY)", example = "Rua das Flores, 210")
    @Size(max = 255, message = "O endereço deve ter no máximo 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String deliveryAddress;

    @Schema(description = "Bairro de entrega (obrigatório em DELIVERY)", example = "Prazeres")
    @Size(max = 120, message = "O bairro deve ter no máximo 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String deliveryNeighborhood;

    @Schema(description = "Complemento opcional", example = "Casa B")
    @Size(max = 120, message = "O complemento deve ter no máximo 120 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String deliveryComplement;

    @Schema(description = "Ponto de referência opcional", example = "Em frente à padaria")
    @Size(max = 255, message = "O ponto de referência deve ter no máximo 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String deliveryReference;

    @Schema(description = "Observações gerais (sachês, preparo)", example = "Sem azeitona e 2 ketchups")
    @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String notes;

    @Schema(description = "Taxa de entrega cobrada do cliente (sempre 0.00 em COURTESY e PICKUP)", example = "8.00")
    @DecimalMin(value = "0.00", message = "A taxa de entrega não pode ser negativa")
    @Digits(integer = 8, fraction = 2, message = "A taxa de entrega aceita até 8 dígitos inteiros e 2 casas decimais")
    private BigDecimal deliveryFee;

    @Schema(description = "Custo de frete repassado ao motoboy da casa (obrigatório preencher em COURTESY + DELIVERY e IFOOD entregue pela casa)", example = "8.00")
    @DecimalMin(value = "0.00", message = "O frete do motoboy não pode ser negativo")
    @Digits(integer = 8, fraction = 2, message = "O frete do motoboy aceita até 8 dígitos inteiros e 2 casas decimais")
    private BigDecimal courierDeliveryFee;

    @Schema(description = "Desconto manual concedido pela pizzaria no balcão/WhatsApp ou desconto informado pelo marketplace", example = "5.00")
    @DecimalMin(value = "0.00", message = "O desconto não pode ser negativo")
    @Digits(integer = 8, fraction = 2, message = "O desconto aceita até 8 dígitos inteiros e 2 casas decimais")
    private BigDecimal discountAmount;

    @Schema(description = "Valor total bruto informado pelo marketplace (usado apenas em IFOOD e 99FOOD — Zero Presunção ADR-005)", example = "62.50")
    @DecimalMin(value = "0.00", message = "O total do marketplace não pode ser negativo")
    @Digits(integer = 8, fraction = 2, message = "O total aceita até 8 dígitos inteiros e 2 casas decimais")
    private BigDecimal marketplaceTotalAmount;

    @Schema(description = "Código de cupom opcional", example = "DIADOSNAMORADOS")
    @Size(max = 60, message = "O código do cupom deve ter no máximo 60 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String couponCode;

    @Schema(description = "Confirmação explícita obrigatória (true) quando orderType = COURTESY (trava espelho do pop-up de confirmação)", example = "false")
    private Boolean courtesyConfirmed;

    @Schema(description = "Destinatário ou ação de divulgação (obrigatório quando orderType = COURTESY)", example = "Divulgação perfil @recifegastro")
    @Size(max = 255, message = "O motivo da cortesia deve ter no máximo 255 caracteres")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String courtesyReason;

    @Schema(description = "Lista de itens do pedido")
    @NotEmpty(message = "O pedido deve conter pelo menos um item")
    @Size(max = 100, message = "O pedido aceita no máximo 100 itens")
    @Valid
    private List<InternalOrderItemRequestDTO> items;

    @Schema(description = "Parcelas de pagamento (omitir/vazio em pedidos de COURTESY)")
    @Size(max = 4, message = "Um pedido aceita no máximo 4 parcelas de pagamento")
    @Valid
    private List<OrderPaymentRequestDTO> payments;
}