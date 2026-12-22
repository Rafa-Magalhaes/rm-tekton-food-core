package com.rmtekton.foodcore.domain.stock;

import java.math.BigDecimal;

public enum StockHealthStatus {
    OK,
    AT_RISK,
    BELOW_MINIMUM,
    NEGATIVE;

    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    public static StockHealthStatus evaluate(
            BigDecimal currentQuantity,
            BigDecimal minimumQuantity,
            BigDecimal alertStep
    ) {
        if (currentQuantity == null || minimumQuantity == null || alertStep == null) {
            throw new IllegalArgumentException("Quantidade, mínimo e passo de alerta são obrigatórios para avaliar a saúde do estoque");
        }
        if (alertStep.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("O passo de alerta deve ser maior que zero");
        }
        if (currentQuantity.compareTo(BigDecimal.ZERO) < 0) {
            return NEGATIVE;
        }
        if (currentQuantity.compareTo(minimumQuantity) < 0) {
            return BELOW_MINIMUM;
        }
        BigDecimal atRiskUpperLimit = minimumQuantity.add(alertStep.multiply(TWO));
        if (currentQuantity.compareTo(atRiskUpperLimit) <= 0) {
            return AT_RISK;
        }
        return OK;
    }
}