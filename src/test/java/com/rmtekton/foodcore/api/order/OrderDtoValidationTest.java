package com.rmtekton.foodcore.api.order;

import com.rmtekton.foodcore.api.order.dto.CancelOrderRequestDTO;
import com.rmtekton.foodcore.api.order.dto.ConfirmOrderPaymentRequestDTO;
import com.rmtekton.foodcore.api.order.dto.CreateInternalOrderRequestDTO;
import com.rmtekton.foodcore.api.order.dto.InternalOrderItemRequestDTO;
import com.rmtekton.foodcore.api.order.dto.OrderPaymentRequestDTO;
import com.rmtekton.foodcore.api.order.dto.PaymentWebhookRequestDTO;
import com.rmtekton.foodcore.api.order.dto.PublicCancellationRequestDTO;
import com.rmtekton.foodcore.api.order.dto.PublicCreateOrderRequestDTO;
import com.rmtekton.foodcore.api.order.dto.PublicOrderItemRequestDTO;
import com.rmtekton.foodcore.api.order.dto.UpdateManualPaymentStatusRequestDTO;
import com.rmtekton.foodcore.api.order.dto.UpdateOrderStatusRequestDTO;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrderDtoValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Nested
    @DisplayName("Cenários Padrão de Validação dos DTOs de Pedido")
    class StandardScenarios {

        @Test
        @DisplayName("Deve aceitar DTOs válidos de checkout público, pedido interno, confirmação de pagamento e webhook")
        void shouldAcceptValidOrderDtos() {
            PublicCreateOrderRequestDTO publicDto = PublicCreateOrderRequestDTO.builder()
                    .fulfillmentType("DELIVERY")
                    .onlinePayment(true)
                    .paymentGateway("ASAAS")
                    .customerName("Maria Silva")
                    .customerPhone("(81) 99999-1234")
                    .deliveryAddress("Av. Bernardo Vieira de Melo, 1500")
                    .deliveryNeighborhood("Piedade")
                    .deliveryFee(new BigDecimal("8.00"))
                    .items(List.of(PublicOrderItemRequestDTO.builder()
                            .primaryProductId(UUID.randomUUID())
                            .quantity(1)
                            .notes("Sem cebola")
                            .build()))
                    .payments(List.of(OrderPaymentRequestDTO.builder()
                            .paymentMethod("PIX")
                            .amount(new BigDecimal("57.90"))
                            .build()))
                    .build();

            CreateInternalOrderRequestDTO internalDto = CreateInternalOrderRequestDTO.builder()
                    .channel("CASA")
                    .orderType("COURTESY")
                    .fulfillmentType("DELIVERY")
                    .customerName("Influenciador Recife")
                    .customerPhone("81988887777")
                    .deliveryAddress("Rua Boa Viagem, 100")
                    .deliveryNeighborhood("Boa Viagem")
                    .courierDeliveryFee(new BigDecimal("10.00"))
                    .courtesyConfirmed(true)
                    .courtesyReason("Divulgação Instagram")
                    .items(List.of(InternalOrderItemRequestDTO.builder()
                            .primaryProductId(UUID.randomUUID())
                            .quantity(1)
                            .build()))
                    .build();

            ConfirmOrderPaymentRequestDTO confirmPlannedDto = ConfirmOrderPaymentRequestDTO.builder()
                    .confirmAsPlanned(true)
                    .build();

            ConfirmOrderPaymentRequestDTO confirmCustomDto = ConfirmOrderPaymentRequestDTO.builder()
                    .confirmAsPlanned(false)
                    .payments(List.of(OrderPaymentRequestDTO.builder()
                            .paymentMethod("CASH")
                            .amount(new BigDecimal("8.00"))
                            .cashReceived(new BigDecimal("10.00"))
                            .build()))
                    .build();

            PaymentWebhookRequestDTO webhookDto = PaymentWebhookRequestDTO.builder()
                    .externalPaymentId("pay_asaas_123")
                    .build();

            assertThat(validator.validate(publicDto)).isEmpty();
            assertThat(validator.validate(internalDto)).isEmpty();
            assertThat(validator.validate(confirmPlannedDto)).isEmpty();
            assertThat(validator.validate(confirmCustomDto)).isEmpty();
            assertThat(validator.validate(webhookDto)).isEmpty();
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros (Anti-XSS, Limites Numéricos e Validações Cruzadas)")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve bloquear tags HTML/XSS em campos de texto livre de todos os DTOs de pedido")
        void shouldRejectXssPayloadsInOrderTextFields() {
            PublicCreateOrderRequestDTO xssPublic = PublicCreateOrderRequestDTO.builder()
                    .fulfillmentType("DELIVERY")
                    .customerName("<script>alert(1)</script>")
                    .customerPhone("81999990000")
                    .deliveryAddress("Rua <img src=x>")
                    .deliveryNeighborhood("<b>Piedade</b>")
                    .notes("Sem cebola <script>")
                    .items(List.of(PublicOrderItemRequestDTO.builder()
                            .primaryProductId(UUID.randomUUID())
                            .quantity(1)
                            .notes("<svg onload=alert(1)>")
                            .build()))
                    .build();

            CancelOrderRequestDTO xssCancel = CancelOrderRequestDTO.builder()
                    .cancellationCategory("OTHER")
                    .cancellationReason("Cliente <script>cancelou</script>")
                    .build();

            PublicCancellationRequestDTO xssPublicCancel = PublicCancellationRequestDTO.builder()
                    .reason("<b>Desisti</b>")
                    .build();

            UpdateOrderStatusRequestDTO xssStatus = UpdateOrderStatusRequestDTO.builder()
                    .status("PREPARING")
                    .notes("<iframe src=x>")
                    .build();

            UpdateManualPaymentStatusRequestDTO xssManualPayment = UpdateManualPaymentStatusRequestDTO.builder()
                    .paymentStatus("REFUNDED")
                    .reason("<script>estorno</script>")
                    .build();

            assertThat(validator.validate(xssPublic)).hasSize(5);
            assertThat(validator.validate(xssCancel)).hasSize(1);
            assertThat(validator.validate(xssPublicCancel)).hasSize(1);
            assertThat(validator.validate(xssStatus)).hasSize(1);
            assertThat(validator.validate(xssManualPayment)).hasSize(1);
        }

        @Test
        @DisplayName("Deve rejeitar combinações inválidas em ConfirmOrderPaymentRequestDTO e PaymentWebhookRequestDTO")
        void shouldRejectInvalidCrossFieldSelections() {
            ConfirmOrderPaymentRequestDTO plannedWithPayments = ConfirmOrderPaymentRequestDTO.builder()
                    .confirmAsPlanned(true)
                    .payments(List.of(OrderPaymentRequestDTO.builder()
                            .paymentMethod("PIX")
                            .amount(new BigDecimal("50.00"))
                            .build()))
                    .build();

            ConfirmOrderPaymentRequestDTO customWithoutPayments = ConfirmOrderPaymentRequestDTO.builder()
                    .confirmAsPlanned(false)
                    .build();

            PaymentWebhookRequestDTO emptyWebhook = PaymentWebhookRequestDTO.builder()
                    .build();

            Set<ConstraintViolation<ConfirmOrderPaymentRequestDTO>> v1 = validator.validate(plannedWithPayments);
            Set<ConstraintViolation<ConfirmOrderPaymentRequestDTO>> v2 = validator.validate(customWithoutPayments);
            Set<ConstraintViolation<PaymentWebhookRequestDTO>> v3 = validator.validate(emptyWebhook);

            assertThat(v1).isNotEmpty();
            assertThat(v2).isNotEmpty();
            assertThat(v3).isNotEmpty();
        }

        @Test
        @DisplayName("Deve rejeitar valores monetários negativos, fração de 3 casas e quantidades fora do limite")
        void shouldRejectInvalidMonetaryScalesAndQuantities() {
            OrderPaymentRequestDTO invalidPayment = OrderPaymentRequestDTO.builder()
                    .paymentMethod("CASH")
                    .amount(new BigDecimal("0.00"))
                    .cashReceived(new BigDecimal("10.123"))
                    .build();

            PublicOrderItemRequestDTO invalidItem = PublicOrderItemRequestDTO.builder()
                    .primaryProductId(UUID.randomUUID())
                    .quantity(101)
                    .build();

            assertThat(validator.validate(invalidPayment)).hasSize(2);
            assertThat(validator.validate(invalidItem)).hasSize(1);
        }
    }
}