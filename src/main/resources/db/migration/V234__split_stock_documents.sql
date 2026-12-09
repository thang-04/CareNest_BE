-- NUT-11, NUT-29, NUT-30: mỗi bảng một loại chứng từ kho. Tách stock_documents (V227) thành phiếu nhập stock_receipts,
-- phiếu trả NCC supplier_returns và phiếu xuất hủy stock_write_offs; bỏ cột doc_type. Bút toán xuất trỏ tới đúng loại
-- phiếu qua return_id hoặc write_off_id thay cho disposal_id.
CREATE TABLE supplier_returns (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code          VARCHAR(40)  NOT NULL,
    campus_id     BIGINT       NOT NULL REFERENCES campuses (id),
    supplier_id   BIGINT       NOT NULL REFERENCES suppliers (id),
    return_date   DATE         NOT NULL,
    reason        VARCHAR(500) NOT NULL,
    created_by    BIGINT REFERENCES user_accounts (id),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    legacy_id     BIGINT,
    CONSTRAINT uk_supplier_returns_code UNIQUE (code)
);
CREATE INDEX idx_supplier_returns_campus_date ON supplier_returns (campus_id, return_date);

CREATE TABLE stock_write_offs (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code           VARCHAR(40)  NOT NULL,
    campus_id      BIGINT       NOT NULL REFERENCES campuses (id),
    write_off_date DATE         NOT NULL,
    reason         VARCHAR(500) NOT NULL,
    created_by     BIGINT REFERENCES user_accounts (id),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    legacy_id      BIGINT,
    CONSTRAINT uk_stock_write_offs_code UNIQUE (code)
);
CREATE INDEX idx_stock_write_offs_campus_date ON stock_write_offs (campus_id, write_off_date);

INSERT INTO supplier_returns (code, campus_id, supplier_id, return_date, reason, created_by, created_at, legacy_id)
SELECT code, campus_id, supplier_id, doc_date, reason, created_by, created_at, id
FROM stock_documents
WHERE doc_type = 'SUPPLIER_RETURN'
ORDER BY id;

INSERT INTO stock_write_offs (code, campus_id, write_off_date, reason, created_by, created_at, legacy_id)
SELECT code, campus_id, doc_date, reason, created_by, created_at, id
FROM stock_documents
WHERE doc_type = 'WRITE_OFF'
ORDER BY id;

-- Bút toán xuất: chuyển disposal_id sang khóa của đúng loại phiếu
ALTER TABLE stock_movements
    ADD COLUMN return_id    BIGINT REFERENCES supplier_returns (id),
    ADD COLUMN write_off_id BIGINT REFERENCES stock_write_offs (id);
UPDATE stock_movements m SET return_id = r.id FROM supplier_returns r WHERE r.legacy_id = m.disposal_id;
UPDATE stock_movements m SET write_off_id = w.id FROM stock_write_offs w WHERE w.legacy_id = m.disposal_id;
ALTER TABLE stock_movements DROP CONSTRAINT ck_stock_movements_disposal;
DROP INDEX idx_stock_movements_disposal;
ALTER TABLE stock_movements DROP CONSTRAINT fk_stock_movements_disposal;
ALTER TABLE stock_movements DROP COLUMN disposal_id;
ALTER TABLE stock_movements
    ADD CONSTRAINT ck_stock_movements_return CHECK ((return_id IS NOT NULL) = (movement_type = 'SUPPLIER_RETURN')),
    ADD CONSTRAINT ck_stock_movements_write_off CHECK ((write_off_id IS NOT NULL) = (movement_type = 'WRITE_OFF'));
CREATE INDEX idx_stock_movements_return ON stock_movements (return_id) WHERE return_id IS NOT NULL;
CREATE INDEX idx_stock_movements_write_off ON stock_movements (write_off_id) WHERE write_off_id IS NOT NULL;

ALTER TABLE supplier_returns DROP COLUMN legacy_id;
ALTER TABLE stock_write_offs DROP COLUMN legacy_id;

-- Phần còn lại của stock_documents là phiếu nhập: trả về bảng stock_receipts như trước V227
DELETE FROM stock_documents WHERE doc_type <> 'RECEIPT';
ALTER TABLE stock_documents
    DROP CONSTRAINT ck_stock_documents_type,
    DROP CONSTRAINT ck_stock_documents_supplier,
    DROP CONSTRAINT ck_stock_documents_disposal,
    DROP CONSTRAINT uk_stock_documents_code;
ALTER TABLE stock_documents
    DROP COLUMN doc_type,
    DROP COLUMN code,
    DROP COLUMN reason,
    ALTER COLUMN supplier_id SET NOT NULL;
ALTER TABLE stock_documents RENAME COLUMN doc_date TO received_date;
ALTER TABLE stock_documents RENAME CONSTRAINT ck_stock_documents_status TO ck_stock_receipts_status;
ALTER INDEX idx_stock_documents_campus_date RENAME TO idx_stock_receipts_campus_date;
ALTER INDEX idx_stock_documents_forecast RENAME TO idx_stock_receipts_forecast;
ALTER TABLE stock_documents RENAME TO stock_receipts;
