-- ============================================================
-- V6 — Guías de entrada de mercadería (PB10) y motivo de salida (PB11)
-- ============================================================

-- Guía de entrada: cabecera con proveedor y factura; cada producto recibido
-- es un movimiento ENTRY que apunta a la guía.
CREATE SEQUENCE IF NOT EXISTS goods_receipt_number_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE goods_receipts (
    id              BIGSERIAL PRIMARY KEY,
    receipt_number  VARCHAR(30)  NOT NULL UNIQUE,
    supplier        VARCHAR(150) NOT NULL,
    invoice_number  VARCHAR(50),
    observation     TEXT,
    user_id         BIGINT NOT NULL REFERENCES users(id),
    created_at      TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_goods_receipts_created ON goods_receipts(created_at);

ALTER TABLE inventory_movements
    ADD COLUMN goods_receipt_id BIGINT REFERENCES goods_receipts(id);

CREATE INDEX idx_movements_goods_receipt ON inventory_movements(goods_receipt_id);

-- Motivo obligatorio para las salidas manuales nuevas. Las salidas antiguas
-- quedan con NULL (no se inventa un motivo para datos históricos).
ALTER TABLE inventory_movements
    ADD COLUMN exit_reason VARCHAR(30)
        CHECK (exit_reason IS NULL OR exit_reason IN ('SHRINKAGE', 'LOSS', 'SUPPLIER_RETURN'));

-- Índice para el inventario valorizado (movimientos por producto y fecha)
CREATE INDEX idx_movements_product_date ON inventory_movements(product_id, created_at);
