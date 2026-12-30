package com.rmtekton.foodcore.api.order.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class ConfirmOrderPaymentRequestDTO {

    @Schema(description = "true confirma com 1 clique exatamente as parcelas planejadas; false exige informar a composição real recebida na entrega", example = "true")
    @NotNull(message = "Informe se a confirmação segue exatamente o pagamento planejado")
    private Boolean confirmAsPlanned;

    @Schema(description = "Composição real das parcelas recebidas (obrigatório quando confirmAsPlanned = false; omitir quando true)")
    @Size(max = 4, message = "Um pedido aceita no máximo 4 parcelas de pagamento")
    @Valid
    private List<OrderPaymentRequestDTO> payments;

    @JsonIgnore
    @AssertTrue(message = "Informe a lista de parcelas reais apenas quando confirmAsPlanned for false")
    public boolean isConfirmationSelectionValid() {
        if (this.confirmAsPlanned == null) {
            return true;
        }
        boolean hasPayments = this.payments != null && !this.payments.isEmpty();
        return Boolean.TRUE.equals(this.confirmAsPlanned) ? !hasPayments : hasPayments;
    }
}