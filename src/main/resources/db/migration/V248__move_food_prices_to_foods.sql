-- Giá và NCC của thực phẩm về lại bảng foods (Thắng chốt 07/12/2026, G94-559, NUT-27): đổi giá áp dụng ngay khi lưu, không
-- hẹn ngày hiệu lực; lịch sử đổi giá/NCC ghi ở audit_events (FOOD, PRICE_ADJUSTED, lý do ở cột reason). Chi phí các ngày đã
-- qua không đổi vì bản cân đối và phiếu nhập đã lưu giá lúc lập.
ALTER TABLE foods ADD COLUMN supplier_id BIGINT REFERENCES suppliers (id);
CREATE INDEX idx_foods_supplier ON foods (supplier_id) WHERE supplier_id IS NOT NULL;

-- Mức đang áp dụng hôm nay: mức có ngày hiệu lực gần nhất ≤ hôm nay; thực phẩm chỉ có mức tương lai lấy mức sớm nhất
-- (như cách đọc cũ: trước mức đầu tiên dùng mức đầu tiên). Mức hẹn sau mức đang áp dụng không còn chỗ lưu nên bỏ.
CREATE TEMP TABLE v248_prices AS
SELECT p.*,
       p.effective_from <= (now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date AS applied
FROM food_prices p;

UPDATE foods f
SET unit_price = c.price, supplier_id = c.supplier_id
FROM (SELECT DISTINCT ON (food_id) food_id, price, supplier_id
      FROM v248_prices
      ORDER BY food_id, applied DESC,
               CASE WHEN applied THEN effective_from END DESC,
               effective_from ASC, id ASC) c
WHERE f.id = c.food_id;

-- Lịch sử: mỗi mức đã áp dụng (từ mức thứ hai) so với mức liền trước, một dòng cho giá và một dòng cho NCC nếu đổi
WITH ordered AS (
    SELECT p.*,
           lag(p.price) OVER w AS prev_price,
           lag(p.supplier_id) OVER w AS prev_supplier,
           row_number() OVER w AS rn
    FROM v248_prices p
    WHERE p.applied
    WINDOW w AS (PARTITION BY p.food_id ORDER BY p.effective_from, p.id)
)
INSERT INTO audit_events (entity_type, entity_id, action, reason, changes, actor_id, at)
SELECT 'FOOD', o.food_id, 'PRICE_ADJUSTED',
       left('Hiệu lực từ ' || to_char(o.effective_from, 'DD/MM/YYYY')
            || CASE WHEN btrim(o.reason) = '' THEN '' ELSE '; lý do: ' || btrim(o.reason) END, 500),
       jsonb_build_object('field', x.field, 'oldValue', x.old_value, 'newValue', x.new_value),
       o.created_by, o.created_at
FROM ordered o
CROSS JOIN LATERAL (
    SELECT 'Đơn giá' AS field, trim_scale(o.prev_price)::text AS old_value, trim_scale(o.price)::text AS new_value
    WHERE o.price <> o.prev_price
    UNION ALL
    SELECT 'Nhà cung cấp',
           (SELECT s.name FROM suppliers s WHERE s.id = o.prev_supplier),
           (SELECT s.name FROM suppliers s WHERE s.id = o.supplier_id)
    WHERE o.supplier_id IS DISTINCT FROM o.prev_supplier
) x
WHERE o.rn > 1
ORDER BY o.created_at, o.id;

DROP TABLE v248_prices;
DROP TABLE food_prices;
