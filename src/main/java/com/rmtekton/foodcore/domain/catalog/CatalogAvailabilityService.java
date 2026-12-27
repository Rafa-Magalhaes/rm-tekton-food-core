package com.rmtekton.foodcore.domain.catalog;

import com.rmtekton.foodcore.domain.exception.ResourceNotFoundException;
import com.rmtekton.foodcore.domain.stock.StockItem;
import com.rmtekton.foodcore.domain.stock.StockItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CatalogAvailabilityService {

    private static final String STOCK_ITEM_NOT_FOUND_MESSAGE = "Insumo não encontrado neste centro de estoque";

    private final StockItemRepository stockItemRepository;
    private final ProductRepository productRepository;
    private final ProductCrustRepository productCrustRepository;
    private final ProductPauseReasonRepository productPauseReasonRepository;
    private final ProductCrustPauseReasonRepository productCrustPauseReasonRepository;

    @Transactional
    public StockItemAvailabilityBatchResult updateAvailabilityByStockItem(
            UUID stockPoolId,
            UUID stockItemId,
            boolean available
    ) {
        return available
                ? unpauseByStockItem(stockPoolId, stockItemId)
                : pauseByStockItem(stockPoolId, stockItemId);
    }

    @Transactional
    public StockItemAvailabilityBatchResult pauseByStockItem(UUID stockPoolId, UUID stockItemId) {
        StockItem stockItem = findActiveStockItem(stockPoolId, stockItemId);

        // Lock em ordem determinística por UUID (Product -> ProductCrust) para evitar deadlocks concorrentes
        List<Product> products = productRepository.findAllActiveUsingStockItemForUpdate(stockPoolId, stockItem.getId());
        List<UUID> affectedProductIds = new ArrayList<>();

        for (Product product : products) {
            if (!productPauseReasonRepository.existsByProductIdAndStockItemId(product.getId(), stockItem.getId())) {
                ProductPauseReason reason = ProductPauseReason.builder()
                        .product(product)
                        .reasonType(PauseReasonType.MISSING_STOCK_ITEM)
                        .stockItem(stockItem)
                        .build();
                productPauseReasonRepository.saveAndFlush(reason);
            }
            if (product.isAvailable()) {
                product.changeAvailability(false);
                productRepository.saveAndFlush(product);
            }
            affectedProductIds.add(product.getId());
        }

        List<ProductCrust> crusts = productCrustRepository.findAllActiveUsingStockItemForUpdate(stockPoolId, stockItem.getId());
        List<UUID> affectedCrustIds = new ArrayList<>();

        for (ProductCrust crust : crusts) {
            if (!productCrustPauseReasonRepository.existsByProductCrustIdAndStockItemId(crust.getId(), stockItem.getId())) {
                ProductCrustPauseReason reason = ProductCrustPauseReason.builder()
                        .productCrust(crust)
                        .reasonType(PauseReasonType.MISSING_STOCK_ITEM)
                        .stockItem(stockItem)
                        .build();
                productCrustPauseReasonRepository.saveAndFlush(reason);
            }
            if (crust.isAvailable()) {
                crust.changeAvailability(false);
                productCrustRepository.saveAndFlush(crust);
            }
            affectedCrustIds.add(crust.getId());
        }

        return StockItemAvailabilityBatchResult.builder()
                .stockPoolId(stockPoolId)
                .stockItemId(stockItem.getId())
                .stockItemName(stockItem.getName())
                .available(false)
                .affectedProductIds(affectedProductIds)
                .affectedCrustIds(affectedCrustIds)
                .stillPausedProductIds(List.of())
                .stillPausedCrustIds(List.of())
                .build();
    }

    @Transactional
    public StockItemAvailabilityBatchResult unpauseByStockItem(UUID stockPoolId, UUID stockItemId) {
        StockItem stockItem = findActiveStockItem(stockPoolId, stockItemId);

        List<Product> pausedProducts = productRepository.findAllActivePausedByStockItemForUpdate(stockPoolId, stockItem.getId());
        List<UUID> unpausedProductIds = new ArrayList<>();
        List<UUID> stillPausedProductIds = new ArrayList<>();

        for (Product product : pausedProducts) {
            productPauseReasonRepository.deleteByProductIdAndStockItemId(product.getId(), stockItem.getId());
            boolean hasRemainingReasons = productPauseReasonRepository.existsByProductId(product.getId());
            if (!hasRemainingReasons) {
                product.changeAvailability(true);
                productRepository.saveAndFlush(product);
                unpausedProductIds.add(product.getId());
            } else {
                stillPausedProductIds.add(product.getId());
            }
        }

        List<ProductCrust> pausedCrusts = productCrustRepository.findAllActivePausedByStockItemForUpdate(stockPoolId, stockItem.getId());
        List<UUID> unpausedCrustIds = new ArrayList<>();
        List<UUID> stillPausedCrustIds = new ArrayList<>();

        for (ProductCrust crust : pausedCrusts) {
            productCrustPauseReasonRepository.deleteByProductCrustIdAndStockItemId(crust.getId(), stockItem.getId());
            boolean hasRemainingReasons = productCrustPauseReasonRepository.existsByProductCrustId(crust.getId());
            if (!hasRemainingReasons) {
                crust.changeAvailability(true);
                productCrustRepository.saveAndFlush(crust);
                unpausedCrustIds.add(crust.getId());
            } else {
                stillPausedCrustIds.add(crust.getId());
            }
        }

        return StockItemAvailabilityBatchResult.builder()
                .stockPoolId(stockPoolId)
                .stockItemId(stockItem.getId())
                .stockItemName(stockItem.getName())
                .available(true)
                .affectedProductIds(unpausedProductIds)
                .affectedCrustIds(unpausedCrustIds)
                .stillPausedProductIds(stillPausedProductIds)
                .stillPausedCrustIds(stillPausedCrustIds)
                .build();
    }

    private StockItem findActiveStockItem(UUID stockPoolId, UUID stockItemId) {
        if (stockPoolId == null || stockItemId == null) {
            throw new ResourceNotFoundException(STOCK_ITEM_NOT_FOUND_MESSAGE);
        }
        return stockItemRepository.findByIdAndStockPoolIdAndActiveTrue(stockItemId, stockPoolId)
                .orElseThrow(() -> new ResourceNotFoundException(STOCK_ITEM_NOT_FOUND_MESSAGE));
    }
}