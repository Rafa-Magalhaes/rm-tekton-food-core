package com.rmtekton.foodcore.api.stock;

import com.rmtekton.foodcore.api.stock.dto.CreateStockItemRequestDTO;
import com.rmtekton.foodcore.api.stock.dto.CreateStockPoolRequestDTO;
import com.rmtekton.foodcore.api.stock.dto.RegisterStockMovementRequestDTO;
import com.rmtekton.foodcore.api.store.dto.CreateStoreRequestDTO;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class StockAndStoreDtoValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Nested
    @DisplayName("Cenários Padrão de Validação dos DTOs do Slice 2")
    class StandardScenarios {

        @Test
        @DisplayName("Deve aceitar DTOs válidos de StockPool, Store, StockItem e StockMovement")
        void shouldAcceptValidSlice2Dtos() {
            CreateStockPoolRequestDTO poolDto = CreateStockPoolRequestDTO.builder()
                    .name("Cozinha Central")
                    .description("Estoque compartilhado")
                    .build();

            CreateStoreRequestDTO storeDto = CreateStoreRequestDTO.builder()
                    .name("Bella Pizza")
                    .code("BELLA-01")
                    .stockPoolId(UUID.randomUUID())
                    .build();

            CreateStockItemRequestDTO itemDto = CreateStockItemRequestDTO.builder()
                    .name("Mussarela Ralada")
                    .sku("MUSS-01")
                    .unitOfMeasure("KG")
                    .minimumQuantity(new BigDecimal("2.500"))
                    .build();

            RegisterStockMovementRequestDTO movementDto = RegisterStockMovementRequestDTO.builder()
                    .movementType("RESTOCK")
                    .quantity(new BigDecimal("10.000"))
                    .reason("Compra semanal fornecedor")
                    .build();

            assertThat(validator.validate(poolDto)).isEmpty();
            assertThat(validator.validate(storeDto)).isEmpty();
            assertThat(validator.validate(itemDto)).isEmpty();
            assertThat(validator.validate(movementDto)).isEmpty();
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros (Anti-XSS e Precisão Decimal)")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve bloquear payloads XSS (<script>, tags HTML) em todos os campos de texto livre")
        void shouldRejectXssPayloadsAcrossAllTextFields() {
            CreateStockPoolRequestDTO xssPool = CreateStockPoolRequestDTO.builder()
                    .name("<script>alert(1)</script>")
                    .description("<img src=x onerror=alert(1)>")
                    .build();

            CreateStoreRequestDTO xssStore = CreateStoreRequestDTO.builder()
                    .name("<b>Loja</b>")
                    .code("CODE<1>")
                    .stockPoolId(UUID.randomUUID())
                    .build();

            RegisterStockMovementRequestDTO xssMovement = RegisterStockMovementRequestDTO.builder()
                    .movementType("RESTOCK")
                    .quantity(BigDecimal.ONE)
                    .reason("Nota <script>roubo()</script>")
                    .build();

            Set<ConstraintViolation<CreateStockPoolRequestDTO>> poolViolations = validator.validate(xssPool);
            Set<ConstraintViolation<CreateStoreRequestDTO>> storeViolations = validator.validate(xssStore);
            Set<ConstraintViolation<RegisterStockMovementRequestDTO>> movementViolations = validator.validate(xssMovement);

            assertThat(poolViolations).hasSize(2)
                    .allSatisfy(v -> assertThat(v.getMessage()).isEqualTo("Caracteres inválidos detectados"));
            assertThat(storeViolations).hasSize(2)
                    .allSatisfy(v -> assertThat(v.getMessage()).isEqualTo("Caracteres inválidos detectados"));
            assertThat(movementViolations).hasSize(1)
                    .allSatisfy(v -> assertThat(v.getMessage()).isEqualTo("Caracteres inválidos detectados"));
        }

        @Test
        @DisplayName("Deve rejeitar mais de 3 casas decimais, mínimo negativo e campos obrigatórios ausentes")
        void shouldRejectInvalidDecimalsAndMissingRequiredFields() {
            CreateStockItemRequestDTO badItem = CreateStockItemRequestDTO.builder()
                    .name("Mussarela")
                    .sku("MUSS-01")
                    .unitOfMeasure("KG")
                    .minimumQuantity(new BigDecimal("-1.2345"))
                    .build();

            RegisterStockMovementRequestDTO badMovement = RegisterStockMovementRequestDTO.builder()
                    .movementType("RESTOCK")
                    .quantity(new BigDecimal("1.2345"))
                    .reason("Teste 4 casas")
                    .build();

            assertThat(validator.validate(badItem)).hasSize(2);
            assertThat(validator.validate(badMovement)).hasSize(1);
        }
    }
}