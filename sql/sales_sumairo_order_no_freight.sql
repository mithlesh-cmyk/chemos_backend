-- Manual deployment prerequisite: adds sumairo_sales_order_no and freight to sales_form.
-- Production runs spring.jpa.hibernate.ddl-auto=validate, so Hibernate never adds these columns.
-- Run by hand, once per database, BEFORE deploying the code that maps Sales.sumairoSalesOrderNo and Sales.freight.
ALTER TABLE sales_form
    ADD COLUMN IF NOT EXISTS sumairo_sales_order_no varchar(255),
    ADD COLUMN IF NOT EXISTS freight double precision;
