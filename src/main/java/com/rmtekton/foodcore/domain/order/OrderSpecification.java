package com.rmtekton.foodcore.domain.order;

import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class OrderSpecification {

    private OrderSpecification() {
    }

    public static Specification<Order> withFilter(OrderSearchFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter == null) {
                return cb.conjunction();
            }

            if (filter.getStoreId() != null) {
                predicates.add(cb.equal(root.get("storeId"), filter.getStoreId()));
            }
            if (filter.getStockPoolId() != null) {
                predicates.add(cb.equal(root.get("stockPoolId"), filter.getStockPoolId()));
            }
            if (filter.getChannel() != null) {
                predicates.add(cb.equal(root.get("channel"), filter.getChannel()));
            }
            if (filter.getOrderType() != null) {
                predicates.add(cb.equal(root.get("orderType"), filter.getOrderType()));
            }
            if (filter.getFulfillmentType() != null) {
                predicates.add(cb.equal(root.get("fulfillmentType"), filter.getFulfillmentType()));
            }
            if (filter.getStatus() != null) {
                predicates.add(cb.equal(root.get("status"), filter.getStatus()));
            }
            if (filter.getPaymentStatus() != null) {
                predicates.add(cb.equal(root.get("paymentStatus"), filter.getPaymentStatus()));
            }
            if (Boolean.TRUE.equals(filter.getPendingAccounting())) {
                predicates.add(cb.equal(root.get("status"), OrderStatus.COMPLETED));
                predicates.add(cb.equal(root.get("paymentStatus"), PaymentStatus.PAY_ON_DELIVERY));
            }
            if (filter.getCustomerPhone() != null && !filter.getCustomerPhone().isBlank()) {
                String digitsOnly = filter.getCustomerPhone().replaceAll("\\D", "");
                if (!digitsOnly.isEmpty()) {
                    predicates.add(cb.equal(root.get("customerPhone"), digitsOnly));
                }
            }
            if (filter.getDeliveryNeighborhood() != null && !filter.getDeliveryNeighborhood().isBlank()) {
                String normalizedNeighborhood = filter.getDeliveryNeighborhood().trim().toLowerCase(Locale.ROOT);
                predicates.add(cb.equal(cb.lower(root.get("deliveryNeighborhood")), normalizedNeighborhood));
            }
            if (filter.getHasPromotionalItems() != null) {
                predicates.add(cb.equal(root.get("hasPromotionalItems"), filter.getHasPromotionalItems()));
            }
            if (filter.getCouponCode() != null && !filter.getCouponCode().isBlank()) {
                String normalizedCoupon = filter.getCouponCode().trim().toUpperCase(Locale.ROOT);
                predicates.add(cb.equal(root.get("couponCode"), normalizedCoupon));
            }
            if (filter.getCancellationCategory() != null) {
                predicates.add(cb.equal(root.get("cancellationCategory"), filter.getCancellationCategory()));
            }
            if (filter.getCreatedFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), filter.getCreatedFrom()));
            }
            if (filter.getCreatedTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), filter.getCreatedTo()));
            }
            if (filter.getProductId() != null) {
                Subquery<UUID> itemSubquery = query.subquery(UUID.class);
                Root<OrderItem> itemRoot = itemSubquery.from(OrderItem.class);
                itemSubquery.select(itemRoot.get("id"))
                        .where(
                                cb.equal(itemRoot.get("orderId"), root.get("id")),
                                cb.or(
                                        cb.equal(itemRoot.get("primaryProductId"), filter.getProductId()),
                                        cb.equal(itemRoot.get("secondHalfProductId"), filter.getProductId())
                                )
                        );
                predicates.add(cb.exists(itemSubquery));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}