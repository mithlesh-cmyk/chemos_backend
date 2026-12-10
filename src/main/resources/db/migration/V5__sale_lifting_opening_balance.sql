-- One-time: one opening lifting per sale that already has liftedQty > 0, so the derived total
-- (sum of liftings) matches today's lifted_qty. CONFIRM WITH THE PRODUCT OWNER BEFORE RUNNING ON PRODUCTION.
-- Run once only; the NOT EXISTS guard makes a second run a no-op.
INSERT INTO sale_lifting (id, sale_id, lifting_date, quantity, created_at, created_by, updated_at, updated_by)
SELECT 'opening-' || s.id, s.id, COALESCE(s.date, CAST(s.created_at AS date), CURRENT_DATE),
       ROUND(CAST(s.lifted_qty AS numeric), 3),
       CURRENT_TIMESTAMP, 'system-migration', CURRENT_TIMESTAMP, 'system-migration'
FROM sales_form s
WHERE s.lifted_qty > 0 AND ROUND(CAST(s.lifted_qty AS numeric), 3) > 0
  AND NOT EXISTS (SELECT 1 FROM sale_lifting l WHERE l.sale_id = s.id);
