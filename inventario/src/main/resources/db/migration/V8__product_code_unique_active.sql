-- ============================================================
-- V8 — Código de producto único solo entre productos NO eliminados
-- ============================================================
-- Los productos se eliminan de forma lógica (deleted = TRUE). Con el UNIQUE
-- global, el código de un producto eliminado quedaba bloqueado para siempre
-- y crear otro producto con ese código daba error 500. No se borra ningún
-- dato: solo se reemplaza la restricción por un índice único parcial.
ALTER TABLE products DROP CONSTRAINT IF EXISTS products_code_key;

CREATE UNIQUE INDEX IF NOT EXISTS ux_products_code_active
    ON products (code)
    WHERE deleted = FALSE;
