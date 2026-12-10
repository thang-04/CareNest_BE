ALTER TABLE fresh_forecasts
    ADD COLUMN status           varchar(20) NOT NULL DEFAULT 'CONFIRMED' CHECK (status IN ('DRAFT', 'CONFIRMED')),
    ADD COLUMN confirmed_at     timestamptz,
    ADD COLUMN confirmed_by     bigint,
    ADD COLUMN dry_order_edited boolean     NOT NULL DEFAULT true;

UPDATE fresh_forecasts SET confirmed_at = created_at, confirmed_by = created_by;

-- Bản cũ bị bản mới hơn của cùng điểm trường phủ trọn kỳ và chưa được kiểm nhận/nhập kho tham chiếu thì bỏ
DELETE FROM fresh_forecasts f
WHERE EXISTS (SELECT 1 FROM fresh_forecasts g
              WHERE g.campus_id = f.campus_id AND g.id <> f.id
                AND (g.created_at, g.id) > (f.created_at, f.id)
                AND g.period_from <= f.period_from AND g.period_to >= f.period_to)
  AND NOT EXISTS (SELECT 1 FROM fresh_checks c WHERE c.forecast_id = f.id)
  AND NOT EXISTS (SELECT 1 FROM stock_receipts r WHERE r.forecast_id = f.id);

ALTER TABLE fresh_forecasts ALTER COLUMN status SET DEFAULT 'DRAFT';
