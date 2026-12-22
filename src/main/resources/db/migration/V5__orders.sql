CREATE TABLE orders (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id   BIGINT        NOT NULL REFERENCES tenants(id),
    status      VARCHAR(20)   NOT NULL CHECK (status IN ('PENDING', 'PAID', 'CANCELLED')),
    total       NUMERIC(12,2) NOT NULL CHECK (total >= 0),
    created_at  TIMESTAMP     NOT NULL DEFAULT now(),
    UNIQUE (id, tenant_id)
);

CREATE TABLE order_items (
    tenant_id     BIGINT        NOT NULL,
    order_id      BIGINT        NOT NULL,
    menu_item_id  BIGINT        NOT NULL,
    name          VARCHAR(120)  NOT NULL,          -- copied at checkout
    unit_price    NUMERIC(10,2) NOT NULL,          -- copied at checkout
    quantity      INT           NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (order_id, menu_item_id),
    FOREIGN KEY (order_id, tenant_id) REFERENCES orders (id, tenant_id) ON DELETE CASCADE,
    FOREIGN KEY (menu_item_id, tenant_id) REFERENCES menu_items (id, tenant_id)
);

CREATE TABLE reservations (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id     BIGINT      NOT NULL,
    order_id      BIGINT      NOT NULL,
    menu_item_id  BIGINT      NOT NULL,
    quantity      INT         NOT NULL CHECK (quantity > 0),
    status        VARCHAR(20) NOT NULL CHECK (status IN ('RESERVED', 'CONFIRMED', 'RELEASED')),
    expires_at    TIMESTAMP   NOT NULL,
    FOREIGN KEY (order_id, tenant_id) REFERENCES orders (id, tenant_id) ON DELETE CASCADE,
    FOREIGN KEY (menu_item_id, tenant_id) REFERENCES menu_items (id, tenant_id)
);

CREATE INDEX idx_reservations_expiry ON reservations (status, expires_at);