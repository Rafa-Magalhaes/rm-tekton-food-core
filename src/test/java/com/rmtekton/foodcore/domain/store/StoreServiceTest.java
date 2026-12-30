package com.rmtekton.foodcore.domain.store;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ConflictException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StoreServiceTest {

    @Mock
    private StoreRepository storeRepository;

    @Mock
    private StockPoolRepository stockPoolRepository;

    @InjectMocks
    private StoreService storeService;

    @Nested
    @DisplayName("Cenários Padrão do StoreService")
    class StandardScenarios {

        @Test
        @DisplayName("Deve normalizar código em maiúsculas, higienizar ifoodStoreUrl e salvar loja vinculada ao StockPool ativo")
        void shouldCreateStoreWithNormalizedCodeIfoodUrlAndActivePool() {
            UUID poolId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha Central").active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(storeRepository.existsByCodeAndActiveTrue("BELLA-PIZZA")).thenReturn(false);
            when(storeRepository.saveAndFlush(any(Store.class))).thenAnswer(inv -> inv.getArgument(0));

            Store created = storeService.create(
                    "  Bella Pizza  ",
                    "  bella-pizza  ",
                    poolId,
                    "  https://www.ifood.com.br/delivery/recife-pe/bella-pizza  "
            );

            ArgumentCaptor<Store> captor = ArgumentCaptor.forClass(Store.class);
            verify(storeRepository).saveAndFlush(captor.capture());

            assertThat(captor.getValue().getName()).isEqualTo("Bella Pizza");
            assertThat(captor.getValue().getCode()).isEqualTo("BELLA-PIZZA");
            assertThat(captor.getValue().getIfoodStoreUrl())
                    .isEqualTo("https://www.ifood.com.br/delivery/recife-pe/bella-pizza");
            assertThat(captor.getValue().getStockPool()).isSameAs(pool);
            assertThat(captor.getValue().isActive()).isTrue();
            assertThat(created).isSameAs(captor.getValue());
        }

        @Test
        @DisplayName("Deve listar todas as lojas ativas quando filtro de pool for nulo ou filtrar pelo StockPool informado")
        void shouldListAllActiveStoresOrFilterByStockPool() {
            UUID poolId = UUID.randomUUID();
            Store store = Store.builder().id(UUID.randomUUID()).name("Bella Pizza").code("BELLA").active(true).build();

            when(storeRepository.findAllByActiveTrueOrderByNameAsc()).thenReturn(List.of(store));
            when(storeRepository.findAllByStockPoolIdAndActiveTrueOrderByNameAsc(poolId)).thenReturn(List.of(store));

            assertThat(storeService.findAllActive(null)).containsExactly(store);
            assertThat(storeService.findAllActive(poolId)).containsExactly(store);
        }

        @Test
        @DisplayName("Deve atualizar loja sob lock pessimista mantendo próprio código, atualizando ifoodStoreUrl e migrando StockPool")
        void shouldUpdateStoreUnderPessimisticLockKeepingOwnCodeAndUpdatingIfoodUrl() {
            UUID storeId = UUID.randomUUID();
            UUID oldPoolId = UUID.randomUUID();
            UUID newPoolId = UUID.randomUUID();

            StockPool oldPool = StockPool.builder().id(oldPoolId).name("Cozinha Matriz").active(true).build();
            StockPool newPool = StockPool.builder().id(newPoolId).name("Cozinha Filial").active(true).build();
            Store store = Store.builder()
                    .id(storeId)
                    .name("Bella Pizza")
                    .code("BELLA-PIZZA")
                    .stockPool(oldPool)
                    .active(true)
                    .build();

            when(storeRepository.findByIdAndActiveTrueForUpdate(storeId)).thenReturn(Optional.of(store));
            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(newPoolId)).thenReturn(Optional.of(newPool));
            when(storeRepository.existsAnotherActiveByCode("BELLA-PIZZA", storeId)).thenReturn(false);
            when(storeRepository.saveAndFlush(store)).thenReturn(store);

            Store updated = storeService.update(
                    storeId,
                    "  Bella Pizza Filial  ",
                    "  bella-pizza ",
                    newPoolId,
                    "https://www.ifood.com.br/delivery/recife-pe/bella-filial"
            );

            assertThat(updated.getName()).isEqualTo("Bella Pizza Filial");
            assertThat(updated.getCode()).isEqualTo("BELLA-PIZZA");
            assertThat(updated.getIfoodStoreUrl())
                    .isEqualTo("https://www.ifood.com.br/delivery/recife-pe/bella-filial");
            assertThat(updated.getStockPool()).isSameAs(newPool);
            verify(storeRepository).findByIdAndActiveTrueForUpdate(storeId);
            verify(storeRepository).saveAndFlush(store);
        }

        @Test
        @DisplayName("Deve executar Soft Delete na loja sob lock pessimista sem nunca chamar DELETE físico")
        void shouldDeactivateStoreWithSoftDeleteUnderPessimisticLock() {
            UUID storeId = UUID.randomUUID();
            Store store = Store.builder().id(storeId).name("TB Pizza").code("TB-PIZZA").active(true).build();

            when(storeRepository.findByIdAndActiveTrueForUpdate(storeId)).thenReturn(Optional.of(store));

            storeService.deactivate(storeId);

            assertThat(store.isActive()).isFalse();
            verify(storeRepository).findByIdAndActiveTrueForUpdate(storeId);
            verify(storeRepository).save(store);
            verify(storeRepository, never()).delete(any());
            verify(storeRepository, never()).deleteById(any());
        }
    }

    @Nested
    @DisplayName("Cenários Extremos e Cisnes Negros do StoreService")
    class BlackSwanScenarios {

        @Test
        @DisplayName("Deve bloquear vínculo de loja a um StockPool inexistente ou desativado no create e no update")
        void shouldThrowNotFoundWhenStockPoolIsInactiveOrMissingInCreateAndUpdate() {
            UUID storeId = UUID.randomUUID();
            UUID inactivePoolId = UUID.randomUUID();
            Store store = Store.builder().id(storeId).name("Bella Pizza").code("BELLA").active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(inactivePoolId)).thenReturn(Optional.empty());
            when(storeRepository.findByIdAndActiveTrueForUpdate(storeId)).thenReturn(Optional.of(store));

            assertThatThrownBy(() -> storeService.create("Bella Pizza", "BELLA-PIZZA", inactivePoolId))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessage("Centro de estoque não encontrado");

            assertThatThrownBy(() -> storeService.update(storeId, "Bella Pizza", "BELLA", inactivePoolId))
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessage("Centro de estoque não encontrado");

            verify(storeRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("Deve lançar ConflictException quando código já existir ou ocorrer colisão concorrente no create e no update")
        void shouldThrowConflictOnDuplicateCodeOrRaceConditionInCreateAndUpdate() {
            UUID storeId = UUID.randomUUID();
            UUID poolId = UUID.randomUUID();
            StockPool pool = StockPool.builder().id(poolId).name("Cozinha Central").active(true).build();
            Store store = Store.builder().id(storeId).name("TB Pizza").code("TB-PIZZA").stockPool(pool).active(true).build();

            when(stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)).thenReturn(Optional.of(pool));
            when(storeRepository.existsByCodeAndActiveTrue("BELLA-PIZZA")).thenReturn(false);
            when(storeRepository.saveAndFlush(any(Store.class)))
                    .thenThrow(new DataIntegrityViolationException("uk_stores_code_active"));

            assertThatThrownBy(() -> storeService.create("Bella Pizza", "bella-pizza", poolId))
                    .isInstanceOf(ConflictException.class);

            when(storeRepository.findByIdAndActiveTrueForUpdate(storeId)).thenReturn(Optional.of(store));
            when(storeRepository.existsAnotherActiveByCode("BELLA-PIZZA", storeId)).thenReturn(true);

            assertThatThrownBy(() -> storeService.update(storeId, "TB Pizza", "bella-pizza", poolId))
                    .isInstanceOf(ConflictException.class)
                    .hasMessage("Já existe uma loja ativa cadastrada com este código");
        }

        @Test
        @DisplayName("Deve rejeitar ifoodStoreUrl com protocolo inválido (ex.: javascript: ou ftp:)")
        void shouldRejectInvalidIfoodStoreUrlProtocol() {
            UUID poolId = UUID.randomUUID();
            UUID storeId = UUID.randomUUID();

            assertThatThrownBy(() -> storeService.create("Bella Pizza", "BELLA", poolId, "javascript:alert(1)"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("http:// ou https://");

            assertThatThrownBy(() -> storeService.update(storeId, "Bella Pizza", "BELLA", poolId, "ftp://ifood.com"))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("http:// ou https://");
        }

        @Test
        @DisplayName("Deve rejeitar IDs nulos ou inexistentes e textos obrigatórios em branco com exceções de domínio")
        void shouldRejectNullIdsAndBlankInputs() {
            UUID missingStoreId = UUID.randomUUID();
            UUID poolId = UUID.randomUUID();
            when(storeRepository.findByIdAndActiveTrueForUpdate(missingStoreId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> storeService.create("   ", "CODE", poolId))
                    .isInstanceOf(BusinessRuleException.class);
            assertThatThrownBy(() -> storeService.create("Loja", "   ", poolId))
                    .isInstanceOf(BusinessRuleException.class);
            assertThatThrownBy(() -> storeService.create("Loja", "CODE", null))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> storeService.update(null, "Loja", "CODE", poolId))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> storeService.update(missingStoreId, "Loja", "CODE", poolId))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> storeService.findActiveById(null))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> storeService.deactivate(null))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }
}