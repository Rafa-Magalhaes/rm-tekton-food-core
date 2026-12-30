package com.rmtekton.foodcore.api.stock;

import com.rmtekton.foodcore.api.stock.dto.StockMovementResponseDTO;
import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.stock.StockMovement;
import com.rmtekton.foodcore.domain.stock.StockMovementType;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StockConverterTest {

    private final StockConverter converter = new StockConverter();

    @Test
    @DisplayName("Deve converter strings normalizadas para StockUnitOfMeasure e StockMovementType válidos (incluindo COURTESY)")
    void shouldParseValidUnitsAndMovementTypesCaseInsensitive() {
        assertThat(converter.parseUnitOfMeasure("  kg  ")).isEqualTo(StockUnitOfMeasure.KG);
        assertThat(converter.parseUnitOfMeasure("unit")).isEqualTo(StockUnitOfMeasure.UNIT);
        assertThat(converter.parseMovementType("  sale_deduction ")).isEqualTo(StockMovementType.SALE_DEDUCTION);
        assertThat(converter.parseMovementType("inventory_adjustment")).isEqualTo(StockMovementType.INVENTORY_ADJUSTMENT);
        assertThat(converter.parseMovementType("  courtesy ")).isEqualTo(StockMovementType.COURTESY);
    }

    @Test
    @DisplayName("Deve mapear orderId e snapshots corretamente no StockMovementResponseDTO")
    void shouldMapOrderIdInMovementResponse() {
        UUID orderId = UUID.randomUUID();
        StockMovement movement = StockMovement.builder()
                .id(UUID.randomUUID())
                .stockPoolId(UUID.randomUUID())
                .stockItemId(UUID.randomUUID())
                .storeId(UUID.randomUUID())
                .orderId(orderId)
                .performedByUserId(UUID.randomUUID())
                .stockItemNameSnapshot("Mussarela Ralada")
                .unitOfMeasureSnapshot(StockUnitOfMeasure.KG)
                .movementType(StockMovementType.COURTESY)
                .quantityDelta(new BigDecimal("-0.250"))
                .balanceBefore(new BigDecimal("1.000"))
                .balanceAfter(new BigDecimal("0.750"))
                .reason("Cortesia pedido #1001")
                .build();

        StockMovementResponseDTO dto = converter.toMovementResponse(movement);

        assertThat(dto.getOrderId()).isEqualTo(orderId);
        assertThat(dto.getMovementType()).isEqualTo(StockMovementType.COURTESY);
    }

    @Test
    @DisplayName("Deve lançar BusinessRuleException com mensagem clara para enums inválidos ou em branco")
    void shouldThrowBusinessRuleExceptionForInvalidOrBlankEnumStrings() {
        assertThatThrownBy(() -> converter.parseUnitOfMeasure("TONELADA"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Unidade de medida inválida");

        assertThatThrownBy(() -> converter.parseUnitOfMeasure("   "))
                .isInstanceOf(BusinessRuleException.class);

        assertThatThrownBy(() -> converter.parseMovementType("DELETE_ALL"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Tipo de movimentação inválido");

        assertThatThrownBy(() -> converter.parseMovementType(null))
                .isInstanceOf(BusinessRuleException.class);
    }
}