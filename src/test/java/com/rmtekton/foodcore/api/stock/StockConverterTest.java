package com.rmtekton.foodcore.api.stock;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.stock.StockMovementType;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StockConverterTest {

    private final StockConverter converter = new StockConverter();

    @Test
    @DisplayName("Deve converter strings normalizadas para StockUnitOfMeasure e StockMovementType válidos")
    void shouldParseValidUnitsAndMovementTypesCaseInsensitive() {
        assertThat(converter.parseUnitOfMeasure("  kg  ")).isEqualTo(StockUnitOfMeasure.KG);
        assertThat(converter.parseUnitOfMeasure("unit")).isEqualTo(StockUnitOfMeasure.UNIT);
        assertThat(converter.parseMovementType("  sale_deduction ")).isEqualTo(StockMovementType.SALE_DEDUCTION);
        assertThat(converter.parseMovementType("inventory_adjustment")).isEqualTo(StockMovementType.INVENTORY_ADJUSTMENT);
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