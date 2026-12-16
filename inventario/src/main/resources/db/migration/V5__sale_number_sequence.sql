-- ============================================================
-- V5 — Numeración de ventas persistente
-- ============================================================
-- Antes el correlativo vivía en memoria (AtomicLong) y volvía a 1 cada vez
-- que se reiniciaba el backend: la primera venta tras reabrir la app el
-- mismo día chocaba con el UNIQUE de sales.sale_number.
-- Ahora el correlativo sale de una secuencia de PostgreSQL, que sobrevive a
-- reinicios. Empieza después del mayor correlativo ya usado, así que nunca
-- repite un número existente.
CREATE SEQUENCE IF NOT EXISTS sale_number_seq START WITH 1 INCREMENT BY 1;

SELECT setval(
    'sale_number_seq',
    GREATEST(
        COALESCE((SELECT MAX(CAST(SUBSTRING(sale_number FROM '([0-9]+)$') AS BIGINT)) FROM sales), 0),
        COALESCE((SELECT MAX(id) FROM sales), 0)
    ) + 1,
    false
);

-- El número tiene formato VTA-yyyyMMdd-NNNNN (18+ caracteres); se amplía el
-- campo para que el correlativo pueda crecer sin truncarse.
ALTER TABLE sales ALTER COLUMN sale_number TYPE VARCHAR(30);
