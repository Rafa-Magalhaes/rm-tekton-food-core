package com.rmtekton.foodcore.api.order.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class OrderPaymentRequestDTO {

    @Schema(description = "Modalidade da parcela (PIX, CREDIT_CARD, DEBIT_CARD, CASH ou ONLINE_MARKETPLACE — esta última bloqueada no canal CASA)", example = "PIX")
    @NotBlank(message = "A forma de pagamento é obrigatória")
    @Pattern(regexp = "^[^<>]*$", message = "Caracteres inválidos detectados")
    private String paymentMethod;

    @Schema(description = "Valor exato desta parcela (a soma das parcelas deve igualar o totalAmount)", example = "50.00")
    @NotNull(message = "O valor da parcela de pagamento é obrigatório")
    @DecimalMin(value = "0.01", message = "O valor da parcela deve ser maior que zero")
    @Digits(integer = 8, fraction = 2, message = "O valor da parcela aceita até 8 dígitos inteiros e 2 casas decimais")
    private BigDecimal amount;

    @Schema(description = "Valor total entregue em espécie (apenas para CASH em CASA/IFOOD; troco via PIX calculado como cashReceived - amount)", example = "10.00")
    @DecimalMin(value = "0.01", message = "O valor entregue em espécie deve ser maior que zero")
    @Digits(integer = 8, fraction = 2, message = "O valor em espécie aceita até 8 dígitos inteiros e 2 casas decimais")
    private BigDecimal cashReceived;
}