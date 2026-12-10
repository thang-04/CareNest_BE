-- SCH-01: mẫu giáo không có bữa phụ sáng. Dọn bữa phụ sáng đã ghi cho lớp mẫu giáo của năm đang hoạt động (ghi lúc
-- nhóm tuổi còn cấu hình sai). Ngày đã xác nhận suất hoặc đã ký phiếu bếp M2/M3 giữ nguyên.
CREATE TEMPORARY TABLE kindergarten_classes ON COMMIT DROP AS
SELECT c.id
FROM classrooms c
JOIN school_years y ON y.id = c.school_year_id AND y.status = 'ACTIVE'
JOIN school_year_age_group_members m ON m.school_year_id = y.id AND m.age_group_id = c.age_group_id
JOIN age_groups g ON g.id = m.age_group_id
WHERE COALESCE(m.age_from_months, g.age_from_months) >= 36;

CREATE TEMPORARY TABLE locked_meal_days ON COMMIT DROP AS
SELECT campus_id, date FROM meal_counts WHERE status = 'CONFIRMED'
UNION
SELECT campus_id, sheet_date FROM inspection_sheets WHERE tab IN ('PROCESS', 'SERVE') AND status = 'SIGNED';

DELETE FROM meal_count_lines l
USING meal_counts mc
WHERE l.meal_count_id = mc.id
  AND mc.session = 'MORNING'
  AND l.classroom_id IN (SELECT id FROM kindergarten_classes)
  AND NOT EXISTS (SELECT 1 FROM locked_meal_days d WHERE d.campus_id = mc.campus_id AND d.date = mc.date);

UPDATE attendance_records r
SET meals = array_to_string(array_remove(string_to_array(r.meals, ','), 'MORNING'), ','),
    updated_at = now()
WHERE r.classroom_id IN (SELECT id FROM kindergarten_classes)
  AND 'MORNING' = ANY (string_to_array(r.meals, ','))
  AND NOT EXISTS (SELECT 1 FROM locked_meal_days d WHERE d.campus_id = r.campus_id AND d.date = r.date);
