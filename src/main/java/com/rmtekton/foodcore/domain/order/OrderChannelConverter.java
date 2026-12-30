package com.rmtekton.foodcore.domain.order;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter
public class OrderChannelConverter implements AttributeConverter<OrderChannel, String> {

    @Override
    public String convertToDatabaseColumn(OrderChannel attribute) {
        return attribute != null ? attribute.getCode() : null;
    }

    @Override
    public OrderChannel convertToEntityAttribute(String dbData) {
        return dbData != null ? OrderChannel.fromCode(dbData) : null;
    }
}