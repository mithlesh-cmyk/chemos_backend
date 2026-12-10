-- Quantity-only receipts are allowed; payments are now recorded separately and allocated to receipts.
ALTER TABLE purchase_receipt ALTER COLUMN pay_due_date DROP NOT NULL;
ALTER TABLE purchase_receipt ALTER COLUMN payment_date DROP NOT NULL;
ALTER TABLE purchase_receipt ALTER COLUMN amount_inr DROP NOT NULL;
ALTER TABLE purchase_receipt ADD CONSTRAINT ck_purchase_receipt_payment_pair CHECK (
    (payment_date IS NULL AND amount_inr IS NULL) OR (payment_date IS NOT NULL AND amount_inr IS NOT NULL));

CREATE TABLE purchase_payment (
    id varchar(255) PRIMARY KEY,
    purchase_id varchar(255) NOT NULL REFERENCES purchases(id),
    payment_date date NOT NULL,
    pay_due_date date,
    amount_inr decimal(18,2) NOT NULL CHECK (amount_inr > 0),
    created_at timestamp NOT NULL,
    created_by varchar(255) NOT NULL,
    updated_at timestamp NOT NULL,
    updated_by varchar(255) NOT NULL
);
CREATE INDEX idx_purchase_payment_purchase_id ON purchase_payment(purchase_id);

CREATE TABLE purchase_payment_allocation (
    id varchar(255) PRIMARY KEY,
    payment_id varchar(255) NOT NULL REFERENCES purchase_payment(id),
    receipt_id varchar(255) NOT NULL REFERENCES purchase_receipt(id),
    amount_inr decimal(18,2) NOT NULL CHECK (amount_inr > 0),
    CONSTRAINT uq_purchase_payment_allocation UNIQUE (payment_id, receipt_id)
);
CREATE INDEX idx_purchase_payment_allocation_receipt_id ON purchase_payment_allocation(receipt_id);
