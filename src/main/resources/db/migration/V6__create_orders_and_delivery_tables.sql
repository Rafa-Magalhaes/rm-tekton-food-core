ALTER TABLE stores
    ADD COLUMN ifood_store_url VARCHAR(500);

CREATE SEQUENCE seq_casa_order_number
    START WITH 1001
    INCREMENT BY 1;

CREATE TABLE orders (
                        id UUID PRIMARY KEY,
                        order_number VARCHAR(40) NOT NULL,
                        store_id UUID NOT NULL REFERENCES stores (id),
                        stock_pool_id UUID NOT NULL REFERENCES stock_pools (id),
                        channel VARCHAR(20) NOT NULL,
                        order_type VARCHAR(20) NOT NULL DEFAULT 'COMMERCIAL',
                        fulfillment_type VARCHAR(20) NOT NULL,
                        status VARCHAR(30) NOT NULL,
                        payment_status VARCHAR(30) NOT NULL,
                        idempotency_key VARCHAR(120),
                        external_order_id VARCHAR(120),
                        payment_gateway VARCHAR(30),
                        external_payment_id VARCHAR(120),
                        customer_name VARCHAR(120) NOT NULL,
                        customer_phone VARCHAR(20) NOT NULL,
                        delivery_address VARCHAR(255),
                        delivery_neighborhood VARCHAR(120),
                        delivery_complement VARCHAR(120),
                        delivery_reference VARCHAR(255),
                        notes VARCHAR(500),
                        items_subtotal NUMERIC(10, 2) NOT NULL,
                        delivery_fee NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
                        courier_delivery_fee NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
                        discount_amount NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
                        total_amount NUMERIC(10, 2) NOT NULL,
                        coupon_code VARCHAR(60),
                        has_promotional_items BOOLEAN NOT NULL DEFAULT FALSE,
                        contains_paused_items BOOLEAN NOT NULL DEFAULT FALSE,
                        courtesy_reason VARCHAR(255),
                        stock_deducted BOOLEAN NOT NULL DEFAULT FALSE,
                        stock_deducted_at TIMESTAMPTZ,
                        tracking_token UUID,
                        delivery_confirmation_code VARCHAR(4),
                        route_position INTEGER,
                        cancellation_request_status VARCHAR(20) NOT NULL DEFAULT 'NONE',
                        cancellation_requested_at TIMESTAMPTZ,
                        cancellation_request_reason VARCHAR(255),
                        cancelled_by VARCHAR(20),
                        cancellation_category VARCHAR(30),
                        cancellation_reason VARCHAR(255),
                        cancelled_at TIMESTAMPTZ,
                        cancelled_by_user_id UUID REFERENCES users (id),
                        paid_at TIMESTAMPTZ,
                        payment_confirmed_by_user_id UUID REFERENCES users (id),
                        created_by_user_id UUID REFERENCES users (id),
                        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                        updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                        CONSTRAINT ck_orders_channel
                            CHECK (channel IN ('CASA', 'IFOOD', '99FOOD')),
                        CONSTRAINT ck_orders_type
                            CHECK (order_type IN ('COMMERCIAL', 'COURTESY')),
                        CONSTRAINT ck_orders_courtesy_rules
                            CHECK (
                                order_type <> 'COURTESY'
                                    OR (
                                    channel = 'CASA'
                                        AND total_amount = 0
                                        AND delivery_fee = 0
                                        AND payment_status = 'WAIVED'
                                        AND courtesy_reason IS NOT NULL
                                    )
                                ),
                        CONSTRAINT ck_orders_fulfillment_type
                            CHECK (fulfillment_type IN ('DELIVERY', 'PICKUP')),
                        CONSTRAINT ck_orders_pickup_zero_fees
                            CHECK (
                                fulfillment_type <> 'PICKUP'
                                    OR (delivery_fee = 0 AND courier_delivery_fee = 0)
                                ),
                        CONSTRAINT ck_orders_delivery_address
                            CHECK (
                                fulfillment_type <> 'DELIVERY'
                                    OR (delivery_address IS NOT NULL AND delivery_neighborhood IS NOT NULL)
                                ),
                        CONSTRAINT ck_orders_status
                            CHECK (status IN (
                                              'AWAITING_PAYMENT',
                                              'CONFIRMED',
                                              'PREPARING',
                                              'READY_FOR_PICKUP',
                                              'OUT_FOR_DELIVERY',
                                              'COURIER_ARRIVED',
                                              'FINALIZING_DELIVERY',
                                              'COMPLETED',
                                              'CANCELLED'
                                )),
                        CONSTRAINT ck_orders_payment_status
                            CHECK (payment_status IN (
                                                      'PAY_ON_DELIVERY',
                                                      'AWAITING_ONLINE_PAYMENT',
                                                      'PAID',
                                                      'FAILED',
                                                      'REFUNDED',
                                                      'WAIVED'
                                )),
                        CONSTRAINT ck_orders_amounts_non_negative
                            CHECK (
                                items_subtotal >= 0
                                    AND delivery_fee >= 0
                                    AND courier_delivery_fee >= 0
                                    AND discount_amount >= 0
                                    AND total_amount >= 0
                                ),
                        CONSTRAINT ck_orders_idempotency_channel
                            CHECK (
                                (channel = 'CASA' AND idempotency_key IS NOT NULL AND external_order_id IS NULL)
                                    OR (channel IN ('IFOOD', '99FOOD') AND external_order_id IS NOT NULL)
                                ),
                        CONSTRAINT ck_orders_route_position
                            CHECK (route_position IS NULL OR route_position >= 1),
                        CONSTRAINT ck_orders_cancel_request_status
                            CHECK (cancellation_request_status IN ('NONE', 'PENDING', 'APPROVED', 'REJECTED')),
                        CONSTRAINT ck_orders_cancelled_by
                            CHECK (cancelled_by IS NULL OR cancelled_by IN ('STORE', 'CUSTOMER', 'MARKETPLACE')),
                        CONSTRAINT ck_orders_cancellation_category
                            CHECK (
                                cancellation_category IS NULL
                                    OR cancellation_category IN (
                                                                 'OUT_OF_STOCK',
                                                                 'CUSTOMER_REQUEST',
                                                                 'DELIVERY_ISSUE',
                                                                 'PAYMENT_FAILED',
                                                                 'OTHER'
                                    )
                                )
);

CREATE UNIQUE INDEX uk_orders_store_casa_idempotency
    ON orders (store_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE UNIQUE INDEX uk_orders_store_channel_external_id
    ON orders (store_id, channel, external_order_id)
    WHERE external_order_id IS NOT NULL;

CREATE UNIQUE INDEX uk_orders_tracking_token
    ON orders (tracking_token)
    WHERE tracking_token IS NOT NULL;

CREATE UNIQUE INDEX uk_orders_gateway_external_payment
    ON orders (payment_gateway, external_payment_id)
    WHERE external_payment_id IS NOT NULL;

CREATE INDEX idx_orders_store_created
    ON orders (store_id, created_at DESC);

CREATE INDEX idx_orders_pool_status_created
    ON orders (stock_pool_id, status, created_at DESC);

CREATE INDEX idx_orders_customer_phone
    ON orders (customer_phone);

CREATE INDEX idx_orders_delivery_neighborhood
    ON orders (LOWER(delivery_neighborhood))
    WHERE delivery_neighborhood IS NOT NULL;

CREATE INDEX idx_orders_coupon_code
    ON orders (coupon_code)
    WHERE coupon_code IS NOT NULL;

CREATE INDEX idx_orders_pending_accounting
    ON orders (store_id, status)
    WHERE payment_status = 'PAY_ON_DELIVERY';

CREATE INDEX idx_orders_courtesy_summary
    ON orders (store_id, created_at DESC)
    WHERE order_type = 'COURTESY';

CREATE TABLE order_items (
                             id UUID PRIMARY KEY,
                             order_id UUID NOT NULL REFERENCES orders (id),
                             primary_product_id UUID NOT NULL REFERENCES products (id),
                             primary_product_name_snapshot VARCHAR(120) NOT NULL,
                             primary_product_sku_snapshot VARCHAR(60) NOT NULL,
                             primary_product_category_snapshot VARCHAR(30) NOT NULL,
                             primary_product_promotional_snapshot BOOLEAN NOT NULL DEFAULT FALSE,
                             second_half_product_id UUID REFERENCES products (id),
                             second_half_product_name_snapshot VARCHAR(120),
                             second_half_product_sku_snapshot VARCHAR(60),
                             product_crust_id UUID REFERENCES product_crusts (id),
                             product_crust_name_snapshot VARCHAR(120),
                             quantity INTEGER NOT NULL,
                             unit_price NUMERIC(10, 2) NOT NULL,
                             crust_unit_price NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
                             line_total NUMERIC(10, 2) NOT NULL,
                             notes VARCHAR(255),
                             CONSTRAINT ck_order_items_quantity_positive CHECK (quantity >= 1),
                             CONSTRAINT ck_order_items_prices_non_negative
                                 CHECK (unit_price >= 0 AND crust_unit_price >= 0 AND line_total >= 0)
);

CREATE INDEX idx_order_items_order_id
    ON order_items (order_id);

CREATE INDEX idx_order_items_primary_product
    ON order_items (primary_product_id);

CREATE INDEX idx_order_items_second_half_product
    ON order_items (second_half_product_id)
    WHERE second_half_product_id IS NOT NULL;

CREATE TABLE order_payments (
                                id UUID PRIMARY KEY,
                                order_id UUID NOT NULL REFERENCES orders (id),
                                payment_phase VARCHAR(20) NOT NULL,
                                payment_method VARCHAR(30) NOT NULL,
                                amount NUMERIC(10, 2) NOT NULL,
                                cash_received NUMERIC(10, 2),
                                pix_change_amount NUMERIC(10, 2) NOT NULL DEFAULT 0.00,
                                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                                CONSTRAINT ck_order_payments_phase
                                    CHECK (payment_phase IN ('PLANNED', 'CONFIRMED')),
                                CONSTRAINT ck_order_payments_method
                                    CHECK (payment_method IN ('PIX', 'CREDIT_CARD', 'DEBIT_CARD', 'CASH', 'ONLINE_MARKETPLACE')),
                                CONSTRAINT ck_order_payments_amount_positive
                                    CHECK (amount > 0),
                                CONSTRAINT ck_order_payments_cash_change
                                    CHECK (
                                        (cash_received IS NULL AND pix_change_amount = 0)
                                            OR (
                                            payment_method = 'CASH'
                                                AND cash_received >= amount
                                                AND pix_change_amount = cash_received - amount
                                            )
                                        )
);

CREATE INDEX idx_order_payments_order_phase
    ON order_payments (order_id, payment_phase);

CREATE TABLE order_status_history (
                                      id UUID PRIMARY KEY,
                                      order_id UUID NOT NULL REFERENCES orders (id),
                                      status VARCHAR(30) NOT NULL,
                                      notes VARCHAR(255),
                                      changed_by_user_id UUID REFERENCES users (id),
                                      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                                      CONSTRAINT ck_order_status_history_status
                                          CHECK (status IN (
                                                            'AWAITING_PAYMENT',
                                                            'CONFIRMED',
                                                            'PREPARING',
                                                            'READY_FOR_PICKUP',
                                                            'OUT_FOR_DELIVERY',
                                                            'COURIER_ARRIVED',
                                                            'FINALIZING_DELIVERY',
                                                            'COMPLETED',
                                                            'CANCELLED'
                                              ))
);

CREATE INDEX idx_order_status_history_order_created
    ON order_status_history (order_id, created_at ASC);

ALTER TABLE stock_movements
    ADD COLUMN order_id UUID REFERENCES orders (id);

ALTER TABLE stock_movements
DROP CONSTRAINT ck_stock_movements_type;

ALTER TABLE stock_movements
    ADD CONSTRAINT ck_stock_movements_type
        CHECK (movement_type IN ('RESTOCK', 'SALE_DEDUCTION', 'WASTE_OR_LOSS', 'INVENTORY_ADJUSTMENT', 'COURTESY'));

CREATE INDEX idx_stock_movements_order_id
    ON stock_movements (order_id)
    WHERE order_id IS NOT NULL;