-- NUT-11, NUT-29, NUT-30: phiếu nhập kho khô và phiếu xuất (trả NCC, xuất hủy) cùng là chứng từ kho của một điểm
-- trường ⇒ một bảng stock_documents phân loại bằng doc_type. Lô vẫn là dòng của chứng từ RECEIPT đã xác nhận;
-- phiếu xuất chỉ thêm, không sửa, nên ghi luôn trạng thái CONFIRMED. Bỏ bảng stock_disposals.
ALTER TABLE stock_receipts RENAME TO stock_documents;
ALTER TABLE stock_documents RENAME COLUMN received_date TO doc_date;
ALTER TABLE stock_documents RENAME CONSTRAINT ck_stock_receipts_status TO ck_stock_documents_status;
ALTER INDEX idx_stock_receipts_campus_date RENAME TO idx_stock_documents_campus_date;
ALTER INDEX idx_stock_receipts_forecast RENAME TO idx_stock_documents_forecast;
ALTER TABLE stock_documents
    ADD COLUMN doc_type           VARCHAR(20)  NOT NULL DEFAULT 'RECEIPT',
    ADD COLUMN code               VARCHAR(40),
    ADD COLUMN reason             VARCHAR(500),
    ADD COLUMN legacy_disposal_id BIGINT,
    ALTER COLUMN supplier_id DROP NOT NULL;

INSERT INTO stock_documents (doc_type, code, campus_id, supplier_id, doc_date, status, reason, created_by, created_at,
                             updated_at, legacy_disposal_id)
SELECT kind, code, campus_id, supplier_id, disposal_date, 'CONFIRMED', reason, created_by, created_at, created_at, id
FROM stock_disposals;

-- Bút toán xuất trỏ sang chứng từ mới (id phiếu xuất cũ trùng dải id phiếu nhập nên phải ánh xạ lại)
ALTER TABLE stock_movements DROP CONSTRAINT stock_movements_disposal_id_fkey;
UPDATE stock_movements m
SET disposal_id = d.id
FROM stock_documents d
WHERE d.legacy_disposal_id = m.disposal_id;
ALTER TABLE stock_movements
    ADD CONSTRAINT fk_stock_movements_disposal FOREIGN KEY (disposal_id) REFERENCES stock_documents (id);

ALTER TABLE stock_documents DROP COLUMN legacy_disposal_id;
ALTER TABLE stock_documents ALTER COLUMN doc_type DROP DEFAULT;
ALTER TABLE stock_documents
    ADD CONSTRAINT ck_stock_documents_type CHECK (doc_type IN ('RECEIPT', 'SUPPLIER_RETURN', 'WRITE_OFF')),
    -- Phiếu nhập và phiếu trả NCC có nhà cung cấp, phiếu xuất hủy thì không
    ADD CONSTRAINT ck_stock_documents_supplier CHECK ((doc_type = 'WRITE_OFF') = (supplier_id IS NULL)),
    -- Phiếu xuất có số phiếu và lý do; phiếu nhập không dùng hai cột này
    ADD CONSTRAINT ck_stock_documents_disposal CHECK (
        (doc_type = 'RECEIPT') = (code IS NULL) AND (doc_type = 'RECEIPT') = (reason IS NULL)),
    ADD CONSTRAINT uk_stock_documents_code UNIQUE (code);

DROP TABLE stock_disposals;
