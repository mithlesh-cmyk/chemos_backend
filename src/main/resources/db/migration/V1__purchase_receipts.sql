-- Apply to an existing, provisioned PostgreSQL schema before deploying the application.
CREATE TABLE purchase_receipt_legacy_archive (
    purchase_id varchar(255) PRIMARY KEY REFERENCES purchases(id),
    quantity_received double precision,
    pay_due_date date,
    archived_at timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO purchase_receipt_legacy_archive (purchase_id, quantity_received, pay_due_date)
SELECT id, quantity_received, pay_due_date
FROM purchases
WHERE quantity_received IS NOT NULL OR pay_due_date IS NOT NULL;

UPDATE purchases SET quantity_received = 0, pay_due_date = NULL;
ALTER TABLE purchases ALTER COLUMN quantity_received TYPE numeric USING quantity_received::numeric;

CREATE TABLE purchase_receipt (
    id varchar(255) PRIMARY KEY,
    purchase_id varchar(255) NOT NULL REFERENCES purchases(id),
    quantity decimal(18,3) NOT NULL CHECK (quantity > 0),
    receipt_no varchar(100) NOT NULL CHECK (length(trim(receipt_no)) > 0),
    pay_due_date date NOT NULL,
    payment_date date NOT NULL,
    amount_inr decimal(18,2) NOT NULL CHECK (amount_inr > 0),
    created_at timestamp NOT NULL,
    created_by varchar(255) NOT NULL,
    updated_at timestamp NOT NULL,
    updated_by varchar(255) NOT NULL,
    CONSTRAINT uq_purchase_receipt_number UNIQUE (purchase_id, receipt_no)
);

CREATE INDEX idx_purchase_receipt_purchase_id ON purchase_receipt(purchase_id);
