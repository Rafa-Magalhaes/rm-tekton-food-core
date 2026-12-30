package com.rmtekton.foodcore.domain.store;

import com.rmtekton.foodcore.domain.exception.BusinessRuleException;
import com.rmtekton.foodcore.domain.exception.ConflictException;
import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.stock.StockPool;
import com.rmtekton.foodcore.domain.stock.StockPoolRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StoreService {

    private static final String STORE_NOT_FOUND_MESSAGE = "Loja não encontrada";
    private static final String POOL_NOT_FOUND_MESSAGE = "Centro de estoque não encontrado";
    private static final String STORE_CODE_CONFLICT_MESSAGE = "Já existe uma loja ativa cadastrada com este código";

    private final StoreRepository storeRepository;
    private final StockPoolRepository stockPoolRepository;

    @Transactional
    public Store create(String rawName, String rawCode, UUID stockPoolId) {
        return create(rawName, rawCode, stockPoolId, null);
    }

    @Transactional
    public Store create(String rawName, String rawCode, UUID stockPoolId, String rawIfoodStoreUrl) {
        String sanitizedName = sanitizeRequiredText(rawName, "O nome da loja é obrigatório");
        String normalizedCode = normalizeCode(rawCode);
        String sanitizedIfoodStoreUrl = sanitizeOptionalUrl(rawIfoodStoreUrl);
        if (stockPoolId == null) {
            throw new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE);
        }

        StockPool activePool = stockPoolRepository.findByIdAndActiveTrueForUpdate(stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE));

        if (storeRepository.existsByCodeAndActiveTrue(normalizedCode)) {
            throw new ConflictException(STORE_CODE_CONFLICT_MESSAGE);
        }

        Store store = Store.builder()
                .name(sanitizedName)
                .code(normalizedCode)
                .ifoodStoreUrl(sanitizedIfoodStoreUrl)
                .stockPool(activePool)
                .active(true)
                .build();

        try {
            return storeRepository.saveAndFlush(store);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(STORE_CODE_CONFLICT_MESSAGE);
        }
    }

    @Transactional(readOnly = true)
    public List<Store> findAllActive(UUID stockPoolId) {
        if (stockPoolId == null) {
            return storeRepository.findAllByActiveTrueOrderByNameAsc();
        }
        return storeRepository.findAllByStockPoolIdAndActiveTrueOrderByNameAsc(stockPoolId);
    }

    @Transactional(readOnly = true)
    public Store findActiveById(UUID storeId) {
        if (storeId == null) {
            throw new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE);
        }
        return storeRepository.findByIdAndActiveTrue(storeId)
                .orElseThrow(() -> new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE));
    }

    @Transactional
    public Store update(UUID storeId, String rawName, String rawCode, UUID stockPoolId) {
        return update(storeId, rawName, rawCode, stockPoolId, null);
    }

    @Transactional
    public Store update(
            UUID storeId,
            String rawName,
            String rawCode,
            UUID stockPoolId,
            String rawIfoodStoreUrl
    ) {
        if (storeId == null) {
            throw new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE);
        }
        String sanitizedName = sanitizeRequiredText(rawName, "O nome da loja é obrigatório");
        String normalizedCode = normalizeCode(rawCode);
        String sanitizedIfoodStoreUrl = sanitizeOptionalUrl(rawIfoodStoreUrl);
        if (stockPoolId == null) {
            throw new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE);
        }

        Store lockedStore = storeRepository.findByIdAndActiveTrueForUpdate(storeId)
                .orElseThrow(() -> new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE));

        StockPool targetPool = stockPoolRepository.findByIdAndActiveTrueForUpdate(stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(POOL_NOT_FOUND_MESSAGE));

        if (storeRepository.existsAnotherActiveByCode(normalizedCode, lockedStore.getId())) {
            throw new ConflictException(STORE_CODE_CONFLICT_MESSAGE);
        }

        lockedStore.updateDetails(sanitizedName, normalizedCode, targetPool, sanitizedIfoodStoreUrl);

        try {
            return storeRepository.saveAndFlush(lockedStore);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(STORE_CODE_CONFLICT_MESSAGE);
        }
    }

    @Transactional
    public void deactivate(UUID storeId) {
        if (storeId == null) {
            throw new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE);
        }
        Store lockedStore = storeRepository.findByIdAndActiveTrueForUpdate(storeId)
                .orElseThrow(() -> new ResourceNotFoundException(STORE_NOT_FOUND_MESSAGE));
        lockedStore.deactivate();
        storeRepository.save(lockedStore);
    }

    private String sanitizeRequiredText(String rawValue, String errorMessage) {
        if (rawValue == null || rawValue.isBlank()) {
            throw new BusinessRuleException(errorMessage);
        }
        return rawValue.trim();
    }

    private String normalizeCode(String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            throw new BusinessRuleException("O código da loja é obrigatório");
        }
        return rawCode.trim().toUpperCase(Locale.ROOT);
    }

    private String sanitizeOptionalUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        String trimmed = rawUrl.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            throw new BusinessRuleException("A URL da loja no iFood deve iniciar com http:// ou https://");
        }
        return trimmed;
    }
}