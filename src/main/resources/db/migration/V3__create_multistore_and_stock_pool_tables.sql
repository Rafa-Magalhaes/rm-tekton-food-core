CREATE TABLE stock_pools (
                             id UUID PRIMARY KEY,
                             name VARCHAR(120) NOT NULL,
                             description VARCHAR(255),
                             active BOOLEAN NOT NULL DEFAULT TRUE,
                             created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                             updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uk_stock_pools_name_active
    ON stock_pools (LOWER(name))
    WHERE active = TRUE;

CREATE TABLE stores (
                        id UUID PRIMARY KEY,
                        stock_pool_id UUID NOT NULL REFERENCES stock_pools (id),
                        name VARCHAR(120) NOT NULL,
                        code VARCHAR(50) NOT NULL,
                        active BOOLEAN NOT NULL DEFAULT TRUE,
                        created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                        updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uk_stores_code_active
    ON stores (code)
    WHERE active = TRUE;

CREATE INDEX idx_stores_stock_pool_active
    ON stores (stock_pool_id)
    WHERE active = TRUE;

CREATE TABLE stock_items (
                             id UUID PRIMARY KEY,
                             stock_pool_id UUID NOT NULL REFERENCES stock_pools (id),
                             name VARCHAR(120) NOT NULL,
                             sku VARCHAR(60) NOT NULL,
                             unit_of_measure VARCHAR(20) NOT NULL,
                             current_quantity NUMERIC(12, 3) NOT NULL DEFAULT 0.000,
                             minimum_quantity NUMERIC(12, 3) NOT NULL DEFAULT 0.000,
                             active BOOLEAN NOT NULL DEFAULT TRUE,
                             created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                             updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                             CONSTRAINT ck_stock_items_minimum_non_negative CHECK (minimum_quantity >= 0),
                             CONSTRAINT ck_stock_items_unit_of_measure CHECK (unit_of_measure IN ('KG', 'G', 'L', 'ML', 'UNIT'))
);

CREATE UNIQUE INDEX uk_stock_items_pool_sku_active
    ON stock_items (stock_pool_id, sku)
    WHERE active = TRUE;

CREATE INDEX idx_stock_items_pool_active
    ON stock_items (stock_pool_id)
    WHERE active = TRUE;

CREATE TABLE stock_movements (
                                 id UUID PRIMARY KEY,
                                 stock_pool_id UUID NOT NULL REFERENCES stock_pools (id),
                                 stock_item_id UUID NOT NULL REFERENCES stock_items (id),
                                 store_id UUID REFERENCES stores (id),
                                 performed_by_user_id UUID NOT NULL REFERENCES users (id),
                                 stock_item_name_snapshot VARCHAR(120) NOT NULL,
                                 unit_of_measure_snapshot VARCHAR(20) NOT NULL,
                                 movement_type VARCHAR(30) NOT NULL,
                                 quantity_delta NUMERIC(12, 3) NOT NULL,
                                 balance_before NUMERIC(12, 3) NOT NULL,
                                 balance_after NUMERIC(12, 3) NOT NULL,
                                 reason VARCHAR(255) NOT NULL,
                                 created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                                 CONSTRAINT ck_stock_movements_type CHECK (movement_type IN ('RESTOCK', 'SALE_DEDUCTION', 'WASTE_OR_LOSS', 'INVENTORY_ADJUSTMENT')),
                                 CONSTRAINT ck_stock_movements_unit_snapshot CHECK (unit_of_measure_snapshot IN ('KG', 'G', 'L', 'ML', 'UNIT')),
                                 CONSTRAINT ck_stock_movements_delta_non_zero CHECK (quantity_delta <> 0),
                                 CONSTRAINT ck_stock_movements_balance_math CHECK (balance_after = balance_before + quantity_delta)
);

CREATE INDEX idx_stock_movements_item_created
    ON stock_movements (stock_item_id, created_at DESC);

CREATE INDEX idx_stock_movements_pool_store_created
    ON stock_movements (stock_pool_id, store_id, created_at DESC);