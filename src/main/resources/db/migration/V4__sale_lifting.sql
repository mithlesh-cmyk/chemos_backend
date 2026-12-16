-- Sale liftings: replaces the single manual "lifted quantity" on a sale. Apply on every environment.
CREATE TABLE IF NOT EXISTS sale_lifting (
    id varchar(255) PRIMARY KEY,
    sale_id varchar(255) NOT NULL REFERENCES sales_form(id) ON DELETE CASCADE,
    lifting_date date NOT NULL,
    quantity decimal(18,3) NOT NULL CHECK (quantity > 0),
    do_no varchar(100),
    pay_due_date date,
    amount_due_inr decimal(18,2) CHECK (amount_due_inr >= 0),
    payment_received_date date,
    amount_received_inr decimal(18,2) CHECK (amount_received_inr > 0),
    created_at timestamp NOT NULL,
    created_by varchar(255) NOT NULL,
    updated_at timestamp NOT NULL,
    updated_by varchar(255) NOT NULL,
    CONSTRAINT ck_sale_lifting_payment_received_pair CHECK (
        (payment_received_date IS NULL) = (amount_received_inr IS NULL))
);

CREATE INDEX IF NOT EXISTS idx_sale_lifting_sale_id ON sale_lifting(sale_id);

-- DO No is unique per sale only when given (case-sensitive); many liftings may have no DO No.
CREATE UNIQUE INDEX IF NOT EXISTS ux_sale_lifting_do_no ON sale_lifting(sale_id, do_no) WHERE do_no IS NOT NULL;
