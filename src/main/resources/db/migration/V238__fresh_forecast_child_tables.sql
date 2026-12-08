-- NUT-07, NUT-12: bản dự trù có nhiều dòng sĩ số theo nhóm tuổi và nhiều dòng hàng khô đặt cho kỳ (quan hệ 1–N)
-- ⇒ trả lại bảng con thay cho hai mảng JSON fresh_forecasts.counts (V83) và fresh_forecasts.dry_order (V156).
-- sort_order giữ thứ tự hiển thị như mảng cũ; khóa (bản dự trù, nhóm tuổi/thực phẩm) hoãn kiểm tới cuối giao dịch
-- vì khi cập nhật danh sách, các dòng được ghi lại theo vị trí.
CREATE TABLE fresh_forecast_counts (
    forecast_id    BIGINT  NOT NULL REFERENCES fresh_forecasts (id) ON DELETE CASCADE,
    sort_order     INTEGER NOT NULL,
    age_group_id   BIGINT  NOT NULL REFERENCES age_groups (id),
    enrolled_count INTEGER NOT NULL,
    expected_count INTEGER NOT NULL,
    CONSTRAINT fresh_forecast_counts_pkey PRIMARY KEY (forecast_id, sort_order),
    CONSTRAINT uk_fresh_forecast_counts_age_group UNIQUE (forecast_id, age_group_id) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT ck_fresh_forecast_counts_non_negative CHECK (enrolled_count >= 0 AND expected_count >= 0)
);

CREATE TABLE fresh_forecast_dry_orders (
    forecast_id BIGINT        NOT NULL REFERENCES fresh_forecasts (id) ON DELETE CASCADE,
    sort_order  INTEGER       NOT NULL,
    food_id     BIGINT        NOT NULL REFERENCES foods (id),
    quantity    NUMERIC(14, 2) NOT NULL,
    CONSTRAINT fresh_forecast_dry_orders_pkey PRIMARY KEY (forecast_id, sort_order),
    CONSTRAINT uk_fresh_forecast_dry_orders_food UNIQUE (forecast_id, food_id) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT ck_fresh_forecast_dry_orders_quantity CHECK (quantity > 0)
);
CREATE INDEX idx_fresh_forecast_dry_orders_food ON fresh_forecast_dry_orders (food_id);

-- Mảng JSON cũ không có khóa ngoại: nhóm tuổi/thực phẩm có thể đã bị xóa sau khi lập bản dự trù (vd. seed dev dọn
-- nhóm tuổi không còn tham chiếu). Chỉ chuyển dòng còn đối tượng tồn tại, mỗi đối tượng một dòng (giữ dòng đầu),
-- rồi đánh lại sort_order liên tục theo thứ tự cũ.
INSERT INTO fresh_forecast_counts (forecast_id, sort_order, age_group_id, enrolled_count, expected_count)
SELECT forecast_id, row_number() OVER (PARTITION BY forecast_id ORDER BY ord) - 1, age_group_id, enrolled_count, expected_count
FROM (
    SELECT DISTINCT ON (f.id, ag.id) f.id AS forecast_id, c.ord, ag.id AS age_group_id,
           greatest(coalesce((c.item ->> 'enrolledCount')::INTEGER, 0), 0) AS enrolled_count,
           greatest(coalesce((c.item ->> 'expectedCount')::INTEGER, 0), 0) AS expected_count
    FROM fresh_forecasts f
    CROSS JOIN LATERAL jsonb_array_elements(coalesce(f.counts, '[]'::jsonb)) WITH ORDINALITY AS c (item, ord)
    JOIN age_groups ag ON ag.id = (c.item ->> 'ageGroupId')::BIGINT
    ORDER BY f.id, ag.id, c.ord
) counts;

INSERT INTO fresh_forecast_dry_orders (forecast_id, sort_order, food_id, quantity)
SELECT forecast_id, row_number() OVER (PARTITION BY forecast_id ORDER BY ord) - 1, food_id, quantity
FROM (
    SELECT DISTINCT ON (f.id, fd.id) f.id AS forecast_id, d.ord, fd.id AS food_id,
           (d.item ->> 'quantity')::NUMERIC(14, 2) AS quantity
    FROM fresh_forecasts f
    CROSS JOIN LATERAL jsonb_array_elements(coalesce(f.dry_order, '[]'::jsonb)) WITH ORDINALITY AS d (item, ord)
    JOIN foods fd ON fd.id = (d.item ->> 'foodId')::BIGINT
    WHERE (d.item ->> 'quantity')::NUMERIC(14, 2) > 0
    ORDER BY f.id, fd.id, d.ord
) dry_orders;

ALTER TABLE fresh_forecasts DROP COLUMN counts;
ALTER TABLE fresh_forecasts DROP COLUMN dry_order;
