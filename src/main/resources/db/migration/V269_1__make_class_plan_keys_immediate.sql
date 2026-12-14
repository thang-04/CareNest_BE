-- V264 cập nhật rồi đổi cấu trúc edu_day_plans trong cùng giao dịch; khóa ghép kiểm lúc commit làm
-- PostgreSQL báo "pending trigger events" khi DB có dữ liệu. Chuyển sang kiểm ngay (V264 sẽ bỏ các khóa này).
ALTER TABLE edu_day_plans ALTER CONSTRAINT fk_edu_day_plans_theme_plan NOT DEFERRABLE;
ALTER TABLE edu_day_plans ALTER CONSTRAINT fk_edu_day_plans_week_plan NOT DEFERRABLE;
ALTER TABLE edu_day_plans ALTER CONSTRAINT fk_edu_day_plans_dossier NOT DEFERRABLE;
ALTER TABLE edu_week_plans ALTER CONSTRAINT fk_edu_week_plans_theme_plan NOT DEFERRABLE;
