-- Ngày của thực đơn tuần không còn bảng riêng: ngày ghép từ meal_plan_items theo menu_date, ngày không có món = ngày
-- nghỉ (lịch nghỉ của trường hoặc người lập thực đơn chọn nghỉ thêm). Bỏ ghi chú theo ngày.

-- Ngày đã đánh dấu nghỉ thì không còn món (dữ liệu cũ có thể còn sót)
DELETE FROM meal_plan_items i
USING meal_plan_days d
WHERE d.week_id = i.week_id AND d.menu_date = i.menu_date AND d.off;

DROP TABLE meal_plan_days;
