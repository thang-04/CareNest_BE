-- SCH-01: nhà trẻ (dưới 36 tháng) ăn 3 bữa, mẫu giáo ăn trưa và chiều. Chỉ sửa số bữa của năm đang hoạt động và
-- sắp diễn ra; tên, độ tuổi giữ nguyên, năm đã đóng giữ lịch sử.
UPDATE school_year_age_group_members m
SET meal_sessions = CASE WHEN COALESCE(m.age_from_months, g.age_from_months) < 36
        THEN 'MORNING,LUNCH,AFTERNOON' ELSE 'LUNCH,AFTERNOON' END
FROM age_groups g, school_years y
WHERE m.age_group_id = g.id
  AND m.school_year_id = y.id
  AND g.standard_group
  AND y.status IN ('ACTIVE', 'PLANNED');

UPDATE age_groups
SET meal_sessions = CASE WHEN age_from_months < 36 THEN 'MORNING,LUNCH,AFTERNOON' ELSE 'LUNCH,AFTERNOON' END,
    updated_at = now()
WHERE standard_group;
