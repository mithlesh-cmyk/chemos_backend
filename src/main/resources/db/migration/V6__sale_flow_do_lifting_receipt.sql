-- Sale flow revamp: (1) delivery orders, (2) liftings against a DO, (3) payment receipts. Replaces the V4 lifting shape.
-- Run after V4 (and V5 where applied). Dev had no sale_lifting rows when this was written; on any
-- environment with lifting rows that carry do_no / payment-received data, review them before running.
CREATE TABLE IF NOT EXISTS sale_delivery_order (
    id varchar(255) PRIMARY KEY,
    sale_id varchar(255) NOT NULL REFERENCES sales_form(id) ON DELETE CASCADE,
    do_no varchar(100) NOT NULL CHECK (length(trim(do_no)) > 0),
    quantity decimal(18,3) NOT NULL CHECK (quantity > 0),
    do_date date NOT NULL,
    created_at timestamp NOT NULL,
    created_by varchar(255) NOT NULL,
    updated_at timestamp NOT NULL,
    updated_by varchar(255) NOT NULL,
    CONSTRAINT uq_sale_delivery_order_do_no UNIQUE (sale_id, do_no)
);
CREATE INDEX IF NOT EXISTS idx_sale_delivery_order_sale_id ON sale_delivery_order(sale_id);

CREATE TABLE IF NOT EXISTS sale_payment_receipt (
    id varchar(255) PRIMARY KEY,
    sale_id varchar(255) NOT NULL REFERENCES sales_form(id) ON DELETE CASCADE,
    amount_received_inr decimal(18,2) CHECK (amount_received_inr > 0),
    received_date date,
    created_at timestamp NOT NULL,
    created_by varchar(255) NOT NULL,
    updated_at timestamp NOT NULL,
    updated_by varchar(255) NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_sale_payment_receipt_sale_id ON sale_payment_receipt(sale_id);

-- Lifting: DO is a reference to sale_delivery_order; every business field becomes optional.
DROP INDEX IF EXISTS ux_sale_lifting_do_no;
ALTER TABLE sale_lifting DROP CONSTRAINT IF EXISTS ck_sale_lifting_payment_received_pair;
ALTER TABLE sale_lifting DROP COLUMN IF EXISTS do_no;
ALTER TABLE sale_lifting DROP COLUMN IF EXISTS payment_received_date;
ALTER TABLE sale_lifting DROP COLUMN IF EXISTS amount_received_inr;
ALTER TABLE sale_lifting ALTER COLUMN lifting_date DROP NOT NULL;
ALTER TABLE sale_lifting ALTER COLUMN quantity DROP NOT NULL;
ALTER TABLE sale_lifting ADD COLUMN IF NOT EXISTS delivery_order_id varchar(255) REFERENCES sale_delivery_order(id);
CREATE INDEX IF NOT EXISTS idx_sale_lifting_delivery_order_id ON sale_lifting(delivery_order_id);
