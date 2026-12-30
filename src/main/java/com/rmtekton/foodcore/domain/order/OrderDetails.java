package com.rmtekton.foodcore.domain.order;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class OrderDetails {

    private final Order order;

    @Builder.Default
    private final List<OrderItem> items = List.of();

    @Builder.Default
    private final List<OrderPayment> payments = List.of();

    @Builder.Default
    private final List<OrderStatusHistory> statusHistory = List.of();
}