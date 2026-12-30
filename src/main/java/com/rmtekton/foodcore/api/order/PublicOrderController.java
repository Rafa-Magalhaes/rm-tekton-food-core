package com.rmtekton.foodcore.api.order;

import com.rmtekton.foodcore.api.order.dto.PublicCancellationRequestDTO;
import com.rmtekton.foodcore.api.order.dto.PublicCreateOrderRequestDTO;
import com.rmtekton.foodcore.api.order.dto.PublicOrderTrackingResponseDTO;
import com.rmtekton.foodcore.domain.order.CreateOrderCommand;
import com.rmtekton.foodcore.domain.order.OrderCreationResult;
import com.rmtekton.foodcore.domain.order.OrderDetails;
import com.rmtekton.foodcore.domain.order.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/public")
@RequiredArgsConstructor
@Tag(name = "Checkout e Rastreio Público (CASA)", description = "Checkout idempotente sem login, acompanhamento de status/linha do tempo por trackingToken e solicitação de cancelamento")
public class PublicOrderController {

    private final OrderService orderService;
    private final OrderConverter orderConverter;

    @PostMapping("/stores/{storeCode}/orders")
    @Operation(
            summary = "Finalizar pedido público (sem login)",
            description = "Cria um pedido comercial no canal CASA exigindo o cabeçalho Idempotency-Key. Em reenvio com a mesma chave, devolve 200 OK com o pedido já criado sem duplicar cobrança.",
            security = {}
    )
    public ResponseEntity<PublicOrderTrackingResponseDTO> createPublicOrder(
            @PathVariable String storeCode,
            @Parameter(description = "Chave única de idempotência gerada no clique de finalizar compra", required = true)
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody PublicCreateOrderRequestDTO request
    ) {
        CreateOrderCommand command = orderConverter.toPublicCreateCommand(storeCode, idempotencyKey, request);
        OrderCreationResult result = orderService.createOrder(command);
        HttpStatus status = result.isCreated() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(orderConverter.toPublicTrackingResponse(result.getDetails()));
    }

    @GetMapping("/orders/{trackingToken}")
    @Operation(
            summary = "Acompanhar pedido pelo link público (trackingToken)",
            description = "Retorna status atual, linha do tempo completa, código de validação de 4 dígitos, posição na rota e indicador liveMapAvailable (true quando routePosition = 1 em entrega).",
            security = {}
    )
    public ResponseEntity<PublicOrderTrackingResponseDTO> trackOrder(@PathVariable UUID trackingToken) {
        OrderDetails details = orderService.findByTrackingToken(trackingToken);
        return ResponseEntity.ok(orderConverter.toPublicTrackingResponse(details));
    }

    @PostMapping("/orders/{trackingToken}/cancellation-request")
    @Operation(
            summary = "Solicitar cancelamento pelo link do pedido",
            description = "Registra solicitação pendente de cancelamento pelo cliente (sem cancelar nem estornar automaticamente). Caso a loja efetive o cancelamento, a origem será obrigatoriamente CUSTOMER.",
            security = {}
    )
    public ResponseEntity<PublicOrderTrackingResponseDTO> requestCancellation(
            @PathVariable UUID trackingToken,
            @Valid @RequestBody PublicCancellationRequestDTO request
    ) {
        OrderDetails details = orderService.requestCancellationByTrackingToken(trackingToken, request.getReason());
        return ResponseEntity.ok(orderConverter.toPublicTrackingResponse(details));
    }
}