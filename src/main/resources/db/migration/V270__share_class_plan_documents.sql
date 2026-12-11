-- Giai đoạn 2 (D3, D5, D6, D14): gửi duyệt và phiên bản của hồ sơ lớp dùng chung một bảng.
-- GIỮ NGUYÊN dữ liệu và ID. Bỏ bảng edu_semester_packages, edu_day_dossiers.
-- Chưa làm ở bước này: kế hoạch năm/tổ (GĐ 4), bỏ edu_class_doc_releases (GĐ 3), bỏ history/sign_chain/completion_policy (GĐ 5).

-- 1. Gỡ view, hàm, trigger đang bám vào cột sắp chuyển đi.
DROP VIEW edu_branch_calendars;
DROP VIEW edu_week_resource_attachments;
DROP VIEW edu_day_plan_weeks;
DROP FUNCTION edu_write_day_week();
DROP FUNCTION edu_write_week_attachment();
DROP FUNCTION edu_write_day_rows(edu_day_plans, jsonb);
DROP TRIGGER trg_edu_theme_plans_link ON edu_theme_plans;
DROP TRIGGER trg_edu_semester_packages_link ON edu_semester_packages;
DROP TRIGGER trg_edu_themes_link ON edu_themes;
DROP TRIGGER trg_school_years_link ON school_years;
DROP FUNCTION edu_relink_semester_packages_trg();

-- 2. Bảng chung.
CREATE TABLE edu_plan_documents (
    id                      BIGINT PRIMARY KEY DEFAULT nextval('edu_class_doc_id_seq'),
    doc_type                VARCHAR(10) NOT NULL CHECK (doc_type IN ('SEMESTER', 'THEME', 'WEEK', 'DOSSIER', 'DAY')),
    code                    VARCHAR(82) NOT NULL CONSTRAINT uq_edu_plan_documents_code UNIQUE,
    status                  VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'REVIEW', 'APPROVED')),
    classroom_id            BIGINT NOT NULL REFERENCES classrooms (id),
    team_plan_id            BIGINT NOT NULL REFERENCES edu_team_plans (id) ON DELETE CASCADE,
    theme_id                BIGINT REFERENCES edu_themes (id),
    semester_no             SMALLINT CHECK (semester_no IN (1, 2)),
    source_id               BIGINT REFERENCES edu_plan_documents (id) ON DELETE SET NULL,
    review_round            INTEGER NOT NULL DEFAULT 0,
    approvals               JSONB NOT NULL DEFAULT '[]' CHECK (jsonb_typeof(approvals) = 'array'),
    history                 JSONB NOT NULL DEFAULT '[]' CHECK (jsonb_typeof(history) = 'array'),
    sign_chain              JSONB CHECK (sign_chain IS NULL OR jsonb_typeof(sign_chain) = 'array'),
    applied_policy_revision BIGINT,
    completion_policy       JSONB,
    print_snapshot          JSONB,
    completed_at            TIMESTAMPTZ,
    created_by              BIGINT NOT NULL REFERENCES user_accounts (id),
    last_author_id          BIGINT REFERENCES user_accounts (id),
    updated_by              BIGINT NOT NULL REFERENCES user_accounts (id),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    lock_version            BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_edu_plan_documents_scope CHECK (
        (doc_type = 'SEMESTER') = (semester_no IS NOT NULL)
        AND (doc_type = 'SEMESTER') = (theme_id IS NULL))
);
CREATE INDEX idx_edu_plan_documents_class ON edu_plan_documents (classroom_id, team_plan_id, doc_type);
CREATE INDEX idx_edu_plan_documents_team ON edu_plan_documents (team_plan_id);
CREATE UNIQUE INDEX uq_edu_plan_documents_semester
    ON edu_plan_documents (classroom_id, team_plan_id, semester_no) WHERE doc_type = 'SEMESTER';
CREATE UNIQUE INDEX uq_edu_plan_documents_theme
    ON edu_plan_documents (classroom_id, team_plan_id, theme_id, doc_type) WHERE doc_type IN ('THEME', 'DOSSIER');

-- 3. Chuyển dữ liệu (giữ ID). source_id gán sau vì bản nguồn có thể nằm ở dòng chèn sau.
DO $$
DECLARE
    m TEXT[];
    cols TEXT := 'status, classroom_id, team_plan_id, review_round, approvals, history, sign_chain, '
        'applied_policy_revision, completion_policy, print_snapshot, completed_at, created_by, last_author_id, '
        'updated_by, created_at, updated_at';
BEGIN
    FOREACH m SLICE 1 IN ARRAY ARRAY[
            ['edu_semester_packages', 'SEMESTER', 'NULL', 'semester_no'],
            ['edu_theme_plans', 'THEME', 'theme_id', 'NULL'],
            ['edu_week_plans', 'WEEK', 'theme_id', 'NULL'],
            ['edu_day_dossiers', 'DOSSIER', 'theme_id', 'NULL'],
            ['edu_day_plans', 'DAY', 'theme_id', 'NULL']] LOOP
        EXECUTE format(
            'INSERT INTO edu_plan_documents (id, doc_type, code, theme_id, semester_no, lock_version, %s) '
            'SELECT id, %L, doc_key, %s, %s, version, %s FROM %I', cols, m[2], m[3], m[4], cols, m[1]);
    END LOOP;
    FOREACH m SLICE 1 IN ARRAY ARRAY[['edu_semester_packages'], ['edu_theme_plans'], ['edu_week_plans'],
                                     ['edu_day_dossiers'], ['edu_day_plans']] LOOP
        EXECUTE format('UPDATE edu_plan_documents d SET source_id = t.source_doc_id FROM %I t '
                       'WHERE t.id = d.id AND t.source_doc_id IS NOT NULL', m[1]);
    END LOOP;
END $$;

-- 4. Liên kết cha con theo ID (thay khóa ghép lớp + kế hoạch tổ + chủ đề).
ALTER TABLE edu_week_plans ADD COLUMN theme_plan_id BIGINT;
UPDATE edu_week_plans w SET theme_plan_id = t.id FROM edu_theme_plans t
WHERE t.classroom_id = w.classroom_id AND t.team_plan_id = w.team_plan_id AND t.theme_id = w.theme_id;

ALTER TABLE edu_day_plans ADD COLUMN week_plan_id BIGINT, ADD COLUMN day_dossier_id BIGINT;
UPDATE edu_day_plans d SET week_plan_id = w.id FROM edu_week_plans w
WHERE w.classroom_id = d.classroom_id AND w.team_plan_id = d.team_plan_id AND w.theme_id = d.theme_id
  AND w.week_start = d.week_start;
UPDATE edu_day_plans d SET day_dossier_id = s.id FROM edu_day_dossiers s
WHERE s.classroom_id = d.classroom_id AND s.team_plan_id = d.team_plan_id AND s.theme_id = d.theme_id;

ALTER TABLE edu_theme_plans DROP CONSTRAINT edu_theme_plans_semester_package_id_fkey;
ALTER TABLE edu_class_doc_releases
    DROP CONSTRAINT edu_class_doc_releases_semester_package_id_fkey,
    DROP CONSTRAINT edu_class_doc_releases_day_dossier_id_fkey;
ALTER TABLE edu_day_plans DROP CONSTRAINT fk_edu_day_plans_theme_plan,
    DROP CONSTRAINT fk_edu_day_plans_week_plan, DROP CONSTRAINT fk_edu_day_plans_dossier;
ALTER TABLE edu_week_plans DROP CONSTRAINT fk_edu_week_plans_theme_plan;
DROP TABLE edu_day_dossiers;
DROP TABLE edu_semester_packages;

-- 5. Bảng nội dung chỉ còn dữ liệu riêng; id trùng id ở bảng chung.
DO $$
DECLARE
    t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY['edu_theme_plans', 'edu_week_plans', 'edu_day_plans'] LOOP
        EXECUTE format('ALTER TABLE %I DROP COLUMN doc_key, DROP COLUMN classroom_id, DROP COLUMN team_plan_id, '
            'DROP COLUMN theme_id, DROP COLUMN status, DROP COLUMN approvals, DROP COLUMN history, '
            'DROP COLUMN sign_chain, DROP COLUMN source_doc_id, DROP COLUMN review_round, '
            'DROP COLUMN applied_policy_revision, DROP COLUMN completion_policy, DROP COLUMN print_snapshot, '
            'DROP COLUMN completed_at, DROP COLUMN created_by, DROP COLUMN last_author_id, DROP COLUMN updated_by, '
            'DROP COLUMN created_at, DROP COLUMN updated_at, DROP COLUMN version', t);
        EXECUTE format('ALTER TABLE %I ALTER COLUMN id DROP DEFAULT, '
            'ADD CONSTRAINT %I FOREIGN KEY (id) REFERENCES edu_plan_documents (id) ON DELETE CASCADE',
            t, 'fk_' || t || '_document');
    END LOOP;
END $$;

ALTER TABLE edu_theme_plans ADD CONSTRAINT fk_edu_theme_plans_semester
    FOREIGN KEY (semester_package_id) REFERENCES edu_plan_documents (id) ON DELETE SET NULL;
ALTER TABLE edu_week_plans ALTER COLUMN theme_plan_id SET NOT NULL,
    ADD CONSTRAINT fk_edu_week_plans_theme_plan FOREIGN KEY (theme_plan_id) REFERENCES edu_theme_plans (id)
        DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE edu_day_plans ALTER COLUMN week_plan_id SET NOT NULL, ALTER COLUMN day_dossier_id SET NOT NULL,
    ADD CONSTRAINT fk_edu_day_plans_week_plan FOREIGN KEY (week_plan_id) REFERENCES edu_week_plans (id)
        DEFERRABLE INITIALLY DEFERRED,
    ADD CONSTRAINT fk_edu_day_plans_dossier FOREIGN KEY (day_dossier_id) REFERENCES edu_plan_documents (id)
        DEFERRABLE INITIALLY DEFERRED,
    ADD CONSTRAINT uq_edu_day_plans_week_date UNIQUE (week_plan_id, day_date);
ALTER TABLE edu_class_doc_releases
    ADD CONSTRAINT edu_class_doc_releases_semester_package_id_fkey
        FOREIGN KEY (semester_package_id) REFERENCES edu_plan_documents (id),
    ADD CONSTRAINT edu_class_doc_releases_day_dossier_id_fkey
        FOREIGN KEY (day_dossier_id) REFERENCES edu_plan_documents (id);

-- 6. Gắn kế hoạch chủ đề vào gói học kỳ (như V261, đọc từ bảng chung).
CREATE OR REPLACE FUNCTION edu_relink_semester_packages(p_classroom BIGINT, p_team_plan BIGINT, p_school_year BIGINT)
RETURNS VOID LANGUAGE sql AS $$
    WITH starts AS (
        SELECT d.id, d.classroom_id, d.team_plan_id, sy.semester1_start AS s1, sy.semester1_end AS e1,
               sy.semester2_start AS s2, sy.semester2_end AS e2,
               (SELECT t.start_date FROM edu_themes t WHERE t.id = d.theme_id) AS start
        FROM edu_plan_documents d
        JOIN classrooms c ON c.id = d.classroom_id
        JOIN school_years sy ON sy.id = c.school_year_id
        WHERE d.doc_type = 'THEME'
          AND (p_classroom IS NULL OR d.classroom_id = p_classroom)
          AND (p_team_plan IS NULL OR d.team_plan_id = p_team_plan)
          AND (p_school_year IS NULL OR c.school_year_id = p_school_year)
    ), target AS (
        SELECT s.id,
               (SELECT p.id FROM edu_plan_documents p
                WHERE p.doc_type = 'SEMESTER' AND p.classroom_id = s.classroom_id AND p.team_plan_id = s.team_plan_id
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
DECLARE
    d edu_plan_documents;
BEGIN
    IF TG_TABLE_NAME = 'school_years' THEN
        PERFORM edu_relink_semester_packages(NULL, NULL, NEW.id);
    ELSIF TG_TABLE_NAME = 'edu_themes' THEN
        IF NEW.team_plan_id IS NOT NULL THEN
            PERFORM edu_relink_semester_packages(NULL, NEW.team_plan_id, NULL);
        END IF;
    ELSE
        SELECT * INTO d FROM edu_plan_documents WHERE id = NEW.id;
        PERFORM edu_relink_semester_packages(d.classroom_id, d.team_plan_id, NULL);
    END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER trg_edu_theme_plans_link AFTER INSERT ON edu_theme_plans
    FOR EACH ROW EXECUTE FUNCTION edu_relink_semester_packages_trg();
CREATE TRIGGER trg_edu_semester_documents_link AFTER INSERT ON edu_plan_documents
    FOR EACH ROW WHEN (NEW.doc_type = 'SEMESTER') EXECUTE FUNCTION edu_relink_semester_packages_trg();
CREATE TRIGGER trg_edu_themes_link AFTER UPDATE OF start_date ON edu_themes
    FOR EACH ROW WHEN (OLD.start_date IS DISTINCT FROM NEW.start_date)
    EXECUTE FUNCTION edu_relink_semester_packages_trg();
CREATE TRIGGER trg_school_years_link AFTER UPDATE ON school_years
    FOR EACH ROW WHEN (OLD.semester1_start IS DISTINCT FROM NEW.semester1_start
                       OR OLD.semester1_end IS DISTINCT FROM NEW.semester1_end
                       OR OLD.semester2_start IS DISTINCT FROM NEW.semester2_start
                       OR OLD.semester2_end IS DISTINCT FROM NEW.semester2_end)
    EXECUTE FUNCTION edu_relink_semester_packages_trg();

-- 7. Giáo án ngày: API vẫn làm việc theo tuần (dòng thứ Hai đại diện tuần), như V258.
CREATE VIEW edu_day_plan_weeks AS
SELECT m.id, left(d.code, -2)::varchar(80) AS doc_key, d.classroom_id, d.team_plan_id,
    d.theme_id, m.week_start, d.status,
    (SELECT edu_merge_day_week(jsonb_object_agg((x.day_date - x.week_start)::text, x.content))
        FROM edu_day_plans x WHERE x.week_plan_id = m.week_plan_id) AS content,
    d.approvals, d.history, d.sign_chain, d.source_id AS source_doc_id, d.review_round, d.applied_policy_revision,
    d.completion_policy, d.print_snapshot, d.completed_at, d.created_by, m.week_last_author_id AS last_author_id,
    d.updated_by, d.created_at, d.updated_at, d.lock_version AS version
FROM edu_day_plans m
JOIN edu_plan_documents d ON d.id = m.id
WHERE m.day_date = m.week_start;

CREATE FUNCTION edu_write_day_rows(base edu_day_plan_weeks, weekly_content jsonb) RETURNS void LANGUAGE plpgsql AS $$
DECLARE
    split jsonb := edu_split_day_week(weekly_content);
    week_id bigint;
    dossier_id bigint;
    previous_id bigint;
    row_id bigint;
    day_part jsonb;
    day_content jsonb;
    i integer;
BEGIN
    SELECT w.id INTO week_id FROM edu_week_plans w JOIN edu_plan_documents d ON d.id = w.id
    WHERE d.classroom_id = base.classroom_id AND d.team_plan_id = base.team_plan_id
        AND d.theme_id = base.theme_id AND w.week_start = base.week_start;
    SELECT id INTO dossier_id FROM edu_plan_documents
    WHERE doc_type = 'DOSSIER' AND classroom_id = base.classroom_id AND team_plan_id = base.team_plan_id
        AND theme_id = base.theme_id;
    FOR i IN 0..4 LOOP
        SELECT x.id INTO previous_id FROM edu_day_plans x
        WHERE x.week_plan_id = week_id AND x.day_date = base.week_start + i;
        day_part := split->'days'->(i::text);
        IF i > 0 AND day_part IS NULL AND NOT EXISTS (SELECT FROM edu_resource_attachments a
                WHERE a.day_plan_id IN (base.id, previous_id)
                    AND left(a.activity_key, 10) = (base.week_start + i)::text) THEN
            IF previous_id IS NOT NULL THEN DELETE FROM edu_plan_documents WHERE id = previous_id; END IF;
            CONTINUE;
        END IF;
        row_id := CASE WHEN i = 0 THEN base.id ELSE coalesce(previous_id, nextval('edu_class_doc_id_seq')) END;
        day_content := coalesce(day_part, '{}') || jsonb_build_object('weekPart', split->'weekPart');
        IF i = 0 THEN day_content := day_content || jsonb_build_object('weekShape', split->'weekShape'); END IF;
        INSERT INTO edu_plan_documents AS d (id, doc_type, code, status, classroom_id, team_plan_id, theme_id,
            source_id, review_round, approvals, history, sign_chain, applied_policy_revision, completion_policy,
            print_snapshot, completed_at, created_by, last_author_id, updated_by, created_at, updated_at, lock_version)
        VALUES (row_id, 'DAY', base.doc_key || '_' || i, base.status, base.classroom_id, base.team_plan_id,
            base.theme_id, base.source_doc_id, base.review_round, base.approvals, base.history, base.sign_chain,
            base.applied_policy_revision, base.completion_policy, base.print_snapshot, base.completed_at,
            base.created_by, base.last_author_id, base.updated_by, base.created_at, base.updated_at, base.version)
        ON CONFLICT (id) DO UPDATE SET code = excluded.code, status = excluded.status, approvals = excluded.approvals,
            history = excluded.history, sign_chain = excluded.sign_chain, source_id = excluded.source_id,
            review_round = excluded.review_round, applied_policy_revision = excluded.applied_policy_revision,
            completion_policy = excluded.completion_policy, print_snapshot = excluded.print_snapshot,
            completed_at = excluded.completed_at, updated_by = excluded.updated_by, updated_at = excluded.updated_at,
            lock_version = excluded.lock_version,
            -- Người soạn cuối của ngày chỉ đổi khi nội dung ngày đó đổi
            last_author_id = CASE WHEN (SELECT x.content - 'weekShape' FROM edu_day_plans x WHERE x.id = d.id)
                    IS DISTINCT FROM (day_content - 'weekShape')
                THEN excluded.last_author_id ELSE d.last_author_id END;
        INSERT INTO edu_day_plans (id, week_start, day_date, week_plan_id, day_dossier_id, content, week_last_author_id)
        VALUES (row_id, base.week_start, base.week_start + i, week_id, dossier_id, day_content,
            CASE WHEN i = 0 THEN base.last_author_id END)
        ON CONFLICT (id) DO UPDATE SET content = excluded.content, week_last_author_id = excluded.week_last_author_id;
    END LOOP;
END $$;

CREATE FUNCTION edu_write_day_week() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    week_id bigint;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        PERFORM 1 FROM edu_plan_documents WHERE id = OLD.id AND lock_version = OLD.version FOR UPDATE;
        IF NOT FOUND THEN RETURN NULL; END IF;
    END IF;
    IF TG_OP = 'DELETE' THEN
        SELECT week_plan_id INTO week_id FROM edu_day_plans WHERE id = OLD.id;
        DELETE FROM edu_plan_documents WHERE id IN (SELECT id FROM edu_day_plans WHERE week_plan_id = week_id);
        RETURN OLD;
    END IF;
    IF TG_OP = 'INSERT' AND EXISTS (SELECT FROM edu_plan_documents
            WHERE id = NEW.id OR code = NEW.doc_key || '_0') THEN
        RAISE unique_violation USING MESSAGE = 'Giáo án của tuần này đã tồn tại';
    END IF;
    PERFORM edu_write_day_rows(NEW, NEW.content);
    RETURN NEW;
END $$;
CREATE TRIGGER trg_edu_write_day_week INSTEAD OF INSERT OR UPDATE OR DELETE ON edu_day_plan_weeks
    FOR EACH ROW EXECUTE FUNCTION edu_write_day_week();
ALTER VIEW edu_day_plan_weeks ALTER id SET DEFAULT nextval('edu_class_doc_id_seq');
ALTER VIEW edu_day_plan_weeks ALTER status SET DEFAULT 'DRAFT';
ALTER VIEW edu_day_plan_weeks ALTER content SET DEFAULT '{}';
ALTER VIEW edu_day_plan_weeks ALTER approvals SET DEFAULT '[]';
ALTER VIEW edu_day_plan_weeks ALTER history SET DEFAULT '[]';
ALTER VIEW edu_day_plan_weeks ALTER review_round SET DEFAULT 0;
ALTER VIEW edu_day_plan_weeks ALTER version SET DEFAULT 0;
ALTER VIEW edu_day_plan_weeks ALTER created_at SET DEFAULT now();
ALTER VIEW edu_day_plan_weeks ALTER updated_at SET DEFAULT now();

-- 8. Học liệu gắn theo ngày, API gọi theo tuần.
CREATE VIEW edu_week_resource_attachments AS
SELECT a.id, m.id AS day_plan_id, a.activity_key, a.activity_label, a.item_id, a.sort_order, a.created_by, a.created_at
FROM edu_resource_attachments a
JOIN edu_day_plans x ON x.id = a.day_plan_id
JOIN edu_day_plans m ON m.week_plan_id = x.week_plan_id AND m.day_date = m.week_start;

CREATE FUNCTION edu_write_week_attachment() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    m edu_day_plans;
    target_date date;
    target_id bigint;
BEGIN
    IF TG_OP = 'DELETE' THEN
        DELETE FROM edu_resource_attachments WHERE id = OLD.id;
        RETURN OLD;
    END IF;
    SELECT * INTO STRICT m FROM edu_day_plans WHERE id = NEW.day_plan_id AND day_date = week_start FOR UPDATE;
    target_date := split_part(NEW.activity_key, '#', 1)::date;
    IF target_date NOT BETWEEN m.week_start AND m.week_start + 4 THEN
        RAISE EXCEPTION 'Ngày gắn học liệu nằm ngoài tuần của giáo án';
    END IF;
    SELECT id INTO target_id FROM edu_day_plans WHERE week_plan_id = m.week_plan_id AND day_date = target_date;
    IF target_id IS NULL THEN
        target_id := nextval('edu_class_doc_id_seq');
        INSERT INTO edu_plan_documents (id, doc_type, code, status, classroom_id, team_plan_id, theme_id, review_round,
            approvals, history, created_by, last_author_id, updated_by)
        SELECT target_id, 'DAY', left(code, -1) || (target_date - m.week_start), status, classroom_id, team_plan_id,
            theme_id, review_round, approvals, history, created_by, last_author_id, updated_by
        FROM edu_plan_documents WHERE id = m.id;
        INSERT INTO edu_day_plans (id, week_start, day_date, week_plan_id, day_dossier_id, content)
        VALUES (target_id, m.week_start, target_date, m.week_plan_id, m.day_dossier_id,
            jsonb_build_object('weekPart', m.content->'weekPart'));
    END IF;
    IF TG_OP = 'INSERT' THEN
        INSERT INTO edu_resource_attachments (day_plan_id, activity_key, activity_label, item_id, sort_order,
            created_by, created_at)
        VALUES (target_id, NEW.activity_key, NEW.activity_label, NEW.item_id, NEW.sort_order, NEW.created_by,
            NEW.created_at)
        RETURNING id INTO NEW.id;
    ELSE
        UPDATE edu_resource_attachments SET day_plan_id = target_id, activity_key = NEW.activity_key,
            activity_label = NEW.activity_label, item_id = NEW.item_id, sort_order = NEW.sort_order WHERE id = OLD.id;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_edu_write_week_attachment INSTEAD OF INSERT OR UPDATE OR DELETE ON edu_week_resource_attachments
    FOR EACH ROW EXECUTE FUNCTION edu_write_week_attachment();

-- 9. Lịch nhánh của lớp (view V263), đọc gói học kỳ từ bảng chung.
CREATE VIEW edu_branch_calendars AS
WITH keys AS (
    SELECT classroom_id, team_plan_id FROM edu_branches WHERE classroom_id IS NOT NULL
    UNION
    SELECT classroom_id, team_plan_id FROM edu_plan_documents WHERE doc_type = 'SEMESTER'
)
SELECT -(k.classroom_id * 1000000000 + k.team_plan_id) AS id,
       ('bp_' || k.classroom_id || '_' || k.team_plan_id)::varchar(80) AS doc_key,
       k.classroom_id, k.team_plan_id,
       (CASE WHEN s.in_review THEN 'REVIEW' WHEN s.approved THEN 'APPROVED' ELSE 'DRAFT' END)::varchar(20) AS status,
       '{}'::jsonb AS content, '[]'::jsonb AS approvals, '[]'::jsonb AS history, NULL::jsonb AS sign_chain,
       NULL::bigint AS source_doc_id, 0 AS review_round, NULL::bigint AS applied_policy_revision,
       NULL::jsonb AS completion_policy, '{}'::jsonb AS print_snapshot, NULL::timestamptz AS completed_at,
       coalesce(b.author, s.created_by) AS created_by, coalesce(b.author, s.created_by) AS last_author_id,
       coalesce(b.author, s.created_by) AS updated_by, coalesce(b.created_at, s.created_at) AS created_at,
       coalesce(b.updated_at, s.updated_at) AS updated_at, coalesce(b.version, 0)::bigint AS version
FROM keys k
CROSS JOIN LATERAL (
    SELECT max(lock_version) AS version, min(created_at) AS created_at, max(updated_at) AS updated_at,
           (array_agg(updated_by ORDER BY updated_at DESC) FILTER (WHERE updated_by IS NOT NULL))[1] AS author
    FROM edu_branches e
    WHERE e.classroom_id = k.classroom_id AND e.team_plan_id = k.team_plan_id) b
CROSS JOIN LATERAL (
    SELECT bool_or(status = 'REVIEW') AS in_review, bool_or(status = 'APPROVED') AS approved,
           min(created_by) AS created_by, min(created_at) AS created_at, max(updated_at) AS updated_at
    FROM edu_plan_documents p
    WHERE p.doc_type = 'SEMESTER' AND p.classroom_id = k.classroom_id AND p.team_plan_id = k.team_plan_id) s;

CREATE TRIGGER trg_edu_branch_calendars_readonly INSTEAD OF INSERT OR UPDATE OR DELETE ON edu_branch_calendars
    FOR EACH ROW EXECUTE FUNCTION edu_ignore_branch_calendar_write();

-- 10. View đọc ghi giữ nguyên hình dạng 4 loại hồ sơ cho tầng ứng dụng (như edu_day_plan_weeks).
--     Dữ liệu duyệt ghi vào edu_plan_documents, nội dung vào edu_theme_plans / edu_week_plans.
CREATE VIEW edu_semester_packages AS
SELECT d.id, d.code::varchar(80) AS doc_key, d.classroom_id, d.team_plan_id, d.status, '{}'::jsonb AS content,
    d.approvals, d.history, d.sign_chain, d.source_id AS source_doc_id, d.review_round, d.applied_policy_revision,
    d.completion_policy, d.print_snapshot, d.completed_at, d.created_by, d.last_author_id, d.updated_by,
    d.created_at, d.updated_at, d.lock_version AS version, d.semester_no
FROM edu_plan_documents d WHERE d.doc_type = 'SEMESTER';

CREATE VIEW edu_day_dossiers AS
SELECT d.id, d.code::varchar(80) AS doc_key, d.classroom_id, d.team_plan_id, d.status, '{}'::jsonb AS content,
    d.approvals, d.history, d.sign_chain, d.source_id AS source_doc_id, d.review_round, d.applied_policy_revision,
    d.completion_policy, d.print_snapshot, d.completed_at, d.created_by, d.last_author_id, d.updated_by,
    d.created_at, d.updated_at, d.lock_version AS version, d.theme_id
FROM edu_plan_documents d WHERE d.doc_type = 'DOSSIER';

CREATE VIEW edu_theme_plan_docs AS
SELECT d.id, d.code::varchar(80) AS doc_key, d.classroom_id, d.team_plan_id, d.status, t.content,
    d.approvals, d.history, d.sign_chain, d.source_id AS source_doc_id, d.review_round, d.applied_policy_revision,
    d.completion_policy, d.print_snapshot, d.completed_at, d.created_by, d.last_author_id, d.updated_by,
    d.created_at, d.updated_at, d.lock_version AS version, d.theme_id
FROM edu_plan_documents d JOIN edu_theme_plans t ON t.id = d.id;

CREATE VIEW edu_week_plan_docs AS
SELECT d.id, d.code::varchar(80) AS doc_key, d.classroom_id, d.team_plan_id, d.status, w.content,
    d.approvals, d.history, d.sign_chain, d.source_id AS source_doc_id, d.review_round, d.applied_policy_revision,
    d.completion_policy, d.print_snapshot, d.completed_at, d.created_by, d.last_author_id, d.updated_by,
    d.created_at, d.updated_at, d.lock_version AS version, d.theme_id, w.week_start
FROM edu_plan_documents d JOIN edu_week_plans w ON w.id = d.id;

CREATE FUNCTION edu_write_plan_document() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    kind text := TG_ARGV[0];
    j jsonb;
BEGIN
    IF TG_OP = 'DELETE' THEN
        DELETE FROM edu_plan_documents WHERE id = OLD.id AND lock_version = OLD.version;
        IF NOT FOUND THEN RETURN NULL; END IF;
        RETURN OLD;
    END IF;
    j := to_jsonb(NEW);
    IF TG_OP = 'INSERT' THEN
        INSERT INTO edu_plan_documents (id, doc_type, code, status, classroom_id, team_plan_id, theme_id, semester_no,
            source_id, review_round, approvals, history, sign_chain, applied_policy_revision, completion_policy,
            print_snapshot, completed_at, created_by, last_author_id, updated_by, created_at, updated_at, lock_version)
        VALUES (NEW.id, kind, NEW.doc_key, NEW.status, NEW.classroom_id, NEW.team_plan_id, (j->>'theme_id')::bigint,
            (j->>'semester_no')::smallint, NEW.source_doc_id, NEW.review_round, NEW.approvals, NEW.history,
            NEW.sign_chain, NEW.applied_policy_revision, NEW.completion_policy, NEW.print_snapshot, NEW.completed_at,
            NEW.created_by, NEW.last_author_id, NEW.updated_by, NEW.created_at, NEW.updated_at, NEW.version);
        IF kind = 'THEME' THEN
            INSERT INTO edu_theme_plans (id, content) VALUES (NEW.id, NEW.content);
        ELSIF kind = 'WEEK' THEN
            INSERT INTO edu_week_plans (id, theme_plan_id, week_start, content)
            VALUES (NEW.id,
                (SELECT p.id FROM edu_plan_documents p WHERE p.doc_type = 'THEME' AND p.classroom_id = NEW.classroom_id
                    AND p.team_plan_id = NEW.team_plan_id AND p.theme_id = (j->>'theme_id')::bigint),
                (j->>'week_start')::date, NEW.content);
        END IF;
        RETURN NEW;
    END IF;
    -- Khóa lạc quan: sai phiên bản thì không cập nhật dòng nào
    UPDATE edu_plan_documents SET code = NEW.doc_key, status = NEW.status, source_id = NEW.source_doc_id,
        review_round = NEW.review_round, approvals = NEW.approvals, history = NEW.history,
        sign_chain = NEW.sign_chain, applied_policy_revision = NEW.applied_policy_revision,
        completion_policy = NEW.completion_policy, print_snapshot = NEW.print_snapshot,
        completed_at = NEW.completed_at, last_author_id = NEW.last_author_id, updated_by = NEW.updated_by,
        updated_at = NEW.updated_at, lock_version = NEW.version
    WHERE id = OLD.id AND lock_version = OLD.version;
    IF NOT FOUND THEN RETURN NULL; END IF;
    IF kind = 'THEME' THEN
        UPDATE edu_theme_plans SET content = NEW.content WHERE id = OLD.id;
    ELSIF kind = 'WEEK' THEN
        UPDATE edu_week_plans SET content = NEW.content WHERE id = OLD.id;
    END IF;
    RETURN NEW;
END $$;

DO $$
DECLARE
    v TEXT[];
    c TEXT;
BEGIN
    FOREACH v SLICE 1 IN ARRAY ARRAY[['edu_semester_packages', 'SEMESTER'], ['edu_day_dossiers', 'DOSSIER'],
                                     ['edu_theme_plan_docs', 'THEME'], ['edu_week_plan_docs', 'WEEK']] LOOP
        EXECUTE format('CREATE TRIGGER trg_%s_write INSTEAD OF INSERT OR UPDATE OR DELETE ON %I '
            'FOR EACH ROW EXECUTE FUNCTION edu_write_plan_document(%L)', v[1], v[1], v[2]);
        FOREACH c IN ARRAY ARRAY['id', 'status', 'content', 'approvals', 'history', 'review_round', 'version',
                                 'created_at', 'updated_at'] LOOP
            EXECUTE format('ALTER VIEW %I ALTER COLUMN %I SET DEFAULT %s', v[1], c, CASE c
                WHEN 'id' THEN 'nextval(''edu_class_doc_id_seq'')'
                WHEN 'status' THEN '''DRAFT'''
                WHEN 'content' THEN '''{}'''
                WHEN 'approvals' THEN '''[]'''
                WHEN 'history' THEN '''[]'''
                WHEN 'review_round' THEN '0'
                WHEN 'version' THEN '0'
                ELSE 'now()' END);
        END LOOP;
    END LOOP;
END $$;
