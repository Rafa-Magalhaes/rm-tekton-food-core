ALTER TABLE stock_items
    ADD COLUMN package_quantity NUMERIC(12, 3);

ALTER TABLE stock_items
    ADD CONSTRAINT ck_stock_items_package_quantity_positive
        CHECK (package_quantity IS NULL OR package_quantity > 0);

CREATE TABLE product_bases (
                               id UUID PRIMARY KEY,
                               stock_pool_id UUID NOT NULL REFERENCES stock_pools (id),
                               name VARCHAR(120) NOT NULL,
                               code VARCHAR(50) NOT NULL,
                               active BOOLEAN NOT NULL DEFAULT TRUE,
                               created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                               updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX uk_product_bases_pool_code_active
    ON product_bases (stock_pool_id, code)
    WHERE active = TRUE;

CREATE INDEX idx_product_bases_pool_active
    ON product_bases (stock_pool_id)
    WHERE active = TRUE;

CREATE TABLE product_base_items (
                                    id UUID PRIMARY KEY,
                                    product_base_id UUID NOT NULL REFERENCES product_bases (id),
                                    stock_item_id UUID NOT NULL REFERENCES stock_items (id),
                                    quantity NUMERIC(12, 3) NOT NULL,
                                    CONSTRAINT ck_product_base_items_quantity_positive CHECK (quantity > 0),
                                    CONSTRAINT uk_product_base_items_base_stock UNIQUE (product_base_id, stock_item_id)
);

CREATE INDEX idx_product_base_items_stock_item
    ON product_base_items (stock_item_id);

CREATE TABLE products (
                          id UUID PRIMARY KEY,
                          stock_pool_id UUID NOT NULL REFERENCES stock_pools (id),
                          product_base_id UUID REFERENCES product_bases (id),
                          name VARCHAR(120) NOT NULL,
                          sku VARCHAR(60) NOT NULL,
                          category VARCHAR(30) NOT NULL,
                          description VARCHAR(500),
                          image_url VARCHAR(500),
                          price NUMERIC(10, 2) NOT NULL,
                          allow_half_and_half BOOLEAN NOT NULL DEFAULT FALSE,
                          available BOOLEAN NOT NULL DEFAULT TRUE,
                          active BOOLEAN NOT NULL DEFAULT TRUE,
                          created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                          updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                          CONSTRAINT ck_products_category CHECK (category IN ('SAVORY_PIZZA', 'SWEET_PIZZA', 'DRINK', 'SIDE', 'OTHER')),
                          CONSTRAINT ck_products_price_non_negative CHECK (price >= 0),
                          CONSTRAINT ck_products_half_requires_base CHECK (allow_half_and_half = FALSE OR product_base_id IS NOT NULL)
);

CREATE UNIQUE INDEX uk_products_pool_sku_active
    ON products (stock_pool_id, sku)
    WHERE active = TRUE;

CREATE INDEX idx_products_pool_active_available
    ON products (stock_pool_id, available)
    WHERE active = TRUE;

CREATE INDEX idx_products_base_active
    ON products (product_base_id)
    WHERE active = TRUE;

CREATE TABLE product_recipe_items (
                                      id UUID PRIMARY KEY,
                                      product_id UUID NOT NULL REFERENCES products (id),
                                      stock_item_id UUID NOT NULL REFERENCES stock_items (id),
                                      quantity NUMERIC(12, 3) NOT NULL,
                                      CONSTRAINT ck_product_recipe_items_quantity_positive CHECK (quantity > 0),
                                      CONSTRAINT uk_product_recipe_items_product_stock UNIQUE (product_id, stock_item_id)
);

CREATE INDEX idx_product_recipe_items_stock_item
    ON product_recipe_items (stock_item_id);