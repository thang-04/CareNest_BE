-- Lượng hàng khô đặt cho kỳ là cùng loại đối tượng "dòng dự trù" (bản dự trù, thực phẩm, số lượng) nên lưu chung
-- fresh_forecast_lines: dòng có menu_date = lượng hàng tươi của một ngày, dòng menu_date IS NULL = hàng khô đặt cho cả kỳ.

ALTER TABLE fresh_forecast_lines ALTER COLUMN menu_date DROP NOT NULL;

-- Mỗi thực phẩm chỉ một dòng hàng khô trong một bản dự trù (UNIQUE cũ không chặn vì NULL khác nhau)
CREATE UNIQUE INDEX uk_fresh_forecast_lines_dry
    ON fresh_forecast_lines (forecast_id, food_id) WHERE menu_date IS NULL;

ALTER TABLE fresh_forecast_lines DROP CONSTRAINT ck_fresh_forecast_lines_qty;
ALTER TABLE fresh_forecast_lines ADD CONSTRAINT ck_fresh_forecast_lines_qty
    CHECK (quantity >= 0 AND (menu_date IS NOT NULL OR quantity > 0));

-- Giữ thứ tự hiển thị cũ: id tăng theo sort_order
INSERT INTO fresh_forecast_lines (forecast_id, menu_date, food_id, quantity)
SELECT forecast_id, NULL, food_id, quantity
FROM fresh_forecast_dry_orders
ORDER BY forecast_id, sort_order;

DROP TABLE fresh_forecast_dry_orders;
