-- FEAT-185 B2 + EDU-98 (Tiền chốt 09/12/2026): gói học kỳ 1–n kế hoạch chủ đề 1–n kế hoạch tuần → giáo án ngày.
-- Hồ sơ chủ đề (kế hoạch giáo dục ngày) chỉ tạo khi gói học kỳ chứa kế hoạch chủ đề đó được ban hành.

-- 1. Kế hoạch chủ đề thuộc gói học kỳ của ngày bắt đầu chủ đề (EDU-118; cùng cách xếp với EduSemesters:
--    lịch lớp trước, không có thì kế hoạch tổ; ngoài năm học = không gói; nghỉ giữa kỳ tính vào kỳ sau).
ALTER TABLE edu_theme_plans
    ADD COLUMN semester_package_id BIGINT REFERENCES edu_semester_packages (id) ON DELETE SET NULL;
CREATE INDEX idx_edu_theme_plans_semester_package ON edu_theme_plans (semester_package_id);

-- Tính lại cột cho phạm vi (NULL = không lọc). Trigger gọi trong cùng giao dịch; không đổi version của hồ sơ.
CREATE FUNCTION edu_relink_semester_packages(p_classroom BIGINT, p_team_plan BIGINT, p_school_year BIGINT)
RETURNS VOID LANGUAGE sql AS $$
    WITH starts AS (
        SELECT tp.id, tp.classroom_id, tp.team_plan_id, sy.semester1_start AS s1, sy.semester1_end AS e1,
               sy.semester2_start AS s2, sy.semester2_end AS e2,
               COALESCE(
                   (SELECT (e ->> 'startDate')::date
                    FROM edu_branch_calendars b,
                         jsonb_array_elements(CASE WHEN jsonb_typeof(b.content -> 'themeSchedules') = 'array'
                                                   THEN b.content -> 'themeSchedules' ELSE '[]'::jsonb END) e
                    WHERE b.classroom_id = tp.classroom_id AND b.team_plan_id = tp.team_plan_id
                      AND e ->> 'themeId' = tp.theme_id::text
                      AND e ->> 'startDate' ~ '^\d{4}-\d{2}-\d{2}$'
                    LIMIT 1),
                   (SELECT t.start_date FROM edu_themes t WHERE t.id = tp.theme_id)) AS start
        FROM edu_theme_plans tp
        JOIN classrooms c ON c.id = tp.classroom_id
        JOIN school_years sy ON sy.id = c.school_year_id
        WHERE (p_classroom IS NULL OR tp.classroom_id = p_classroom)
          AND (p_team_plan IS NULL OR tp.team_plan_id = p_team_plan)
          AND (p_school_year IS NULL OR c.school_year_id = p_school_year)
    ), target AS (
        SELECT s.id,
               (SELECT p.id FROM edu_semester_packages p
                WHERE p.classroom_id = s.classroom_id AND p.team_plan_id = s.team_plan_id
                  AND p.semester_no = CASE
                      WHEN s.start IS NULL OR s.s1 IS NULL OR s.e1 IS NULL OR s.s2 IS NULL OR s.e2 IS NULL
                           OR s.start < s.s1 OR s.start > s.e2 THEN NULL
                      WHEN s.start > s.e1 THEN 2 ELSE 1 END) AS package_id
        FROM starts s
    )
    UPDATE edu_theme_plans tp SET semester_package_id = t.package_id
    FROM target t
    WHERE t.id = tp.id AND tp.semester_package_id IS DISTINCT FROM t.package_id;
$$;

CREATE FUNCTION edu_relink_semester_packages_trg() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF TG_TABLE_NAME = 'school_years' THEN
        PERFORM edu_relink_semester_packages(NULL, NULL, NEW.id);
    ELSIF TG_TABLE_NAME = 'edu_themes' THEN
        IF NEW.team_plan_id IS NOT NULL THEN
            PERFORM edu_relink_semester_packages(NULL, NEW.team_plan_id, NULL);
        END IF;
    ELSE
        PERFORM edu_relink_semester_packages(NEW.classroom_id, NEW.team_plan_id, NULL);
    END IF;
    RETURN NULL;
END $$;

-- Tạo kế hoạch chủ đề, tạo gói học kỳ, đổi lịch lớp, đổi ngày chủ đề của kế hoạch tổ, đổi ngày học kỳ
CREATE TRIGGER trg_edu_theme_plans_link AFTER INSERT ON edu_theme_plans
    FOR EACH ROW EXECUTE FUNCTION edu_relink_semester_packages_trg();
CREATE TRIGGER trg_edu_semester_packages_link AFTER INSERT ON edu_semester_packages
    FOR EACH ROW EXECUTE FUNCTION edu_relink_semester_packages_trg();
CREATE TRIGGER trg_edu_branch_calendars_link_ins AFTER INSERT ON edu_branch_calendars
    FOR EACH ROW EXECUTE FUNCTION edu_relink_semester_packages_trg();
CREATE TRIGGER trg_edu_branch_calendars_link_upd AFTER UPDATE OF content ON edu_branch_calendars
    FOR EACH ROW WHEN (OLD.content IS DISTINCT FROM NEW.content)
    EXECUTE FUNCTION edu_relink_semester_packages_trg();
CREATE TRIGGER trg_edu_themes_link AFTER UPDATE OF start_date ON edu_themes
    FOR EACH ROW WHEN (OLD.start_date IS DISTINCT FROM NEW.start_date)
    EXECUTE FUNCTION edu_relink_semester_packages_trg();
CREATE TRIGGER trg_school_years_link AFTER UPDATE ON school_years
    FOR EACH ROW WHEN (OLD.semester1_start IS DISTINCT FROM NEW.semester1_start
                       OR OLD.semester1_end IS DISTINCT FROM NEW.semester1_end
                       OR OLD.semester2_start IS DISTINCT FROM NEW.semester2_start
                       OR OLD.semester2_end IS DISTINCT FROM NEW.semester2_end)
    EXECUTE FUNCTION edu_relink_semester_packages_trg();

SELECT edu_relink_semester_packages(NULL, NULL, NULL);

-- 2. EDU-98 (09/12/2026): hồ sơ chủ đề có khi gói học kỳ chứa kế hoạch chủ đề đã ban hành.
--    Tạo bù cho gói đã ban hành; bỏ hồ sơ tạo sẵn chưa dùng (chưa ban hành lần nào, chưa có giáo án ngày).
INSERT INTO edu_day_dossiers (doc_key, classroom_id, team_plan_id, theme_id, created_by, last_author_id, updated_by)
SELECT 'ds_' || tp.classroom_id || '_' || tp.theme_id, tp.classroom_id, tp.team_plan_id, tp.theme_id,
       u.user_id, u.user_id, u.user_id
FROM edu_theme_plans tp
JOIN edu_semester_packages p ON p.id = tp.semester_package_id
CROSS JOIN LATERAL (SELECT COALESCE(
    (SELECT a.user_id FROM staff_assignments a
     WHERE a.classroom_id = tp.classroom_id AND a.staff_role = 'TEACHER' AND a.is_homeroom AND (a.valid_to IS NULL OR a.valid_to >= CURRENT_DATE)
     ORDER BY a.id LIMIT 1),
    tp.last_author_id, tp.created_by) AS user_id) u
WHERE EXISTS (SELECT 1 FROM edu_class_doc_releases r WHERE r.semester_package_id = p.id)
  AND NOT EXISTS (SELECT 1 FROM edu_day_dossiers d
                  WHERE d.classroom_id = tp.classroom_id AND d.team_plan_id = tp.team_plan_id
                    AND d.theme_id = tp.theme_id);

DELETE FROM edu_day_dossiers d
WHERE NOT EXISTS (SELECT 1 FROM edu_class_doc_releases r WHERE r.day_dossier_id = d.id)
  AND NOT EXISTS (SELECT 1 FROM edu_day_plans x
                  WHERE x.classroom_id = d.classroom_id AND x.team_plan_id = d.team_plan_id
                    AND x.theme_id = d.theme_id)
  AND NOT EXISTS (SELECT 1 FROM edu_theme_plans tp
                  JOIN edu_class_doc_releases r ON r.semester_package_id = tp.semester_package_id
                  WHERE tp.classroom_id = d.classroom_id AND tp.team_plan_id = d.team_plan_id
                    AND tp.theme_id = d.theme_id);

-- 3. Cha – con: hồ sơ chủ đề, kế hoạch tuần, giáo án ngày cần kế hoạch chủ đề; giáo án ngày cần kế hoạch tuần và hồ sơ.
--    Kiểm lúc commit (DEFERRABLE) để lưu/xóa cha và con trong cùng giao dịch không phụ thuộc thứ tự câu lệnh.
ALTER TABLE edu_day_dossiers ADD CONSTRAINT fk_edu_day_dossiers_theme_plan
    FOREIGN KEY (classroom_id, team_plan_id, theme_id) REFERENCES edu_theme_plans (classroom_id, team_plan_id, theme_id)
    DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE edu_week_plans ADD CONSTRAINT fk_edu_week_plans_theme_plan
    FOREIGN KEY (classroom_id, team_plan_id, theme_id) REFERENCES edu_theme_plans (classroom_id, team_plan_id, theme_id)
    DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE edu_day_plans ADD CONSTRAINT fk_edu_day_plans_theme_plan
    FOREIGN KEY (classroom_id, team_plan_id, theme_id) REFERENCES edu_theme_plans (classroom_id, team_plan_id, theme_id)
    DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE edu_day_plans ADD CONSTRAINT fk_edu_day_plans_week_plan
    FOREIGN KEY (classroom_id, team_plan_id, theme_id, week_start)
    REFERENCES edu_week_plans (classroom_id, team_plan_id, theme_id, week_start)
    DEFERRABLE INITIALLY DEFERRED;
-- Giáo án ngày thuộc hồ sơ chủ đề (Tiền 09/12/2026): hồ sơ tạo khi gói học kỳ ban hành, trước khi soạn ngày (EDU-118)
ALTER TABLE edu_day_plans ADD CONSTRAINT fk_edu_day_plans_dossier
    FOREIGN KEY (classroom_id, team_plan_id, theme_id)
    REFERENCES edu_day_dossiers (classroom_id, team_plan_id, theme_id)
    DEFERRABLE INITIALLY DEFERRED;
