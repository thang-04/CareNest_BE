-- NUT-29, NUT-30: phiếu trả NCC và phiếu xuất hủy cùng là phiếu xuất kho khô (cùng khuôn: mã, ngày, lý do, các bút toán
-- trừ lô) ⇒ một bảng stock_disposals phân loại bằng kind; chỉ phiếu trả NCC có nhà cung cấp. Phiếu nhập vẫn ở
-- stock_receipts. Bút toán xuất trỏ tới phiếu qua disposal_id thay cho return_id/write_off_id.
CREATE TABLE stock_disposals (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code          VARCHAR(40)  NOT NULL,
    campus_id     BIGINT       NOT NULL REFERENCES campuses (id),
    kind          VARCHAR(20)  NOT NULL,
    supplier_id   BIGINT REFERENCES suppliers (id),
    disposal_date DATE         NOT NULL,
    reason        VARCHAR(500) NOT NULL,
    created_by    BIGINT REFERENCES user_accounts (id),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    legacy_return_id    BIGINT,
    legacy_write_off_id BIGINT,
    CONSTRAINT uk_stock_disposals_code UNIQUE (code),
    CONSTRAINT ck_stock_disposals_kind CHECK (kind IN ('SUPPLIER_RETURN', 'WRITE_OFF')),
    CONSTRAINT ck_stock_disposals_supplier CHECK ((kind = 'SUPPLIER_RETURN') = (supplier_id IS NOT NULL))
);
CREATE INDEX idx_stock_disposals_campus_date ON stock_disposals (campus_id, disposal_date);

INSERT INTO stock_disposals (code, campus_id, kind, supplier_id, disposal_date, reason, created_by, created_at,
                             legacy_return_id)
SELECT code, campus_id, 'SUPPLIER_RETURN', supplier_id, return_date, reason, created_by, created_at, id
FROM supplier_returns
ORDER BY id;

INSERT INTO stock_disposals (code, campus_id, kind, disposal_date, reason, created_by, created_at, legacy_write_off_id)
SELECT code, campus_id, 'WRITE_OFF', write_off_date, reason, created_by, created_at, id
FROM stock_write_offs
ORDER BY id;

ALTER TABLE stock_movements ADD COLUMN disposal_id BIGINT REFERENCES stock_disposals (id);
UPDATE stock_movements m SET disposal_id = d.id FROM stock_disposals d WHERE d.legacy_return_id = m.return_id;
UPDATE stock_movements m SET disposal_id = d.id FROM stock_disposals d WHERE d.legacy_write_off_id = m.write_off_id;

ALTER TABLE stock_movements
    DROP CONSTRAINT ck_stock_movements_return,
    DROP CONSTRAINT ck_stock_movements_write_off;
DROP INDEX idx_stock_movements_return;
DROP INDEX idx_stock_movements_write_off;
ALTER TABLE stock_movements
    DROP COLUMN return_id,
    DROP COLUMN write_off_id;
ALTER TABLE stock_movements
    ADD CONSTRAINT ck_stock_movements_disposal CHECK (
        (disposal_id IS NOT NULL) = (movement_type IN ('SUPPLIER_RETURN', 'WRITE_OFF')));
CREATE INDEX idx_stock_movements_disposal ON stock_movements (disposal_id) WHERE disposal_id IS NOT NULL;

ALTER TABLE stock_disposals
    DROP COLUMN legacy_return_id,
    DROP COLUMN legacy_write_off_id;
DROP TABLE supplier_returns;
DROP TABLE stock_write_offs;
