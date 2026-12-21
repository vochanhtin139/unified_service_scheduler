ALTER TABLE appointments
    DROP CONSTRAINT appointments_customer_idempotency_uk,
    DROP COLUMN idempotency_key;
