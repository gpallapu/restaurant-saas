-- Lets other tables prove an item belongs to a given tenant
ALTER TABLE menu_items
    ADD CONSTRAINT uq_menu_items_id_tenant UNIQUE (id, tenant_id);

CREATE TABLE inventory (
    tenant_id     BIGINT    NOT NULL REFERENCES tenants(id),
    menu_item_id  BIGINT    NOT NULL,
    quantity      INT       NOT NULL CHECK (quantity >= 0),
    updated_at    TIMESTAMP NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, menu_item_id),
    FOREIGN KEY (menu_item_id, tenant_id) REFERENCES menu_items (id, tenant_id)
);