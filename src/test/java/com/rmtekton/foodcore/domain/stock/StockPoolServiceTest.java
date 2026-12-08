package com.rmtekton.foodcore.domain.stock;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ConflictException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.store.StoreRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StockPoolServiceTest {

    @Mock
    private StockPoolRepository stockPoolRepository;

    @Mock
    private StoreRepository storeRepository;

    @Mock
    private StockItemRepository stockItemRepository;

    @InjectMocks
    private StockPoolService stockPoolService;

    @Nested
    @DisplayName("Cenários Padrão do StockPoolService")
    class StandardScenarios {

        @Test
        @DisplayName("Deve higienizar nome e descrição e criar StockPool ativo")
        void shouldCreateActiveStockPoolWithSanitizedInputs() {
            when(stockPoolRepository.existsByNameIgnoreCaseAndActiveTrue("Cozinha Central")).thenReturn(false);
            when(stockPoolRepository.saveAndFlush(any(StockPool.class))).thenAnswer(inv -> inv.getArgument(0));

            StockPool saved = stockPoolService.create("  Cozinha Central  ", "  Estoque compartilhado  ");

            ArgumentCaptor<StockPool> captor = ArgumentCaptor.forClass(StockPool.class);
            verify(stockPoolRepository).saveAndFlush(captor.capture());

            assertThat(captor.getValue().getName()).isEqualTo("Cozinha Central");
            assertThat(captor.getValue().getDescription()).isEqualTo("Estoque compartilhado");
            assertThat(captor.getValue().isActive()).isTrue();
            assertThat(saved).isSameAs(captor.getValue());
        }

        @Test
        @DisplayName("Deve atualizar StockPool mantendo o próprio nome sem falso 409 e normalizar descrição em branco para null")
        void shouldUpdateStockPoolKeepingOwnNameAndNormalizingBlankDescriptionToNull() {
            UUID poolId = UUID.randomUUID();
            StockPool pool = StockPool.builder()
                    .id(poolId)
                    .name("Cozinha Central")
                    .description("Descrição antiga")
                    .active(true)
                    .build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(stockPoolRepository.existsAnotherActiveByNameIgnoreCase("Cozinha Central", poolId)).thenReturn(false);
            when(stockPoolRepository.saveAndFlush(pool)).thenReturn(pool);

            StockPool updated = stockPoolService.update(poolId, "  Cozinha Central  ", "    ");

            assertThat(updated.getName()).isEqualTo("Cozinha Central");
            assertThat(updated.getDescription()).isNull();
            verify(stockPoolRepository).saveAndFlush(pool);
        }

        @Test
        @DisplayName("Deve desativar StockPool vazio via Soft Delete e jamais chamar DELETE físico")
        void shouldDeactivateEmptyStockPoolUsingSoftDelete() {
            UUID poolId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha Central").active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(storeRepository.existsByStockPoolIdAndActiveTrue(poolId)).thenReturn(false);
            when(stockItemRepository.existsByStockPoolIdAndActiveTrue(poolId)).thenReturn(false);

            stockPoolService.deactivate(poolId);

            assertThat(pool.isActive()).isFalse();
            verify(stockPoolRepository).save(pool);
            verify(stockPoolRepository, never()).delete(any());
            verify(stockPoolRepository, never()).deleteById(any());
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros do StockPoolService")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve lançar ConflictException quando nome ativo duplicado ou condição de corrida no cadastro")
        void shouldThrowConflictOnDuplicateNameOrRaceConditionDuringCreate() {
            when(stockPoolRepository.existsByNameIgnoreCaseAndActiveTrue("Cozinha Central")).thenReturn(true);

            assertThatThrownBy(() -> stockPoolService.create("Cozinha Central", null))
                    .isInstanceOf(ConflictException.class);

            when(stockPoolRepository.existsByNameIgnoreCaseAndActiveTrue("Filial Sul")).thenReturn(false);
            when(stockPoolRepository.saveAndFlush(any(StockPool.class)))
                    .thenThrow(new DataIntegrityViolationException("uk_stock_pools_name_active"));

            assertThatThrownBy(() -> stockPoolService.create("Filial Sul", "   "))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        @DisplayName("Deve lançar ConflictException ao tentar renomear StockPool para nome já usado por outro pool ativo")
        void shouldThrowConflictWhenUpdatingToAnotherActivePoolName() {
            UUID poolId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha A").active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(stockPoolRepository.existsAnotherActiveByNameIgnoreCase("Cozinha B", poolId)).thenReturn(true);

            assertThatThrownBy(() -> stockPoolService.update(poolId, "  Cozinha B  ", "desc"))
                    .isInstanceOf(ConflictException.class)
                    .hasMessage("Já existe um centro de estoque ativo com este nome");

            assertThat(pool.getName()).isEqualTo("Cozinha A");
            verify(stockPoolRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("Deve traduzir DataIntegrityViolationException em ConflictException durante condição de corrida no update")
        void shouldTranslateRaceConditionIntoConflictDuringUpdate() {
            UUID poolId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha A").active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(stockPoolRepository.existsAnotherActiveByNameIgnoreCase("Cozinha B", poolId)).thenReturn(false);
            when(stockPoolRepository.saveAndFlush(pool))
                    .thenThrow(new DataIntegrityViolationException("uk_stock_pools_name_active"));

            assertThatThrownBy(() -> stockPoolService.update(poolId, "Cozinha B", null))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        @DisplayName("Deve bloquear desativação de StockPool que possua lojas ou insumos ativos vinculados")
        void shouldBlockDeactivationWhenActiveStoresOrItemsExist() {
            UUID poolId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha Central").active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(storeRepository.existsByStockPoolIdAndActiveTrue(poolId)).thenReturn(true);

            assertThatThrownBy(() -> stockPoolService.deactivate(poolId))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("lojas ativas");

            when(storeRepository.existsByStockPoolIdAndActiveTrue(poolId)).thenReturn(false);
            when(stockItemRepository.existsByStockPoolIdAndActiveTrue(poolId)).thenReturn(true);

            assertThatThrownBy(() -> stockPoolService.deactivate(poolId))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("insumos ativos");

            assertThat(pool.isActive()).isTrue();
            verify(stockPoolRepository, never()).save(any());
        }

        @Test
        @DisplayName("Deve lançar ResourceNotFoundException para IDs nulos ou inexistentes e IllegalArgumentException para nome vazio")
        void shouldRejectInvalidIdsAndBlankNames() {
            UUID missingId = UUID.randomUUID();
            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(missingId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> stockPoolService.findActiveById(null))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> stockPoolService.update(null, "Nome", null))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> stockPoolService.update(missingId, "Nome", null))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> stockPoolService.deactivate(null))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> stockPoolService.create("   ", "desc"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> stockPoolService.update(missingId, "   ", "desc"))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}