ALTER TABLE carts  ADD COLUMN user_id BIGINT;
ALTER TABLE orders ADD COLUMN user_id BIGINT;

ALTER TABLE carts  ADD CONSTRAINT fk_carts_user
    FOREIGN KEY (user_id, tenant_id) REFERENCES users (id, tenant_id);
ALTER TABLE orders ADD CONSTRAINT fk_orders_user
    FOREIGN KEY (user_id, tenant_id) REFERENCES users (id, tenant_id);

CREATE INDEX idx_orders_user ON orders (tenant_id, user_id);