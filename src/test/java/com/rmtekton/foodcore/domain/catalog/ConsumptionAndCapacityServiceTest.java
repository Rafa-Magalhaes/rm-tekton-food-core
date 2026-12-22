package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.stock.StockHealthStatus;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolRepository;
import com.rmtekton.foodcore.domain.stock.StockUnitOfMeasure;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConsumptionAndCapacityServiceTest {

    @Mock
    private StockPoolRepository stockPoolRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ProductBaseItemRepository productBaseItemRepository;

    @Mock
    private ProductRecipeItemRepository productRecipeItemRepository;

    @InjectMocks
    private ConsumptionAndCapacityService service;

    @Nested
    @DisplayName("Precisão Matemática: Inteira, Meio-a-Meio (1 Caixa/1 Massa), Metades Idênticas, Orégano Escala 4 e Capacidade")
    class MathScenarios {

        @Test
        @DisplayName("Meio-a-Meio Salgada + Salgada: deve consumir 1 Caixa e 1 Massa (nunca 2) e manter orégano exato em 0.005")
        void shouldConsumeSingleBaseAndExactOreganoOnTwoSavoryHalves() {
            UUID poolId = UUID.randomUUID();
            UUID baseId = UUID.randomUUID();
            UUID calabresaId = UUID.randomUUID();
            UUID frangoId = UUID.randomUUID();

            StockItem box = stockItem("Caixa G", "CX-G", StockUnitOfMeasure.UNIT, "10.000", "2.000", "1.000");
            StockItem dough = stockItem("Massa G", "MAS-G", StockUnitOfMeasure.UNIT, "10.000", "2.000", "1.000");
            StockItem cheese = stockItem("Mussarela", "MUSS", StockUnitOfMeasure.KG, "1.000", "0.500", null);
            StockItem oregano = stockItem("Orégano", "OREG", StockUnitOfMeasure.KG, "0.500", "0.050", "0.100");
            StockItem pepperoni = stockItem("Calabresa Fatias", "CAL-UN", StockUnitOfMeasure.UNIT, "100.000", "20.000", null);
            StockItem chicken = stockItem("Frango Desfiado", "FRG", StockUnitOfMeasure.KG, "0.650", "0.500", null);

            Product calabresa = product(calabresaId, poolId, baseId, "Calabresa G", true);
            Product frango = product(frangoId, poolId, baseId, "Frango G", true);

            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(calabresaId, poolId)).thenReturn(Optional.of(calabresa));
            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(frangoId, poolId)).thenReturn(Optional.of(frango));
            when(productBaseItemRepository.findAllWithStockItemByBaseId(baseId)).thenReturn(List.of(
                    baseItem(box, "1.000"),
                    baseItem(dough, "1.000")
            ));
            when(productRecipeItemRepository.findAllWithStockItemByProductId(calabresaId)).thenReturn(List.of(
                    recipeItem(cheese, "0.130"),
                    recipeItem(oregano, "0.005"),
                    recipeItem(pepperoni, "20.000")
            ));
            when(productRecipeItemRepository.findAllWithStockItemByProductId(frangoId)).thenReturn(List.of(
                    recipeItem(cheese, "0.130"),
                    recipeItem(oregano, "0.005"),
                    recipeItem(chicken, "0.130")
            ));

            Map<UUID, BigDecimal> consumption = service.calculateOrderItemConsumption(poolId, calabresaId, frangoId, 1);

            // Base NUNCA dobra: exatamente 1 caixa e 1 massa
            assertThat(consumption.get(box.getId())).isEqualTo(new BigDecimal("1.000"));
            assertThat(consumption.get(dough.getId())).isEqualTo(new BigDecimal("1.000"));
            // Mussarela: 0.065 + 0.065 = 0.130
            assertThat(consumption.get(cheese.getId())).isEqualTo(new BigDecimal("0.130"));
            // Orégano: 0.0025 + 0.0025 = 0.0050 -> exatamente 0.005 (sem inflar para 0.006)
            assertThat(consumption.get(oregano.getId())).isEqualTo(new BigDecimal("0.005"));
            // Recheios exclusivos divididos por 2
            assertThat(consumption.get(pepperoni.getId())).isEqualTo(new BigDecimal("10.000"));
            assertThat(consumption.get(chicken.getId())).isEqualTo(new BigDecimal("0.065"));

            // Capacidade produtiva: Mussarela tem 1.000 / 0.130 = 7 pizzas (gargalo), demais permitem 10+
            ProductCapacityResult capacity = service.calculateCapacity(poolId, calabresaId, frangoId);
            assertThat(capacity.isHalfAndHalf()).isTrue();
            assertThat(capacity.getMaxProducibleUnits()).isEqualTo(7L);
            assertThat(capacity.getBottleneckStockItemIds()).containsExactly(cheese.getId());
        }

        @Test
        @DisplayName("Metades Idênticas (1/2 Mussarela + 1/2 Mussarela): deve normalizar para 1 pizza inteira sem consulta duplicada")
        void shouldNormalizeIdenticalHalvesIntoSingleWholePizzaWithoutDuplicateQueries() {
            UUID poolId = UUID.randomUUID();
            UUID baseId = UUID.randomUUID();
            UUID mussarelaId = UUID.randomUUID();

            StockItem box = stockItem("Caixa G", "CX-G", StockUnitOfMeasure.UNIT, "10.000", "2.000", "1.000");
            StockItem dough = stockItem("Massa G", "MAS-G", StockUnitOfMeasure.UNIT, "10.000", "2.000", "1.000");
            StockItem cheese = stockItem("Mussarela", "MUSS", StockUnitOfMeasure.KG, "1.300", "0.500", null);
            StockItem oregano = stockItem("Orégano", "OREG", StockUnitOfMeasure.KG, "0.500", "0.050", "0.100");

            Product mussarela = product(mussarelaId, poolId, baseId, "Mussarela G", true);

            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(mussarelaId, poolId)).thenReturn(Optional.of(mussarela));
            when(productBaseItemRepository.findAllWithStockItemByBaseId(baseId)).thenReturn(List.of(
                    baseItem(box, "1.000"),
                    baseItem(dough, "1.000")
            ));
            when(productRecipeItemRepository.findAllWithStockItemByProductId(mussarelaId)).thenReturn(List.of(
                    recipeItem(cheese, "0.130"),
                    recipeItem(oregano, "0.005")
            ));

            ProductCapacityResult capacity = service.calculateCapacity(poolId, mussarelaId, mussarelaId);

            assertThat(capacity.isHalfAndHalf()).isFalse();
            assertThat(capacity.getPrimaryProductId()).isEqualTo(mussarelaId);
            assertThat(capacity.getSecondHalfProductId()).isNull();
            assertThat(capacity.getSecondHalfProductName()).isNull();
            assertThat(capacity.getMaxProducibleUnits()).isEqualTo(10L);

            IngredientConsumption cheeseConsumption = capacity.getIngredients().stream()
                    .filter(i -> i.getStockItemId().equals(cheese.getId()))
                    .findFirst().orElseThrow();
            IngredientConsumption oreganoConsumption = capacity.getIngredients().stream()
                    .filter(i -> i.getStockItemId().equals(oregano.getId()))
                    .findFirst().orElseThrow();
            IngredientConsumption boxConsumption = capacity.getIngredients().stream()
                    .filter(i -> i.getStockItemId().equals(box.getId()))
                    .findFirst().orElseThrow();

            assertThat(boxConsumption.getRequiredQuantity()).isEqualTo(new BigDecimal("1.000"));
            assertThat(cheeseConsumption.getRequiredQuantity()).isEqualTo(new BigDecimal("0.130"));
            assertThat(oreganoConsumption.getRequiredQuantity()).isEqualTo(new BigDecimal("0.005"));

            // Confirma que não houve busca redundante pelo segundo sabor nem pela receita duplicada
            verify(productRepository, times(1)).findByIdAndStockPoolIdAndActiveTrue(mussarelaId, poolId);
            verify(productRecipeItemRepository, times(1)).findAllWithStockItemByProductId(mussarelaId);
        }

        @Test
        @DisplayName("Meio-a-Meio Salgada + Doce (Mista): deve arredondar 0.0025 de orégano para cima (0.003) e manter molho e creme de leite separados")
        void shouldRoundUpSingleHalfOddGramAndKeepMilkCreamAndTomatoSauceSeparate() {
            UUID poolId = UUID.randomUUID();
            UUID baseId = UUID.randomUUID();
            UUID calabresaId = UUID.randomUUID();
            UUID chocolateId = UUID.randomUUID();

            StockItem box = stockItem("Caixa G", "CX-G", StockUnitOfMeasure.UNIT, "10.000", "2.000", "1.000");
            StockItem sauce = stockItem("Molho de Tomate", "MOLHO", StockUnitOfMeasure.L, "5.000", "2.000", "0.900");
            StockItem oregano = stockItem("Orégano", "OREG", StockUnitOfMeasure.KG, "0.500", "0.050", "0.100");
            StockItem milkCream = stockItem("Creme de Leite", "CREME", StockUnitOfMeasure.L, "2.000", "1.000", "0.200");
            StockItem chocolate = stockItem("Chocolate", "CHOC", StockUnitOfMeasure.KG, "1.000", "0.500", null);

            Product calabresa = product(calabresaId, poolId, baseId, "Calabresa G", true);
            Product chocolatePizza = product(chocolateId, poolId, baseId, "Chocolate G", true);

            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(calabresaId, poolId)).thenReturn(Optional.of(calabresa));
            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(chocolateId, poolId)).thenReturn(Optional.of(chocolatePizza));
            when(productBaseItemRepository.findAllWithStockItemByBaseId(baseId)).thenReturn(List.of(baseItem(box, "1.000")));
            when(productRecipeItemRepository.findAllWithStockItemByProductId(calabresaId)).thenReturn(List.of(
                    recipeItem(sauce, "0.080"),
                    recipeItem(oregano, "0.005")
            ));
            when(productRecipeItemRepository.findAllWithStockItemByProductId(chocolateId)).thenReturn(List.of(
                    recipeItem(milkCream, "0.050"),
                    recipeItem(chocolate, "0.150")
            ));

            Map<UUID, BigDecimal> consumption = service.calculateOrderItemConsumption(poolId, calabresaId, chocolateId, 1);

            assertThat(consumption.get(box.getId())).isEqualTo(new BigDecimal("1.000"));
            assertThat(consumption.get(sauce.getId())).isEqualTo(new BigDecimal("0.040"));
            assertThat(consumption.get(oregano.getId())).isEqualTo(new BigDecimal("0.003")); // 0.0025 -> CEILING 0.003
            assertThat(consumption.get(milkCream.getId())).isEqualTo(new BigDecimal("0.025"));
            assertThat(consumption.get(chocolate.getId())).isEqualTo(new BigDecimal("0.075"));
        }

        @Test
        @DisplayName("Deve retornar capacidade 0 quando insumo está com saldo negativo (ADR-003) e projetar déficit no simulador em lote")
        void shouldReturnZeroCapacityForNegativeStockAndProjectShortageInBatchSimulation() {
            UUID poolId = UUID.randomUUID();
            UUID productId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            StockItem negativeCheese = stockItem("Mussarela", "MUSS", StockUnitOfMeasure.KG, "-0.500", "2.000", "4.000");
            Product pizza = product(productId, poolId, null, "Pizza Simples", false);

            when(stockPoolRepository.findByIdAndActiveTrue(poolId)).thenReturn(Optional.of(pool));
            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(productId, poolId)).thenReturn(Optional.of(pizza));
            when(productRecipeItemRepository.findAllWithStockItemByProductId(productId))
                    .thenReturn(List.of(recipeItem(negativeCheese, "0.200")));

            ProductCapacityResult capacity = service.calculateCapacity(poolId, productId, null);
            assertThat(capacity.getMaxProducibleUnits()).isZero();
            assertThat(capacity.getBottleneckStockItemIds()).containsExactly(negativeCheese.getId());

            BatchSimulationResult simulation = service.simulateBatch(poolId, List.of(
                    BatchSimulationItemInput.builder().primaryProductId(productId).quantity(5).build()
            ));

            assertThat(simulation.isAllSufficient()).isFalse();
            assertThat(simulation.getIngredients()).hasSize(1);
            BatchIngredientProjection proj = simulation.getIngredients().getFirst();
            assertThat(proj.getRequiredQuantity()).isEqualTo(new BigDecimal("1.000"));
            assertThat(proj.getProjectedBalance()).isEqualTo(new BigDecimal("-1.500"));
            assertThat(proj.getShortage()).isEqualTo(new BigDecimal("1.500"));
            assertThat(proj.getProjectedHealthStatus()).isEqualTo(StockHealthStatus.NEGATIVE);
        }

        @Test
        @DisplayName("Deve consolidar lote com inteiras e meio-a-meio e detectar transição de saúde de OK para AT_RISK")
        void shouldConsolidateMixedBatchAndDetectHealthTransitionFromOkToAtRisk() {
            UUID poolId = UUID.randomUUID();
            UUID baseId = UUID.randomUUID();
            UUID calabresaId = UUID.randomUUID();
            UUID chocolateId = UUID.randomUUID();

            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            // Caixa G: atual 10, mínimo 5, pacote 1 -> AT_RISK vai até 5 + 2*1 = 7; OK > 7
            StockItem box = stockItem("Caixa G", "CX-G", StockUnitOfMeasure.UNIT, "10.000", "5.000", "1.000");
            StockItem oregano = stockItem("Orégano", "OREG", StockUnitOfMeasure.KG, "0.500", "0.050", "0.100");
            StockItem chocolate = stockItem("Chocolate", "CHOC", StockUnitOfMeasure.KG, "5.000", "0.500", "1.000");

            Product calabresa = product(calabresaId, poolId, baseId, "Calabresa G", true);
            Product choco = product(chocolateId, poolId, baseId, "Chocolate G", true);

            when(stockPoolRepository.findByIdAndActiveTrue(poolId)).thenReturn(Optional.of(pool));
            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(calabresaId, poolId)).thenReturn(Optional.of(calabresa));
            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(chocolateId, poolId)).thenReturn(Optional.of(choco));
            when(productBaseItemRepository.findAllWithStockItemByBaseId(baseId)).thenReturn(List.of(baseItem(box, "1.000")));
            when(productRecipeItemRepository.findAllWithStockItemByProductId(calabresaId)).thenReturn(List.of(recipeItem(oregano, "0.005")));
            when(productRecipeItemRepository.findAllWithStockItemByProductId(chocolateId)).thenReturn(List.of(recipeItem(chocolate, "0.150")));

            // 2 inteiras Calabresa + 2 meio-a-meio (Calabresa + Chocolate) = 4 caixas
            // Caixa: 10 - 4 = 6 (cai de OK para AT_RISK)
            // Orégano: 2 * 0.005 + 2 * 0.003 = 0.016
            // Chocolate: 2 * 0.075 = 0.150
            BatchSimulationResult result = service.simulateBatch(poolId, List.of(
                    BatchSimulationItemInput.builder().primaryProductId(calabresaId).quantity(2).build(),
                    BatchSimulationItemInput.builder().primaryProductId(calabresaId).secondHalfProductId(chocolateId).quantity(2).build()
            ));

            assertThat(result.isAllSufficient()).isTrue();
            BatchIngredientProjection boxProj = result.getIngredients().stream()
                    .filter(i -> i.getStockItemId().equals(box.getId()))
                    .findFirst().orElseThrow();
            BatchIngredientProjection oreganoProj = result.getIngredients().stream()
                    .filter(i -> i.getStockItemId().equals(oregano.getId()))
                    .findFirst().orElseThrow();
            BatchIngredientProjection chocoProj = result.getIngredients().stream()
                    .filter(i -> i.getStockItemId().equals(chocolate.getId()))
                    .findFirst().orElseThrow();

            assertThat(boxProj.getRequiredQuantity()).isEqualTo(new BigDecimal("4.000"));
            assertThat(boxProj.getProjectedBalance()).isEqualTo(new BigDecimal("6.000"));
            assertThat(boxProj.getCurrentHealthStatus()).isEqualTo(StockHealthStatus.OK);
            assertThat(boxProj.getProjectedHealthStatus()).isEqualTo(StockHealthStatus.AT_RISK);
            assertThat(oreganoProj.getRequiredQuantity()).isEqualTo(new BigDecimal("0.016"));
            assertThat(chocoProj.getRequiredQuantity()).isEqualTo(new BigDecimal("0.150"));
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros do Motor de Consumo")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve bloquear meio-a-meio entre bases diferentes (Pizza G + Broto), produto sem meio-a-meio e metades idênticas de produto que não aceita meio-a-meio")
        void shouldBlockIncompatibleHalfAndHalfCombinations() {
            UUID poolId = UUID.randomUUID();
            UUID baseG = UUID.randomUUID();
            UUID baseBroto = UUID.randomUUID();
            UUID pizzaGId = UUID.randomUUID();
            UUID pizzaBrotoId = UUID.randomUUID();
            UUID drinkId = UUID.randomUUID();

            Product pizzaG = product(pizzaGId, poolId, baseG, "Calabresa G", true);
            Product pizzaBroto = product(pizzaBrotoId, poolId, baseBroto, "Calabresa Broto", true);
            Product drink = product(drinkId, poolId, null, "Coca 2L", false);

            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(pizzaGId, poolId)).thenReturn(Optional.of(pizzaG));
            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(pizzaBrotoId, poolId)).thenReturn(Optional.of(pizzaBroto));
            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(drinkId, poolId)).thenReturn(Optional.of(drink));

            assertThatThrownBy(() -> service.calculateOrderItemConsumption(poolId, pizzaGId, pizzaBrotoId, 1))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("mesma base estrutural");

            assertThatThrownBy(() -> service.calculateOrderItemConsumption(poolId, pizzaGId, drinkId, 1))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("permitir montagem meio-a-meio");

            assertThatThrownBy(() -> service.calculateOrderItemConsumption(poolId, drinkId, drinkId, 1))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("permitir montagem meio-a-meio");
        }

        @Test
        @DisplayName("Deve rejeitar produto sem ficha técnica configurada, lote vazio e quantidades fora do limite (0 ou > 10000)")
        void shouldRejectUnconfiguredRecipeEmptyBatchAndOutOfBoundsQuantities() {
            UUID poolId = UUID.randomUUID();
            UUID orphanProductId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha").active(true).build();
            Product orphanProduct = product(orphanProductId, poolId, null, "Produto Sem Receita", false);

            when(stockPoolRepository.findByIdAndActiveTrue(poolId)).thenReturn(Optional.of(pool));
            when(productRepository.findByIdAndStockPoolIdAndActiveTrue(orphanProductId, poolId))
                    .thenReturn(Optional.of(orphanProduct));
            when(productRecipeItemRepository.findAllWithStockItemByProductId(orphanProductId)).thenReturn(List.of());

            assertThatThrownBy(() -> service.calculateCapacity(poolId, orphanProductId, null))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("não possui ficha técnica configurada");

            assertThatThrownBy(() -> service.calculateOrderItemConsumption(poolId, orphanProductId, null, 0))
                    .isInstanceOf(BusinessRuleException.class);

            assertThatThrownBy(() -> service.calculateOrderItemConsumption(poolId, orphanProductId, null, 10_001))
                    .isInstanceOf(BusinessRuleException.class);

            assertThatThrownBy(() -> service.simulateBatch(poolId, List.of()))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("pelo menos um item");

            assertThatThrownBy(() -> service.simulateBatch(poolId, List.of(
                    BatchSimulationItemInput.builder().primaryProductId(orphanProductId).quantity(0).build()
            ))).isInstanceOf(BusinessRuleException.class);
        }
    }

    private StockItem stockItem(String name, String sku, StockUnitOfMeasure unit, String current, String min, String pkg) {
        return StockItem.builder()
                .id(UUID.randomUUID())
                .name(name)
                .sku(sku)
                .unitOfMeasure(unit)
                .currentQuantity(new BigDecimal(current))
                .minimumQuantity(new BigDecimal(min))
                .packageQuantity(pkg != null ? new BigDecimal(pkg) : null)
                .active(true)
                .build();
    }

    private Product product(UUID id, UUID poolId, UUID baseId, String name, boolean allowHalfAndHalf) {
        return Product.builder()
                .id(id)
                .stockPoolId(poolId)
                .productBaseId(baseId)
                .name(name)
                .sku("SKU-" + id.toString().substring(0, 6))
                .category(ProductCategory.SAVORY_PIZZA)
                .price(new BigDecimal("49.90"))
                .allowHalfAndHalf(allowHalfAndHalf)
                .available(true)
                .active(true)
                .build();
    }

    private ProductBaseItem baseItem(StockItem stockItem, String quantity) {
        return ProductBaseItem.builder()
                .id(UUID.randomUUID())
                .stockItem(stockItem)
                .stockItemId(stockItem.getId())
                .quantity(new BigDecimal(quantity))
                .build();
    }

    private ProductRecipeItem recipeItem(StockItem stockItem, String quantity) {
        return ProductRecipeItem.builder()
                .id(UUID.randomUUID())
                .stockItem(stockItem)
                .stockItemId(stockItem.getId())
                .quantity(new BigDecimal(quantity))
                .build();
    }
}