-- Bỏ chức năng bộ thực đơn mẫu 4 tuần: PHT soạn thực đơn tuần trực tiếp trên lưới kế hoạch tuần, không lưu bộ mẫu riêng.
-- Thực đơn tuần đã soạn từ bộ mẫu vẫn giữ nguyên vì món đã chép sang meal_plan_items.
DROP TABLE menu_template_items;
DROP TABLE menu_template_sets;
