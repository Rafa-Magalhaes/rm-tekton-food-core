package com.rmtekton.foodcore.domain.order;

import com.fasterxml.jackson.annotation.JsonValue;
import com.rmtekton.foodcore.domain.exception.BusinessRuleException;

import java.util.Locale;

public enum OrderChannel {
    CASA("CASA"),
    IFOOD("IFOOD"),
    NINETY_NINE_FOOD("99FOOD");

    private final String code;

    OrderChannel(String code) {
        this.code = code;
    }

    @JsonValue
    public String getCode() {
        return code;
    }

    public boolean isMarketplace() {
        return this == IFOOD || this == NINETY_NINE_FOOD;
    }

    public static OrderChannel fromCode(String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            throw new BusinessRuleException("O canal do pedido é obrigatório");
        }
        String normalized = rawCode.trim().toUpperCase(Locale.ROOT);
        for (OrderChannel channel : values()) {
            if (channel.code.equals(normalized)) {
                return channel;
            }
        }
        throw new BusinessRuleException("Canal de pedido inválido. Valores aceitos: CASA, IFOOD, 99FOOD");
    }
}