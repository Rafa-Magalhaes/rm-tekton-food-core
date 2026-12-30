package com.rmtekton.foodcore.domain.order;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class OrderCreationResult {

    private final OrderDetails details;
    private final boolean created;
}