-- Tenant slug: a readable unique name used to identify a restaurant
ALTER TABLE tenants ADD COLUMN slug VARCHAR(60);
UPDATE tenants
SET slug = trim(both '-' from regexp_replace(lower(name), '[^a-z0-9]+', '-', 'g'));
UPDATE tenants SET slug = slug || '-' || id
WHERE slug IN (SELECT slug FROM tenants GROUP BY slug HAVING count(*) > 1);
ALTER TABLE tenants ALTER COLUMN slug SET NOT NULL;
ALTER TABLE tenants ADD CONSTRAINT uq_tenants_slug UNIQUE (slug);

CREATE TABLE users (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id      BIGINT       NOT NULL REFERENCES tenants(id),
    email          VARCHAR(254) NOT NULL,
    password_hash  VARCHAR(100) NOT NULL,
    role           VARCHAR(30)  NOT NULL CHECK (role IN ('RESTAURANT_ADMIN', 'CUSTOMER')),
    created_at     TIMESTAMP    NOT NULL DEFAULT now(),
    UNIQUE (id, tenant_id)
);

-- Email is unique per tenant, ignoring upper and lower case
CREATE UNIQUE INDEX uq_users_tenant_email ON users (tenant_id, lower(email));