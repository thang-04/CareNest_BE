-- Cờ "nhóm tuổi tham gia soạn thực đơn" là quan hệ 1–1 với age_groups nên chuyển thành cột của age_groups.
-- Nhóm chưa có dòng cài đặt được coi là đang áp dụng (giữ đúng mặc định cũ).
ALTER TABLE age_groups ADD COLUMN nutrition_enabled BOOLEAN NOT NULL DEFAULT TRUE;

UPDATE age_groups ag
SET nutrition_enabled = s.enabled
FROM nutrition_group_settings s
WHERE s.age_group_id = ag.id;

DROP TABLE nutrition_group_settings;
