-- Bộ dữ liệu dev (profile "dev"): hợp đồng nhà cung cấp, nhà cung cấp theo thực phẩm (NUT-27), nhà cung cấp theo dòng
-- kiểm nhận hàng tươi (NUT-12), lịch sử thực phẩm. Chạy sau R__dev_03_kitchen.sql (cần các lần kiểm nhận đã seed).
-- Idempotent: chỉ điền chỗ còn trống / chỉ thêm khi chưa có theo khóa tự nhiên.

-- 1. Hợp đồng hiện hành của từng nhà cung cấp (năm học 2026-2027). Ngọc Lâm sắp hết hạn để màn hình có ca cần gia hạn.
UPDATE suppliers s
SET contract_no = v.contract_no, contract_start = v.contract_start, contract_end = v.contract_end,
    updated_at = TIMESTAMPTZ '2026-08-28 09:00+07'
FROM (VALUES
    ('Hộ kinh doanh Thực phẩm sạch Hùng Liên', 'HĐ-01/2026-HL', DATE '2026-09-01', DATE '2027-08-31'),
    ('Hộ kinh doanh Thủy sản Minh Thu',        'HĐ-02/2026-MT', DATE '2026-09-01', DATE '2027-08-31'),
    ('Hợp tác xã Rau an toàn Đường An',        'HĐ-03/2026-ĐA', DATE '2026-09-01', DATE '2027-08-31'),
    ('Công ty TNHH Lương thực Bình Giang',     'HĐ-04/2026-BG', DATE '2026-09-01', DATE '2027-08-31'),
    ('Đại lý Sữa và Trứng Hạnh Phúc',          'HĐ-05/2026-HP', DATE '2026-09-01', DATE '2027-06-30'),
    ('Hộ kinh doanh Hoa quả Ngọc Lâm',         'HĐ-06/2026-NL', DATE '2026-09-01', DATE '2026-12-31')
) AS v (name, contract_no, contract_start, contract_end)
WHERE s.name = v.name AND s.contract_no IS NULL;

-- 2. Nhà cung cấp theo thực phẩm: mỗi thực phẩm có một nhà cung cấp (giữ giá ban đầu).
-- Hàng khô → Bình Giang (khớp các phiếu nhập kho khô); hàng tươi chia theo nhóm.
CREATE TEMP TABLE k14_food_supplier AS
SELECT f.id AS food_id, f.food_group, f.unit_price,
       CASE
           WHEN f.storage = 'DRY' THEN 'Công ty TNHH Lương thực Bình Giang'
           WHEN f.food_group = 'EGG_DAIRY' THEN 'Đại lý Sữa và Trứng Hạnh Phúc'
           WHEN f.food_group = 'FRUIT' THEN 'Hộ kinh doanh Hoa quả Ngọc Lâm'
           WHEN f.food_group = 'SEAFOOD' THEN 'Hộ kinh doanh Thủy sản Minh Thu'
           WHEN f.food_group = 'VEGETABLE' THEN 'Hợp tác xã Rau an toàn Đường An'
           WHEN f.food_group = 'GRAIN' AND f.code NOT IN ('VDD1020', 'VDD1013') THEN 'Hợp tác xã Rau an toàn Đường An'
           ELSE 'Hộ kinh doanh Thực phẩm sạch Hùng Liên'
       END AS supplier_name
FROM foods f
WHERE f.code LIKE 'VDD%';

CREATE TEMP TABLE k14_vp AS
SELECT (SELECT a.user_id FROM staff_assignments a JOIN campuses c ON c.id = a.campus_id
        WHERE a.staff_role = 'VICE_PRINCIPAL' AND c.is_main AND (a.valid_to IS NULL OR a.valid_to >= CURRENT_DATE)
        ORDER BY a.id LIMIT 1) AS user_id;

-- Giá và NCC nằm trên foods (V248); mỗi lần đổi ghi một dòng lịch sử thực phẩm PRICE_ADJUSTED kèm lý do
INSERT INTO audit_events (entity_type, entity_id, actor_id, at, action, reason, changes)
SELECT 'FOOD', m.food_id, (SELECT user_id FROM k14_vp), TIMESTAMPTZ '2026-08-28 09:00+07', 'PRICE_ADJUSTED',
       'Hợp đồng ' || s.contract_no, jsonb_build_object('field', 'Nhà cung cấp', 'oldValue', NULL, 'newValue', s.name)
FROM k14_food_supplier m
JOIN foods f ON f.id = m.food_id AND f.supplier_id IS NULL
JOIN suppliers s ON s.name = m.supplier_name AND s.contract_no IS NOT NULL;

UPDATE foods f
SET supplier_id = s.id
FROM k14_food_supplier m
JOIN suppliers s ON s.name = m.supplier_name AND s.contract_no IS NOT NULL
WHERE f.id = m.food_id AND f.supplier_id IS NULL;

-- 3. Điều chỉnh giá giữa kỳ cho thịt, thủy sản, trứng sữa (+3..8%, làm tròn 500 đồng) để lịch sử giá có nhiều mức
CREATE TEMP TABLE k14_price_adjust AS
SELECT m.food_id, m.unit_price AS old_price,
       round(m.unit_price * (1 + (3 + abs(hashtext('fp:' || m.food_id)) % 6) / 100.0) / 500) * 500 AS new_price
FROM k14_food_supplier m
WHERE m.food_group IN ('MEAT', 'SEAFOOD', 'EGG_DAIRY')
  AND NOT EXISTS (SELECT 1 FROM audit_events h
                  WHERE h.entity_type = 'FOOD' AND h.entity_id = m.food_id AND h.action = 'PRICE_ADJUSTED'
                    AND h.changes ->> 'field' = 'Đơn giá');

INSERT INTO audit_events (entity_type, entity_id, actor_id, at, action, reason, changes)
SELECT 'FOOD', a.food_id, (SELECT user_id FROM k14_vp), TIMESTAMPTZ '2026-10-12 10:00+07', 'PRICE_ADJUSTED',
       'Điều chỉnh giá quý IV theo thông báo của nhà cung cấp',
       jsonb_build_object('field', 'Đơn giá', 'oldValue', trim_scale(a.old_price)::text,
                          'newValue', trim_scale(a.new_price)::text)
FROM k14_price_adjust a
WHERE a.new_price <> a.old_price;

UPDATE foods f SET unit_price = a.new_price FROM k14_price_adjust a WHERE f.id = a.food_id;

-- 4. Dòng kiểm nhận hàng tươi ghi nhà cung cấp theo thực phẩm (chỉ điền dòng còn trống)
UPDATE fresh_check_lines l
SET supplier_id = f.supplier_id
FROM foods f
WHERE f.id = l.food_id AND l.supplier_id IS NULL AND f.supplier_id IS NOT NULL;

-- 5. Lịch sử thực phẩm: mỗi thực phẩm có dòng tạo ban đầu
INSERT INTO audit_events (entity_type, entity_id, actor_id, at, action)
SELECT 'FOOD', f.id,
       (SELECT a.user_id FROM staff_assignments a JOIN campuses c ON c.id = a.campus_id
        WHERE a.staff_role = 'VICE_PRINCIPAL' AND c.is_main AND (a.valid_to IS NULL OR a.valid_to >= CURRENT_DATE)
        ORDER BY a.id LIMIT 1),
       TIMESTAMPTZ '2026-08-20 14:00+07', 'CREATED'
FROM foods f
WHERE f.code LIKE 'VDD%'
  AND NOT EXISTS (SELECT 1 FROM audit_events h
                  WHERE h.entity_type = 'FOOD' AND h.entity_id = f.id AND h.action = 'CREATED');

DROP TABLE k14_food_supplier;
DROP TABLE k14_price_adjust;
DROP TABLE k14_vp;
