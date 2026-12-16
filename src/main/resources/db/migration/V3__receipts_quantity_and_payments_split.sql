-- Revamp: Part 1 (quantity receipts) = quantity, bill no, received date.
-- Part 2 (payments) = amount, received (payment) date, due date, standalone per purchase.
ALTER TABLE purchase_receipt ADD COLUMN received_date date;
UPDATE purchase_receipt SET received_date = COALESCE(payment_date, CAST(created_at AS date));
ALTER TABLE purchase_receipt ALTER COLUMN received_date SET NOT NULL;

-- Payments recorded directly on a receipt become standalone payments so no amount is lost.
INSERT INTO purchase_payment (id, purchase_id, payment_date, pay_due_date, amount_inr,
                              created_at, created_by, updated_at, updated_by)
SELECT 'migrated-' || id, purchase_id, payment_date, COALESCE(pay_due_date, payment_date), amount_inr,
       created_at, created_by, updated_at, updated_by
FROM purchase_receipt
WHERE amount_inr IS NOT NULL;

UPDATE purchase_payment SET pay_due_date = payment_date WHERE pay_due_date IS NULL;
ALTER TABLE purchase_payment ALTER COLUMN pay_due_date SET NOT NULL;

-- Per-bill allocation is dropped; each payment keeps its full amount.
DROP TABLE purchase_payment_allocation;

ALTER TABLE purchase_receipt DROP CONSTRAINT ck_purchase_receipt_payment_pair;
ALTER TABLE purchase_receipt DROP COLUMN pay_due_date;
ALTER TABLE purchase_receipt DROP COLUMN payment_date;
ALTER TABLE purchase_receipt DROP COLUMN amount_inr;

-- purchases.pay_due_date is now the earliest due date among the purchase's payments.
UPDATE purchases
SET pay_due_date = (SELECT MIN(pp.pay_due_date) FROM purchase_payment pp WHERE pp.purchase_id = purchases.id)
WHERE id IN (SELECT purchase_id FROM purchase_receipt UNION SELECT purchase_id FROM purchase_payment);
