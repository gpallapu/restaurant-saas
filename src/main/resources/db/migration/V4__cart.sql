CREATE TABLE carts (
    id          BIGINT    GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id   BIGINT    NOT NULL REFERENCES tenants(id),
    created_at  TIMESTAMP NOT NULL DEFAULT now(),
    UNIQUE (id, tenant_id)
);

CREATE TABLE cart_items (
    tenant_id     BIGINT NOT NULL,
    cart_id       BIGINT NOT NULL,
    menu_item_id  BIGINT NOT NULL,
    quantity      INT    NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (cart_id, menu_item_id),
    FOREIGN KEY (cart_id, tenant_id) REFERENCES carts (id, tenant_id) ON DELETE CASCADE,
    FOREIGN KEY (menu_item_id, tenant_id) REFERENCES menu_items (id, tenant_id)
);