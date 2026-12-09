-- Manual deployment prerequisite: adds sumairo_link_field to purchases.
-- Production runs spring.jpa.hibernate.ddl-auto=validate, so Hibernate never adds this column.
-- Run by hand, once per database, BEFORE deploying the code that maps Purchase.sumairoLinkField.
ALTER TABLE purchases
    ADD COLUMN IF NOT EXISTS sumairo_link_field varchar(255);
