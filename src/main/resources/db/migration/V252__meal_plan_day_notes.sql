-- Lý do ngày nghỉ thêm của thực đơn tuần (người lập thực đơn chọn nghỉ một ngày học): { "yyyy-MM-dd": "lý do" }.
-- Giữ trên meal_plans thay vì bảng ngày riêng (V246 đã bỏ meal_plan_days); ngày học lại thì xóa khóa của ngày đó.
ALTER TABLE meal_plans ADD COLUMN day_notes jsonb NOT NULL DEFAULT '{}'::jsonb;
