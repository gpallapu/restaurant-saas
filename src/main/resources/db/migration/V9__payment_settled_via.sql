ALTER TABLE payments ADD COLUMN settled_via VARCHAR(10)
    CHECK (settled_via IN ('BROWSER', 'WEBHOOK', 'RECONCILE'));