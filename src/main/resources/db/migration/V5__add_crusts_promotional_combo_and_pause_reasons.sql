ALTER TABLE product_bases
    ADD COLUMN allow_crust BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE products
    ADD COLUMN promotional BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE products
DROP CONSTRAINT ck_products_category;

ALTER TABLE products
    ADD CONSTRAINT ck_products_category
        CHECK (category IN ('SAVORY_PIZZA', 'SWEET_PIZZA', 'DRINK', 'COMBO'));

ALTER TABLE products
    ADD CONSTRAINT ck_products_promotional_no_half
        CHECK (promotional = FALSE OR allow_half_and_half = FALSE);

CREATE TABLE product_crusts (
                                id UUID PRIMARY KEY,
                                stock_pool_id UUID NOT NULL REFERENCES stock_pools (id),
                                product_base_id UUID NOT NULL REFERENCES product_bases (id),
                                name VARCHAR(120) NOT NULL,
                                sku VARCHAR(60) NOT NULL,
                                description VARCHAR(500),
                                price NUMERIC(10, 2) NOT NULL,
                                available BOOLEAN NOT NULL DEFAULT TRUE,
                                active BOOLEAN NOT NULL DEFAULT TRUE,
                                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                                updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                                CONSTRAINT ck_product_crusts_price_non_negative CHECK (price >= 0)
);

CREATE UNIQUE INDEX uk_product_crusts_pool_sku_active
    ON product_crusts (stock_pool_id, sku)
    WHERE active = TRUE;

CREATE INDEX idx_product_crusts_pool_active_available
    ON product_crusts (stock_pool_id, available)
    WHERE active = TRUE;

CREATE INDEX idx_product_crusts_base_active
    ON product_crusts (product_base_id)
    WHERE active = TRUE;

CREATE TABLE product_crust_recipe_items (
                                            id UUID PRIMARY KEY,
                                            product_crust_id UUID NOT NULL REFERENCES product_crusts (id),
                                            stock_item_id UUID NOT NULL REFERENCES stock_items (id),
                                            quantity NUMERIC(12, 3) NOT NULL,
                                            CONSTRAINT ck_product_crust_recipe_items_quantity_positive CHECK (quantity > 0),
                                            CONSTRAINT uk_product_crust_recipe_items_crust_stock UNIQUE (product_crust_id, stock_item_id)
);

CREATE INDEX idx_product_crust_recipe_items_stock_item
    ON product_crust_recipe_items (stock_item_id);

CREATE TABLE product_pause_reasons (
                                       id UUID PRIMARY KEY,
                                       product_id UUID NOT NULL REFERENCES products (id),
                                       reason_type VARCHAR(30) NOT NULL,
                                       stock_item_id UUID REFERENCES stock_items (id),
                                       created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                                       CONSTRAINT ck_product_pause_reasons_type
                                           CHECK (reason_type IN ('MANUAL', 'MISSING_STOCK_ITEM')),
                                       CONSTRAINT ck_product_pause_reasons_consistency
                                           CHECK (
                                               (reason_type = 'MANUAL' AND stock_item_id IS NULL)
                                                   OR (reason_type = 'MISSING_STOCK_ITEM' AND stock_item_id IS NOT NULL)
                                               )
);

CREATE UNIQUE INDEX uk_product_pause_reasons_manual
    ON product_pause_reasons (product_id)
    WHERE reason_type = 'MANUAL';

CREATE UNIQUE INDEX uk_product_pause_reasons_stock_item
    ON product_pause_reasons (product_id, stock_item_id)
    WHERE stock_item_id IS NOT NULL;

CREATE INDEX idx_product_pause_reasons_stock_item
    ON product_pause_reasons (stock_item_id)
    WHERE stock_item_id IS NOT NULL;

CREATE TABLE product_crust_pause_reasons (
                                             id UUID PRIMARY KEY,
                                             product_crust_id UUID NOT NULL REFERENCES product_crusts (id),
                                             reason_type VARCHAR(30) NOT NULL,
                                             stock_item_id UUID REFERENCES stock_items (id),
                                             created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                                             CONSTRAINT ck_product_crust_pause_reasons_type
                                                 CHECK (reason_type IN ('MANUAL', 'MISSING_STOCK_ITEM')),
                                             CONSTRAINT ck_product_crust_pause_reasons_consistency
                                                 CHECK (
                                                     (reason_type = 'MANUAL' AND stock_item_id IS NULL)
                                                         OR (reason_type = 'MISSING_STOCK_ITEM' AND stock_item_id IS NOT NULL)
                                                     )
);

CREATE UNIQUE INDEX uk_product_crust_pause_reasons_manual
    ON product_crust_pause_reasons (product_crust_id)
    WHERE reason_type = 'MANUAL';

CREATE UNIQUE INDEX uk_product_crust_pause_reasons_stock_item
    ON product_crust_pause_reasons (product_crust_id, stock_item_id)
    WHERE stock_item_id IS NOT NULL;

CREATE INDEX idx_product_crust_pause_reasons_stock_item
    ON product_crust_pause_reasons (stock_item_id)
    WHERE stock_item_id IS NOT NULL;

INSERT INTO product_pause_reasons (id, product_id, reason_type, stock_item_id)
SELECT gen_random_uuid(), id, 'MANUAL', NULL
FROM products
WHERE active = TRUE AND available = FALSE;