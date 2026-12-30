package com.rmtekton.foodcore.api.store;

import com.rmtekton.foodcore.api.store.dto.StoreResponseDTO;
import com.rmtekton.foodcore.domain.store.Store;
import org.springframework.stereotype.Component;

@Component
public class StoreConverter {

    public StoreResponseDTO toResponse(Store store) {
        return StoreResponseDTO.builder()
                .id(store.getId())
                .stockPoolId(store.getStockPoolId())
                .name(store.getName())
                .code(store.getCode())
                .ifoodStoreUrl(store.getIfoodStoreUrl())
                .active(store.isActive())
                .createdAt(store.getCreatedAt())
                .updatedAt(store.getUpdatedAt())
                .build();
    }
}