package com.rmtekton.foodcore.api.order;

import com.rmtekton.foodcore.api.order.dto.CancelOrderRequestDTO;
import com.rmtekton.foodcore.api.order.dto.ConfirmOrderPaymentRequestDTO;
import com.rmtekton.foodcore.api.order.dto.CourtesySummaryResponseDTO;
import com.rmtekton.foodcore.api.order.dto.CreateInternalOrderRequestDTO;
import com.rmtekton.foodcore.api.order.dto.OrderResponseDTO;
import com.rmtekton.foodcore.api.order.dto.RejectCancellationRequestDTO;
import com.rmtekton.foodcore.api.order.dto.UpdateManualPaymentStatusRequestDTO;
import com.rmtekton.foodcore.api.order.dto.UpdateOrderStatusRequestDTO;
import com.rmtekton.foodcore.domain.order.CancellationCategory;
import com.rmtekton.foodcore.domain.order.CourtesySummaryResult;
import com.rmtekton.foodcore.domain.order.CreateOrderCommand;
import com.rmtekton.foodcore.domain.order.OrderCreationResult;
import com.rmtekton.foodcore.domain.order.OrderDetails;
import com.rmtekton.foodcore.domain.order.OrderPaymentService;
import com.rmtekton.foodcore.domain.order.OrderSearchFilter;
import com.rmtekton.foodcore.domain.order.OrderService;
import com.rmtekton.foodcore.domain.order.OrderStatus;
import com.rmtekton.foodcore.domain.order.PaymentStatus;
import com.rmtekton.foodcore.infrastructure.security.JwtAuthenticationToken;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Pedidos e Operação Interna", description = "Lançamento balcão/WhatsApp/cortesia/marketplaces, filtros de cluster, ciclo de vida com baixa no despacho, antifraude e prestação de contas")
public class OrderController {

    private final OrderService orderService;
    private final OrderPaymentService orderPaymentService;
    private final OrderConverter orderConverter;

    @PostMapping("/stores/{storeId}/orders")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(
            summary = "Lançar pedido interno, cortesia ou ingerir pedido de marketplace",
            description = "Aceita pedidos do canal CASA (balcão/WhatsApp com desconto manual ou COURTESY com courtesyConfirmed = true) e ingestão idempotente de IFOOD/99FOOD (ADMIN e USER)."
    )
    public ResponseEntity<OrderResponseDTO> createInternalOrder(
            @PathVariable UUID storeId,
            @RequestHeader(name = "Idempotency-Key", required = false) String headerIdempotencyKey,
            @Valid @RequestBody CreateInternalOrderRequestDTO request,
            JwtAuthenticationToken authentication
    ) {
        CreateOrderCommand command = orderConverter.toInternalCreateCommand(
                storeId,
                headerIdempotencyKey,
                request,
                authentication.getUserId()
        );
        OrderCreationResult result = orderService.createOrder(command);
        HttpStatus status = result.isCreated() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(orderConverter.toResponse(result.getDetails()));
    }

    @GetMapping("/orders")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(
            summary = "Consultar pedidos com filtros combináveis de cluster",
            description = "Filtra por loja, StockPool, canal, tipo (COMMERCIAL/COURTESY), modalidade, status, pagamento, fila pendingAccounting, telefone, bairro, produto (inteira ou 2ª metade), promocional, cupom, categoria de cancelamento e período (ADMIN e USER)."
    )
    public ResponseEntity<List<OrderResponseDTO>> searchOrders(
            @RequestParam(required = false) UUID storeId,
            @RequestParam(required = false) UUID stockPoolId,
            @RequestParam(required = false) String channel,
            @RequestParam(required = false) String orderType,
            @RequestParam(required = false) String fulfillmentType,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentStatus,
            @RequestParam(required = false) Boolean pendingAccounting,
            @RequestParam(required = false) String customerPhone,
            @RequestParam(required = false) String deliveryNeighborhood,
            @RequestParam(required = false) UUID productId,
            @RequestParam(required = false) Boolean hasPromotionalItems,
            @RequestParam(required = false) String couponCode,
            @RequestParam(required = false) String cancellationCategory,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime createdFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime createdTo
    ) {
        OrderSearchFilter filter = orderConverter.toSearchFilter(
                storeId,
                stockPoolId,
                channel,
                orderType,
                fulfillmentType,
                status,
                paymentStatus,
                pendingAccounting,
                customerPhone,
                deliveryNeighborhood,
                productId,
                hasPromotionalItems,
                couponCode,
                cancellationCategory,
                createdFrom,
                createdTo
        );
        List<OrderResponseDTO> response = orderService.searchOrders(filter).stream()
                .map(orderConverter::toResponse)
                .toList();
        return ResponseEntity.ok(response);
    }

    @GetMapping("/orders/courtesy-summary")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Consultar resumo financeiro de cortesias (pizzas + fretes da casa)",
            description = "Consolida quantidade de cortesias não canceladas, valor de tabela dos itens, custo total de fretes assumidos para motoboys e investimento total no período (exclusivo ADMIN)."
    )
    public ResponseEntity<CourtesySummaryResponseDTO> getCourtesySummary(
            @RequestParam(required = false) UUID storeId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime periodStart,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime periodEnd
    ) {
        CourtesySummaryResult summary = orderService.getCourtesySummary(storeId, periodStart, periodEnd);
        return ResponseEntity.ok(orderConverter.toCourtesySummaryResponse(summary));
    }

    @GetMapping("/orders/{orderId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(summary = "Consultar pedido por ID", description = "Retorna dados completos do pedido, itens congelados, parcelas planejadas/confirmadas e linha do tempo (ADMIN e USER).")
    public ResponseEntity<OrderResponseDTO> getById(@PathVariable UUID orderId) {
        OrderDetails details = orderService.findById(orderId);
        return ResponseEntity.ok(orderConverter.toResponse(details));
    }

    @PatchMapping("/orders/{orderId}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(
            summary = "Avançar etapa operacional do pedido",
            description = "Controla a máquina de estados, dispara baixa consolidada única de estoque em OUT_FOR_DELIVERY (DELIVERY) ou COMPLETED (PICKUP) e exige código de 4 dígitos ao concluir entrega CASA (ADMIN e USER)."
    )
    public ResponseEntity<OrderResponseDTO> updateStatus(
            @PathVariable UUID orderId,
            @Valid @RequestBody UpdateOrderStatusRequestDTO request,
            JwtAuthenticationToken authentication
    ) {
        OrderStatus targetStatus = orderConverter.parseOrderStatus(request.getStatus());
        OrderDetails updated = orderService.transitionStatus(
                orderId,
                targetStatus,
                request.getRoutePosition(),
                request.getDeliveryConfirmationCode(),
                request.getNotes(),
                authentication.getUserId()
        );
        return ResponseEntity.ok(orderConverter.toResponse(updated));
    }

    @PostMapping("/orders/{orderId}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(
            summary = "Efetivar cancelamento de pedido",
            description = "Cancela pedido exigindo categoria travada e justificativa livre. Havendo solicitação PENDING do cliente pelo link, força origem CUSTOMER; caso contrário aplica STORE ou MARKETPLACE (ADMIN e USER)."
    )
    public ResponseEntity<OrderResponseDTO> cancelOrder(
            @PathVariable UUID orderId,
            @Valid @RequestBody CancelOrderRequestDTO request,
            JwtAuthenticationToken authentication
    ) {
        CancellationCategory category = orderConverter.parseCancellationCategory(request.getCancellationCategory());
        OrderDetails cancelled = orderService.cancelOrder(
                orderId,
                category,
                request.getCancellationReason(),
                Boolean.TRUE.equals(request.getMarketplaceInitiated()),
                authentication.getUserId()
        );
        return ResponseEntity.ok(orderConverter.toResponse(cancelled));
    }

    @PostMapping("/orders/{orderId}/cancellation-request/reject")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(
            summary = "Rejeitar solicitação de cancelamento do cliente",
            description = "Encerra uma solicitação PENDING como REJECTED após negociação bem-sucedida, mantendo o pedido e a entrega ativos (ADMIN e USER)."
    )
    public ResponseEntity<OrderResponseDTO> rejectCancellationRequest(
            @PathVariable UUID orderId,
            @Valid @RequestBody(required = false) RejectCancellationRequestDTO request,
            JwtAuthenticationToken authentication
    ) {
        String notes = request != null ? request.getNotes() : null;
        OrderDetails updated = orderService.rejectCancellationRequest(orderId, notes, authentication.getUserId());
        return ResponseEntity.ok(orderConverter.toResponse(updated));
    }

    @PostMapping("/orders/{orderId}/payment-confirmations")
    @PreAuthorize("hasAnyRole('ADMIN', 'USER')")
    @Operation(
            summary = "Confirmar recebimento / prestação de contas do pedido",
            description = "Valida na base o que realmente entrou (1 clique confirmAsPlanned = true ou nova composição real de parcelas com cálculo automático de troco via PIX), mudando paymentStatus para PAID (ADMIN e USER)."
    )
    public ResponseEntity<OrderResponseDTO> confirmPayment(
            @PathVariable UUID orderId,
            @Valid @RequestBody ConfirmOrderPaymentRequestDTO request,
            JwtAuthenticationToken authentication
    ) {
        OrderDetails updated = orderPaymentService.confirmPayment(
                orderId,
                Boolean.TRUE.equals(request.getConfirmAsPlanned()),
                orderConverter.toPaymentInputs(request.getPayments()),
                authentication.getUserId()
        );
        return ResponseEntity.ok(orderConverter.toResponse(updated));
    }

    @PatchMapping("/orders/{orderId}/payment-status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Alterar status financeiro manualmente (REFUNDED ou FAILED)",
            description = "Controle gerencial estrito de estorno manual ou falha de pagamento com justificativa obrigatória — nunca acionado automaticamente (exclusivo ADMIN)."
    )
    public ResponseEntity<OrderResponseDTO> updateManualPaymentStatus(
            @PathVariable UUID orderId,
            @Valid @RequestBody UpdateManualPaymentStatusRequestDTO request,
            JwtAuthenticationToken authentication
    ) {
        PaymentStatus targetStatus = orderConverter.parsePaymentStatus(request.getPaymentStatus());
        OrderDetails updated = orderPaymentService.updateManualPaymentStatus(
                orderId,
                targetStatus,
                request.getReason(),
                authentication.getUserId()
        );
        return ResponseEntity.ok(orderConverter.toResponse(updated));
    }
}