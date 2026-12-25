CREATE TABLE payments (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id            BIGINT        NOT NULL,
    order_id             BIGINT        NOT NULL,
    method               VARCHAR(20)   NOT NULL CHECK (method IN ('RAZORPAY', 'COUNTER', 'FAKE')),
    provider_order_id    VARCHAR(100),
    provider_payment_id  VARCHAR(100),
    amount               NUMERIC(12,2) NOT NULL CHECK (amount >= 0),
    currency             VARCHAR(3)    NOT NULL DEFAULT 'INR',
    status               VARCHAR(20)   NOT NULL CHECK (status IN
                         ('CREATED', 'CAPTURED', 'FAILED', 'AMOUNT_MISMATCH', 'NEEDS_REFUND', 'REFUNDED')),
    created_at           TIMESTAMP     NOT NULL DEFAULT now(),
    updated_at           TIMESTAMP     NOT NULL DEFAULT now(),
    FOREIGN KEY (order_id, tenant_id) REFERENCES orders (id, tenant_id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX uq_payments_provider_order
    ON payments (method, provider_order_id) WHERE provider_order_id IS NOT NULL;
CREATE UNIQUE INDEX uq_payments_provider_payment
    ON payments (method, provider_payment_id) WHERE provider_payment_id IS NOT NULL;
CREATE INDEX idx_payments_order ON payments (tenant_id, order_id);

-- Used by the webhook in session P2: a repeated event id is rejected by the database
CREATE TABLE payment_events (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    provider     VARCHAR(20)  NOT NULL,
    event_id     VARCHAR(100) NOT NULL,
    event_type   VARCHAR(60)  NOT NULL,
    received_at  TIMESTAMP    NOT NULL DEFAULT now(),
    UNIQUE (provider, event_id)
);