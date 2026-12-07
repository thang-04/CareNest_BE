-- NUT-29 đã bỏ: kho khô không lập phiếu trả nhà cung cấp, hàng xuất khỏi kho đều qua phiếu xuất hủy kèm lý do (NUT-30).
-- Phiếu trả NCC đã có chuyển thành phiếu xuất hủy (giữ mã, ngày, người lập; lý do ghi rõ đã trả NCC nào) để sổ kho
-- vẫn khớp tồn; bút toán SUPPLIER_RETURN đổi thành WRITE_OFF trỏ tới phiếu mới.
ALTER TABLE stock_write_offs ADD COLUMN legacy_return_id BIGINT;

INSERT INTO stock_write_offs (code, campus_id, write_off_date, reason, created_by, created_at, legacy_return_id)
SELECT r.code,
       r.campus_id,
       r.return_date,
       left('Trả NCC ' || s.name || ': ' || r.reason, 500),
       r.created_by,
       r.created_at,
       r.id
FROM supplier_returns r
JOIN suppliers s ON s.id = r.supplier_id
ORDER BY r.id;

ALTER TABLE stock_movements
    DROP CONSTRAINT ck_stock_movements_return,
    DROP CONSTRAINT ck_stock_movements_write_off,
    DROP CONSTRAINT ck_stock_movements_type;

UPDATE stock_movements m
SET write_off_id  = w.id,
    movement_type = 'WRITE_OFF'
FROM stock_write_offs w
WHERE w.legacy_return_id = m.return_id;

DROP INDEX idx_stock_movements_return;
ALTER TABLE stock_movements DROP COLUMN return_id;
ALTER TABLE stock_movements
    ADD CONSTRAINT ck_stock_movements_type CHECK (
        movement_type IN ('RECEIPT', 'DEDUCT', 'ADJUST', 'SHORTFALL_DEDUCT', 'RECEIPT_CANCEL', 'WRITE_OFF')),
    ADD CONSTRAINT ck_stock_movements_write_off CHECK ((write_off_id IS NOT NULL) = (movement_type = 'WRITE_OFF'));

ALTER TABLE stock_write_offs DROP COLUMN legacy_return_id;
DROP TABLE supplier_returns;
