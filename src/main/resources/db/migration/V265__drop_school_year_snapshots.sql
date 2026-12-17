-- Bỏ ba bảng chụp năm học (V20). Năm đã kết thúc đọc thẳng từ school_year_*_members.
-- Bản chụp là bản đúng của năm đã đóng, nên chép lại vào members trước khi xóa.

-- 1. Nhóm tuổi: thêm mã và thứ tự hiển thị theo năm. Năm còn mở để trống được (đọc từ age_groups); đóng năm thì chốt.
ALTER TABLE school_year_age_group_members
    ADD COLUMN code VARCHAR(20),
    ADD COLUMN sort_order SMALLINT;

UPDATE school_year_age_group_members m
SET code = g.code, sort_order = g.sort_order
FROM age_groups g
WHERE g.id = m.age_group_id;

UPDATE school_year_age_group_members m
SET code = s.code, name = s.name, short_name = s.short_name, sort_order = s.sort_order,
    age_from_months = s.age_from_months, age_to_months = s.age_to_months,
    meal_sessions = s.meal_sessions, max_class_size = s.max_class_size, nutrition_note = s.nutrition_note
FROM school_year_age_groups s
WHERE s.school_year_id = m.school_year_id AND s.age_group_id = m.age_group_id;

INSERT INTO school_year_age_group_members (school_year_id, age_group_id, code, name, short_name, sort_order,
        age_from_months, age_to_months, meal_sessions, max_class_size, nutrition_note)
SELECT s.school_year_id, s.age_group_id, s.code, s.name, s.short_name, s.sort_order,
       s.age_from_months, s.age_to_months, s.meal_sessions, s.max_class_size, s.nutrition_note
FROM school_year_age_groups s
WHERE NOT EXISTS (SELECT 1 FROM school_year_age_group_members m
                  WHERE m.school_year_id = s.school_year_id AND m.age_group_id = s.age_group_id);

-- 2. Điểm trường của năm đã đóng: lấy lại theo bản chụp (gồm điểm trường chính)
INSERT INTO school_year_campus_members (school_year_id, campus_id, code, name, short_name, address, phone, status, is_main)
SELECT s.school_year_id, s.campus_id, s.code, s.name, s.short_name, s.address, s.phone, s.status, FALSE
FROM school_year_campuses s
WHERE NOT EXISTS (SELECT 1 FROM school_year_campus_members m
                  WHERE m.school_year_id = s.school_year_id AND m.campus_id = s.campus_id);

-- Bỏ cờ chính trước, rồi đặt lại theo bản chụp (chỉ mục uk_year_campus_main cho mỗi năm một điểm chính)
UPDATE school_year_campus_members m
SET is_main = FALSE
WHERE m.is_main
  AND EXISTS (SELECT 1 FROM school_year_campuses s WHERE s.school_year_id = m.school_year_id);

UPDATE school_year_campus_members m
SET code = s.code, name = s.name, short_name = s.short_name, address = s.address, phone = s.phone,
    status = s.status, is_main = s.is_main
FROM school_year_campuses s
WHERE s.school_year_id = m.school_year_id AND s.campus_id = m.campus_id;

-- 3. Phòng của năm đã đóng
INSERT INTO school_year_room_members (school_year_id, room_id, campus_id, code, name, room_type, capacity,
        manager_user_id, status, note)
SELECT s.school_year_id, s.room_id, s.campus_id, s.code, s.name, s.room_type, s.capacity,
       s.manager_user_id, s.status, s.note
FROM school_year_rooms s
WHERE NOT EXISTS (SELECT 1 FROM school_year_room_members m
                  WHERE m.school_year_id = s.school_year_id AND m.room_id = s.room_id);

UPDATE school_year_room_members m
SET campus_id = s.campus_id, code = s.code, name = s.name, room_type = s.room_type, capacity = s.capacity,
    manager_user_id = s.manager_user_id, status = s.status, note = s.note
FROM school_year_rooms s
WHERE s.school_year_id = m.school_year_id AND s.room_id = m.room_id;

DROP TABLE school_year_rooms;
DROP TABLE school_year_campuses;
DROP TABLE school_year_age_groups;
