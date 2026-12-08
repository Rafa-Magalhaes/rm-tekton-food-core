package com.rmtekton.foodcore.domain.stock;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ConflictException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.store.StoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StockPoolService {

    private static final String POOL_NOT_FOUND_MESSAGE = "Centro de estoque não encontrado";
    private static final String POOL_NAME_CONFLICT_MESSAGE = "Já existe um centro de estoque ativo com este nome";

    private final StockPoolRepository stockPoolRepository;
    private final StoreRepository storeRepository;
    private final StockItemRepository stockItemRepository;

    @Transactional
    public StockPool create(String rawName, String rawDescription) {
        String sanitizedName = sanitizeRequiredName(rawName);
        String sanitizedDescription = sanitizeOptionalDescription(rawDescription);

        if (stockPoolRepository.existsByNameIgnoreCaseAndActiveTrue(sanitizedName)) {
            throw new ConflictException(POOL_NAME_CONFLICT_MESSAGE);
        }

        StockPool pool = StockPool.builder()
                .name(sanitizedName)
                .description(sanitizedDescription)
                .active(true)
                .build();

        try {
            return stockPoolRepository.saveAndFlush(pool);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(POOL_NAME_CONFLICT_MESSAGE);
        }
    }

    @Transactional(readOnly = true)
    public List<StockPool> findAllActive() {
        return stockPoolRepository.findAllByActiveTrueOrderByNameAsc();
    }

    @Transactional(readOnly = true)
    public StockPool findActiveById(UUID poolId) {
        if (poolId == null) {
            throw new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE);
        }
        return stockPoolRepository.findByIdAndActiveTrue(poolId)
                .orElseThrow(() -> new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE));
    }

    @Transactional
    public StockPool update(UUID poolId, String rawName, String rawDescription) {
        if (poolId == null) {
            throw new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE);
        }
        String sanitizedName = sanitizeRequiredName(rawName);
        String sanitizedDescription = sanitizeOptionalDescription(rawDescription);

        StockPool pool = stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)
                .orElseThrow(() -> new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE));

        if (stockPoolRepository.existsAnotherActiveByNameIgnoreCase(sanitizedName, pool.getId())) {
            throw new ConflictException(POOL_NAME_CONFLICT_MESSAGE);
        }

        pool.updateDetails(sanitizedName, sanitizedDescription);

        try {
            return stockPoolRepository.saveAndFlush(pool);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(POOL_NAME_CONFLICT_MESSAGE);
        }
    }

    @Transactional
    public void deactivate(UUID poolId) {
        if (poolId == null) {
            throw new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE);
        }

        StockPool pool = stockPoolRepository.findByIdAndActiveTrueForUpdate(poolId)
                .orElseThrow(() -> new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE));

        if (storeRepository.existsByStockPoolIdAndActiveTrue(pool.getId())) {
            throw new BusinessRuleException("Não é possível desativar um centro de estoque que possui lojas ativas vinculadas");
        }

        if (stockItemRepository.existsByStockPoolIdAndActiveTrue(pool.getId())) {
            throw new BusinessRuleException("Não é possível desativar um centro de estoque que possui insumos ativos cadastrados");
        }

        pool.deactivate();
        stockPoolRepository.save(pool);
    }

    private String sanitizeRequiredName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            throw new IllegalArgumentException("O nome do centro de estoque é obrigatório");
        }
        return rawName.trim();
    }

    private String sanitizeOptionalDescription(String rawDescription) {
        if (rawDescription == null || rawDescription.isBlank()) {
            return null;
        }
        return rawDescription.trim();
    }
}