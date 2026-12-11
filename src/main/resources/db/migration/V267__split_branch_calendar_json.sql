-- Tách JSON lịch chủ đề nhánh của lớp (Tiền duyệt 10/12/2026): edu_branches (mẫu của kế hoạch + nhánh của lớp),
-- edu_branch_calendars (đầu hồ sơ, giữ nguyên) và edu_branch_week_notes (ghi chú theo chỉ số tuần trong nhánh).
-- Không còn lưu themeSchedules (luôn bằng edu_themes), names, notes (suy ra từ nhánh), schemaVersion, calendarRevision.

-- 1. Trigger đọc JSON lịch lớp không còn cần: ngày bắt đầu chủ đề của lớp luôn bằng edu_themes.
DROP TRIGGER IF EXISTS trg_edu_branch_calendars_link_ins ON edu_branch_calendars;
DROP TRIGGER IF EXISTS trg_edu_branch_calendars_link_upd ON edu_branch_calendars;

CREATE OR REPLACE FUNCTION edu_relink_semester_packages(p_classroom BIGINT, p_team_plan BIGINT, p_school_year BIGINT)
RETURNS VOID LANGUAGE sql AS $$
    WITH starts AS (
        SELECT tp.id, tp.classroom_id, tp.team_plan_id, sy.semester1_start AS s1, sy.semester1_end AS e1,
               sy.semester2_start AS s2, sy.semester2_end AS e2,
               (SELECT t.start_date FROM edu_themes t WHERE t.id = tp.theme_id) AS start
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

-- 2. Khóa ngoại ghép (calendar_id, team_plan_id): nhánh của lớp luôn cùng kế hoạch tổ với lịch.
ALTER TABLE edu_branch_calendars
    ADD CONSTRAINT uq_edu_branch_calendars_id_plan UNIQUE (id, team_plan_id);

-- 3. Mẫu nhánh và nhánh của lớp dùng chung một bảng; calendar_id rỗng = mẫu của kế hoạch.
ALTER TABLE edu_plan_branch_templates RENAME TO edu_branches;
ALTER TABLE edu_branches RENAME COLUMN source_template_id TO source_branch_id;
ALTER TABLE edu_branches
    ADD COLUMN calendar_id BIGINT,
    ADD COLUMN branch_key UUID,
    ADD CONSTRAINT fk_edu_branches_calendar FOREIGN KEY (calendar_id, team_plan_id)
        REFERENCES edu_branch_calendars (id, team_plan_id) ON DELETE CASCADE,
    ADD CONSTRAINT ck_edu_branches_scope CHECK (
        (calendar_id IS NULL) = (branch_key IS NULL)
        AND (calendar_id IS NULL OR team_plan_id IS NOT NULL));
CREATE UNIQUE INDEX uq_edu_branches_calendar_key ON edu_branches (calendar_id, branch_key) WHERE calendar_id IS NOT NULL;
CREATE INDEX idx_edu_branches_calendar ON edu_branches (calendar_id, sort_order) WHERE calendar_id IS NOT NULL;

-- 4. Ghi chú tuần: khóa theo chỉ số tuần học trong nhánh (0, 1, …), như khóa weekNotes cũ.
CREATE TABLE edu_branch_week_notes (
    branch_id   BIGINT   NOT NULL REFERENCES edu_branches (id) ON DELETE CASCADE,
    week_offset SMALLINT NOT NULL CHECK (week_offset >= 0),
    note        TEXT     NOT NULL CHECK (btrim(note) <> ''),
    PRIMARY KEY (branch_id, week_offset)
);

-- 5. Chuyển dữ liệu JSON cũ (chỉ lịch schemaVersion = 2; bản cũ hơn không có nhánh nên để lịch rỗng).
INSERT INTO edu_branches (calendar_id, team_plan_id, branch_key, theme_id, source_branch_id, name,
                          start_date, end_date, sort_order)
SELECT c.id, c.team_plan_id, (b.e ->> 'key')::uuid, (b.e ->> 'themeId')::bigint,
       (SELECT t.id FROM edu_branches t
        WHERE t.calendar_id IS NULL AND b.e ->> 'sourceTemplateId' ~ '^\d+$'
          AND t.id = (b.e ->> 'sourceTemplateId')::bigint),
       left(COALESCE(b.e ->> 'name', ''), 150),
       CASE WHEN b.e ->> 'startDate' ~ '^\d{4}-\d{2}-\d{2}$' THEN (b.e ->> 'startDate')::date END,
       CASE WHEN b.e ->> 'endDate' ~ '^\d{4}-\d{2}-\d{2}$' THEN (b.e ->> 'endDate')::date END,
       (b.ord - 1)::int
FROM edu_branch_calendars c
CROSS JOIN LATERAL jsonb_array_elements(
        CASE WHEN jsonb_typeof(c.content -> 'branches') = 'array' THEN c.content -> 'branches' ELSE '[]'::jsonb END
    ) WITH ORDINALITY AS b(e, ord)
WHERE c.content ->> 'schemaVersion' = '2'
  AND b.e ->> 'key' ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
  AND b.e ->> 'themeId' ~ '^\d+$'
  AND EXISTS (SELECT 1 FROM edu_themes th
              WHERE th.id = (b.e ->> 'themeId')::bigint AND th.team_plan_id = c.team_plan_id)
ON CONFLICT (calendar_id, branch_key) WHERE calendar_id IS NOT NULL DO NOTHING;

INSERT INTO edu_branch_week_notes (branch_id, week_offset, note)
SELECT br.id, kv.key::smallint, kv.value
FROM edu_branch_calendars c
CROSS JOIN LATERAL jsonb_array_elements(
        CASE WHEN jsonb_typeof(c.content -> 'branches') = 'array' THEN c.content -> 'branches' ELSE '[]'::jsonb END
    ) AS b(e)
JOIN edu_branches br ON br.calendar_id = c.id
                    AND br.branch_key::text = lower(b.e ->> 'key')
CROSS JOIN LATERAL jsonb_each_text(
        CASE WHEN jsonb_typeof(b.e -> 'weekNotes') = 'object' THEN b.e -> 'weekNotes' ELSE '{}'::jsonb END
    ) AS kv
WHERE c.content ->> 'schemaVersion' = '2'
  AND kv.key ~ '^\d{1,4}$'
  AND btrim(kv.value) <> ''
ON CONFLICT DO NOTHING;

-- 6. Nội dung JSON của lịch không còn dùng.
UPDATE edu_branch_calendars SET content = '{}'::jsonb WHERE content <> '{}'::jsonb;
