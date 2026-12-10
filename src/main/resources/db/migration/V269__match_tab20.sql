-- Giai đoạn 7 (D26, Tiền 11/12/2026): DB khớp tab 20 "Toàn bộ database KHGD (thiết kế mới)".
-- Giữ tên và kiểu cột ra của mọi view (edu_*_docs, edu_day_plan_weeks…) để entity Java đổi ít nhất.
--
-- 1 bảng chung: doc_type VARCHAR(20), code VARCHAR(80)
-- 2 năm/tổ: id = id dòng edu_plan_documents, bỏ cột trùng (D26), đổi tên cột nguồn của tổ
-- 3 edu_plan_events: document_id bắt buộc, thêm review_round, bỏ school_year_plan_id, team_plan_id, detail
-- 4 bảng con: school_year_plan_id → year_plan_id
-- 5 ngày/tuần: D6 week_plan_id cho phép NULL, D13 dòng tuần của hồ sơ ngày (day_dossier_id), D19 bỏ week_last_author_id
-- 6 ràng buộc năm/tổ thay index/CHECK/khóa ngoại cũ bằng trigger

-- ===================================================================================================
-- 0. Kiểm tra: id kế hoạch năm/tổ không trùng id hồ sơ khác (dev: năm/tổ 54–138, hồ sơ lớp ≥ 2297)
-- ===================================================================================================
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM edu_plan_documents d
               WHERE d.doc_type NOT IN ('YEAR', 'TEAM')
                 AND d.id IN (SELECT id FROM edu_year_plans UNION ALL SELECT id FROM edu_team_plans)) THEN
        RAISE EXCEPTION 'V269: id kế hoạch năm/tổ trùng id hồ sơ lớp, không chuyển được sang id chung';
    END IF;
END $$;

-- ===================================================================================================
-- 1. Bảng chung: doc_type VARCHAR(20), code VARCHAR(80)
--    Đổi kiểu cột phải gỡ mọi view dùng bảng (kèm trigger INSTEAD OF, hàm nhận kiểu dòng của view) rồi dựng lại
--    nguyên văn ⇒ lưu định nghĩa từ catalog, gỡ, đổi kiểu, dựng lại theo thứ tự phụ thuộc.
-- ===================================================================================================
CREATE TEMP TABLE v269_saved (ord serial, ddl text) ON COMMIT DROP;
DO $$
DECLARE
    r record;
BEGIN
    -- view phụ thuộc trực tiếp/gián tiếp vào edu_plan_documents, kèm độ sâu để dựng lại đúng thứ tự
    CREATE TEMP TABLE v269_views ON COMMIT DROP AS
    WITH RECURSIVE deps(oid, depth) AS (
        SELECT DISTINCT rw.ev_class, 1
        FROM pg_depend d JOIN pg_rewrite rw ON rw.oid = d.objid
        WHERE d.refobjid = 'edu_plan_documents'::regclass AND rw.ev_class <> 'edu_plan_documents'::regclass
        UNION
        SELECT rw.ev_class, deps.depth + 1
        FROM deps JOIN pg_depend d ON d.refobjid = deps.oid JOIN pg_rewrite rw ON rw.oid = d.objid
        WHERE rw.ev_class <> deps.oid)
    SELECT oid::regclass AS view, max(depth) AS depth FROM deps GROUP BY oid;
    FOR r IN SELECT view, depth FROM v269_views ORDER BY depth LOOP
        INSERT INTO v269_saved (ddl) VALUES (format('CREATE VIEW %s AS %s', r.view, pg_get_viewdef(r.view, true)));
    END LOOP;
    -- giá trị mặc định của cột view (id, trạng thái…): năm/tổ chuyển sang dãy số chung (mục 2.7 xóa edu_plan_id_seq)
    FOR r IN SELECT c.oid::regclass AS view, a.attname, pg_get_expr(d.adbin, d.adrelid) AS expr
             FROM pg_attrdef d JOIN pg_class c ON c.oid = d.adrelid
             JOIN pg_attribute a ON a.attrelid = d.adrelid AND a.attnum = d.adnum
             JOIN v269_views v ON v.view = c.oid::regclass LOOP
        INSERT INTO v269_saved (ddl) VALUES (format('ALTER VIEW %s ALTER COLUMN %I SET DEFAULT %s', r.view, r.attname,
            replace(r.expr, 'edu_plan_id_seq', 'edu_class_doc_id_seq')));
    END LOOP;
    -- hàm nhận kiểu dòng của view (vd. edu_write_day_rows(edu_day_plan_weeks, jsonb))
    FOR r IN SELECT DISTINCT p.oid FROM pg_proc p JOIN pg_depend d ON d.objid = p.oid
             JOIN pg_class c ON c.reltype = d.refobjid JOIN v269_views v ON v.view = c.oid::regclass LOOP
        INSERT INTO v269_saved (ddl) VALUES (pg_get_functiondef(r.oid));
    END LOOP;
    -- trigger INSTEAD OF trên các view
    FOR r IN SELECT t.oid FROM pg_trigger t JOIN v269_views v ON v.view = t.tgrelid::regclass WHERE NOT t.tgisinternal LOOP
        INSERT INTO v269_saved (ddl) VALUES (pg_get_triggerdef(r.oid));
    END LOOP;
    -- trigger trên chính bảng chung có điều kiện WHEN theo cột sắp đổi kiểu (vd. trg_edu_semester_documents_link)
    FOR r IN SELECT t.oid, t.tgname FROM pg_trigger t
             WHERE t.tgrelid = 'edu_plan_documents'::regclass AND NOT t.tgisinternal AND t.tgqual IS NOT NULL LOOP
        INSERT INTO v269_saved (ddl) VALUES (pg_get_triggerdef(r.oid));
        EXECUTE format('DROP TRIGGER %I ON edu_plan_documents', r.tgname);
    END LOOP;
    FOR r IN SELECT view FROM v269_views ORDER BY depth DESC LOOP
        EXECUTE format('DROP VIEW IF EXISTS %s CASCADE', r.view);
    END LOOP;
END $$;
ALTER TABLE edu_plan_documents ALTER COLUMN doc_type TYPE varchar(20), ALTER COLUMN code TYPE varchar(80);
DO $$
DECLARE
    r record;
BEGIN
    FOR r IN SELECT ddl FROM v269_saved ORDER BY ord LOOP
        EXECUTE r.ddl;
    END LOOP;
END $$;
-- Mã năm/tổ (vd. KHN-KHNH-2627-MG4-V2) trùng giữa bản đã ẩn và bản đang dùng ⇒ index duy nhất chỉ cho hồ sơ lớp;
-- mã năm/tổ kiểm bằng trigger ở mục 6 (chỉ bản chưa ẩn, như uq_edu_*_plan_active_code cũ)
ALTER TABLE edu_plan_documents DROP CONSTRAINT uq_edu_plan_documents_code;
CREATE UNIQUE INDEX uq_edu_plan_documents_code ON edu_plan_documents (code) WHERE doc_type NOT IN ('YEAR', 'TEAM');

-- ===================================================================================================
-- 2. Kế hoạch năm/tổ: id = id dòng edu_plan_documents (PK + FK), bỏ cột trùng (D26)
-- ===================================================================================================
-- 2.1 View đọc ghi năm/tổ đọc các cột trùng từ bảng chung (cột ra giữ nguyên ⇒ EduYearPlan/EduTeamPlan không đổi)
CREATE OR REPLACE VIEW edu_year_plan_docs AS
SELECT p.id, d.code::varchar(30) AS code, p.school_year_id, p.age_group_id, p.title, p.description, d.status,
       d.created_by, d.created_at, d.updated_at, d.lock_version AS content_revision, p.last_save_request_id,
       p.created_request_id, d.version_no, d.source_id AS source_plan_id, p.disabled, d.review_round, d.approvals,
       d.applied_policy_revision, NULL::jsonb AS completion_policy, d.print_snapshot, d.completed_at, d.last_author_id
FROM edu_year_plans p JOIN edu_plan_documents d ON d.id = p.id;
CREATE OR REPLACE VIEW edu_team_plan_docs AS
SELECT p.id, d.code::varchar(30) AS code, p.school_year_id, p.age_group_id, p.title, p.description, d.status,
       d.created_by, d.created_at, d.updated_at, d.lock_version AS content_revision, p.last_save_request_id,
       p.created_request_id, d.version_no, d.source_id AS source_plan_id, p.disabled, d.review_round, d.approvals,
       d.applied_policy_revision, NULL::jsonb AS completion_policy, d.print_snapshot, d.completed_at, d.last_author_id,
       p.curriculum_source_plan_id, p.previous_source_plan_id, false AS legacy_team_without_source
FROM edu_team_plans p JOIN edu_plan_documents d ON d.id = p.id;

-- 2.2 Gỡ khóa ngoại, index, CHECK dùng cột sắp bỏ (thay bằng trigger ở mục 6)
ALTER TABLE edu_year_plans DROP CONSTRAINT fk_edu_year_plans_document,
    DROP CONSTRAINT fk_edu_year_plans_source_plan_id, DROP CONSTRAINT ck_edu_year_plans_source,
    DROP CONSTRAINT ck_edu_year_plans_status, DROP CONSTRAINT ck_edu_year_plans_version_no;
ALTER TABLE edu_team_plans DROP CONSTRAINT fk_edu_team_plans_document,
    DROP CONSTRAINT fk_edu_team_plans_curriculum_source,  -- trỏ published_source_id
    DROP CONSTRAINT fk_edu_team_plans_source_plan_id, DROP CONSTRAINT ck_edu_team_plans_source,
    DROP CONSTRAINT ck_edu_team_plans_status, DROP CONSTRAINT ck_edu_team_plans_version_no;
DROP INDEX uq_edu_year_plan_active_code, uq_edu_year_plan_open, uq_edu_year_plan_version,
    uq_edu_team_plan_active_code, uq_edu_team_plan_open, uq_edu_team_plan_version,
    idx_edu_year_plans_source_plan_id, idx_edu_team_plans_source_plan_id;

-- 2.3 Chép phần còn thiếu sang bảng chung, đổi id dòng chung = id kế hoạch (bản phiên bản trước = source_id)
UPDATE edu_plan_documents d
SET id = p.id, code = p.code, status = p.status, version_no = p.version_no, source_id = p.source_plan_id,
    created_by = p.created_by, created_at = p.created_at, updated_at = p.updated_at, lock_version = p.content_revision
FROM edu_year_plans p WHERE d.id = p.document_id;
UPDATE edu_plan_documents d
SET id = p.id, code = p.code, status = p.status, version_no = p.version_no, source_id = p.source_plan_id,
    created_by = p.created_by, created_at = p.created_at, updated_at = p.updated_at, lock_version = p.content_revision
FROM edu_team_plans p WHERE d.id = p.document_id;

-- 2.4 Bỏ cột trùng: tab 20 chỉ giữ id, school_year_id, age_group_id, title, description, disabled,
--     last_save_request_id, created_request_id (tổ thêm year_plan_id, previous_year_plan_id)
ALTER TABLE edu_year_plans ALTER COLUMN id DROP DEFAULT,
    DROP COLUMN published_source_id, DROP COLUMN code, DROP COLUMN status, DROP COLUMN created_by,
    DROP COLUMN created_at, DROP COLUMN updated_at, DROP COLUMN content_revision, DROP COLUMN version_no,
    DROP COLUMN source_plan_id, DROP COLUMN document_id;
ALTER TABLE edu_team_plans ALTER COLUMN id DROP DEFAULT,
    DROP COLUMN code, DROP COLUMN status, DROP COLUMN created_by, DROP COLUMN created_at, DROP COLUMN updated_at,
    DROP COLUMN content_revision, DROP COLUMN version_no, DROP COLUMN source_plan_id, DROP COLUMN document_id;
ALTER TABLE edu_team_plans RENAME COLUMN curriculum_source_plan_id TO year_plan_id;          -- view giữ tên cũ
ALTER TABLE edu_team_plans RENAME COLUMN previous_source_plan_id TO previous_year_plan_id;
ALTER INDEX idx_edu_team_plans_curriculum_source RENAME TO idx_edu_team_plans_year_plan;
-- Tab 20 vẽ year_plan_id cho phép NULL; EDU-91 bắt buộc có nguồn ⇒ giữ NOT NULL (Q2)

-- 2.5 Khóa mới
ALTER TABLE edu_year_plans ADD CONSTRAINT fk_edu_year_plans_document
    FOREIGN KEY (id) REFERENCES edu_plan_documents (id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE edu_team_plans ADD CONSTRAINT fk_edu_team_plans_document
    FOREIGN KEY (id) REFERENCES edu_plan_documents (id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE edu_team_plans ADD CONSTRAINT fk_edu_team_plans_year_plan
    FOREIGN KEY (year_plan_id) REFERENCES edu_year_plans (id);
ALTER TABLE edu_team_plans RENAME CONSTRAINT edu_team_plans_previous_source_plan_id_fkey
    TO fk_edu_team_plans_previous_year_plan;

-- 2.6 Ghi qua view: dòng chung dùng đúng id kế hoạch; năm/tổ chỉ còn cột riêng
CREATE OR REPLACE FUNCTION edu_write_age_plan() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    is_team boolean := TG_ARGV[0] = 'TEAM';
    j jsonb;
BEGIN
    IF TG_OP = 'DELETE' THEN
        DELETE FROM edu_plan_documents WHERE id = OLD.id AND doc_type = TG_ARGV[0];  -- xóa dây chuyền dòng năm/tổ
        RETURN OLD;
    END IF;
    j := to_jsonb(NEW);
    IF TG_OP = 'INSERT' THEN
        INSERT INTO edu_plan_documents (id, doc_type, code, status, version_no, source_id, review_round, approvals,
            applied_policy_revision, print_snapshot, completed_at, created_by, last_author_id, updated_by,
            created_at, updated_at, lock_version)
        VALUES (NEW.id, TG_ARGV[0], NEW.code, NEW.status, NEW.version_no, NEW.source_plan_id, NEW.review_round,
            NEW.approvals, NEW.applied_policy_revision, NEW.print_snapshot, NEW.completed_at, NEW.created_by,
            NEW.last_author_id, coalesce(NEW.last_author_id, NEW.created_by), NEW.created_at, NEW.updated_at,
            NEW.content_revision);
        IF is_team THEN
            INSERT INTO edu_team_plans (id, school_year_id, age_group_id, title, description, last_save_request_id,
                created_request_id, disabled, year_plan_id, previous_year_plan_id)
            VALUES (NEW.id, NEW.school_year_id, NEW.age_group_id, NEW.title, NEW.description,
                NEW.last_save_request_id, NEW.created_request_id, NEW.disabled,
                (j->>'curriculum_source_plan_id')::bigint, (j->>'previous_source_plan_id')::bigint);
        ELSE
            INSERT INTO edu_year_plans (id, school_year_id, age_group_id, title, description, last_save_request_id,
                created_request_id, disabled)
            VALUES (NEW.id, NEW.school_year_id, NEW.age_group_id, NEW.title, NEW.description,
                NEW.last_save_request_id, NEW.created_request_id, NEW.disabled);
        END IF;
        RETURN NEW;
    END IF;
    IF is_team THEN
        UPDATE edu_team_plans SET title = NEW.title, description = NEW.description,
            last_save_request_id = NEW.last_save_request_id, disabled = NEW.disabled,
            year_plan_id = (j->>'curriculum_source_plan_id')::bigint,
            previous_year_plan_id = (j->>'previous_source_plan_id')::bigint
        WHERE id = OLD.id;
    ELSE
        UPDATE edu_year_plans SET title = NEW.title, description = NEW.description,
            last_save_request_id = NEW.last_save_request_id, disabled = NEW.disabled
        WHERE id = OLD.id;
    END IF;
    IF NOT FOUND THEN RETURN NULL; END IF;
    UPDATE edu_plan_documents SET status = NEW.status, review_round = NEW.review_round, approvals = NEW.approvals,
        applied_policy_revision = NEW.applied_policy_revision, print_snapshot = NEW.print_snapshot,
        completed_at = NEW.completed_at, last_author_id = NEW.last_author_id,
        updated_by = coalesce(NEW.last_author_id, NEW.created_by), updated_at = NEW.updated_at,
        lock_version = NEW.content_revision
    WHERE id = OLD.id;
    RETURN NEW;
END $$;

-- 2.7 Một dãy số cho mọi hồ sơ: kế hoạch năm/tổ lấy id từ edu_class_doc_id_seq (Java: EduPlan đổi sequenceName)
DROP SEQUENCE edu_plan_id_seq;

-- ===================================================================================================
-- 3. edu_plan_events: document_id bắt buộc, thêm review_round, bỏ school_year_plan_id, team_plan_id, detail
-- ===================================================================================================
ALTER TABLE edu_plan_events ADD COLUMN review_round integer;
ALTER TABLE edu_plan_events DROP CONSTRAINT ck_edu_plan_events_detail, DROP CONSTRAINT ck_edu_plan_events_owner,
    DROP CONSTRAINT fk_edu_plan_events_year_plan_id_sy, DROP CONSTRAINT fk_edu_plan_events_year_plan_id_team;
UPDATE edu_plan_events
SET document_id = coalesce(document_id, school_year_plan_id, team_plan_id),  -- id năm/tổ = id dòng chung (mục 2)
    review_round = nullif(detail->>'round', '')::integer,
    deadline = coalesce(deadline, nullif(detail->>'deadline', '')::date);
-- Mất khi bỏ detail: policyRevision, roleKey (code không đọc lại); previousApprovals, previousPrintSnapshot
-- (hủy bản sửa đang đọc ⇒ Java chuyển sang bản chụp RELEASE, Q3)
DROP INDEX idx_edu_plan_events_owner, idx_edu_plan_events_school_year_plan_id_sy,
    idx_edu_plan_events_team_plan_id_team, idx_edu_plan_events_document;
ALTER TABLE edu_plan_events DROP COLUMN school_year_plan_id, DROP COLUMN team_plan_id, DROP COLUMN detail,
    ALTER COLUMN document_id SET NOT NULL;
CREATE INDEX idx_edu_plan_events_document ON edu_plan_events (document_id, id);

-- Lịch sử dựng lại từ cột (không còn detail); chữ ký giữ nguyên ⇒ các view hồ sơ lớp không phải dựng lại
CREATE OR REPLACE FUNCTION edu_history(p_document bigint) RETURNS jsonb LANGUAGE sql STABLE AS $$
    SELECT coalesce(jsonb_agg(jsonb_strip_nulls(jsonb_build_object(
        'action', e.action, 'actorId', e.actor_id, 'by', e.actor_name, 'role', e.actor_role_label,
        'tone', nullif(e.tone, ''), 'note', e.note, 'deadline', e.deadline, 'round', e.review_round,
        'at', e.occurred_at)) ORDER BY e.id), '[]'::jsonb)
    FROM edu_plan_events e WHERE e.document_id = p_document
$$;
CREATE OR REPLACE FUNCTION edu_save_history(p_document bigint, p_history jsonb) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    IF coalesce(p_history, '[]'::jsonb) = edu_history(p_document) THEN RETURN; END IF;
    DELETE FROM edu_plan_events WHERE document_id = p_document;
    INSERT INTO edu_plan_events (document_id, review_round, action, action_label, actor_id, actor_name,
        actor_role_label, tone, note, deadline, occurred_at)
    SELECT p_document, nullif(h.e->>'round', '')::integer,
        left(coalesce(h.e->>'action', ''), 30), left(coalesce(h.e->>'action', ''), 200),
        (SELECT u.id FROM user_accounts u WHERE u.id::text = h.e->>'actorId'),
        left(coalesce(h.e->>'by', ''), 100), left(h.e->>'role', 100),
        CASE WHEN h.e->>'tone' IN ('ok', 'warn', 'err') THEN h.e->>'tone' ELSE '' END,
        h.e->>'note', nullif(h.e->>'deadline', '')::date,
        coalesce(nullif(h.e->>'at', '')::timestamptz, now())
    FROM jsonb_array_elements(coalesce(p_history, '[]'::jsonb)) WITH ORDINALITY h(e, ord)
    ORDER BY h.ord;
END $$;

-- ===================================================================================================
-- 4. Bảng con: school_year_plan_id → year_plan_id (mục 3.4). View, khóa ngoại tự đi theo; cột ra của view giữ tên cũ
-- ===================================================================================================
ALTER TABLE edu_themes                RENAME COLUMN school_year_plan_id TO year_plan_id;
ALTER TABLE edu_breaks                RENAME COLUMN school_year_plan_id TO year_plan_id;
ALTER TABLE edu_branches              RENAME COLUMN school_year_plan_id TO year_plan_id;
ALTER TABLE edu_plan_goals            RENAME COLUMN school_year_plan_id TO year_plan_id;
ALTER TABLE edu_plan_sub_domains      RENAME COLUMN school_year_plan_id TO year_plan_id;
ALTER TABLE edu_plan_expected_results RENAME COLUMN school_year_plan_id TO year_plan_id;

-- ===================================================================================================
-- 5. Ngày/tuần
--    D6  edu_day_plans.week_plan_id cho phép NULL
--    D13 phần tuần sửa trong hồ sơ ngày = dòng edu_week_plans riêng (day_dossier_id), thôi chép weekPart vào từng ngày
--    D19 bỏ edu_day_plans.week_last_author_id (người sửa phần tuần = last_author_id của dòng tuần đó)
-- ===================================================================================================
ALTER TABLE edu_day_plans ALTER COLUMN week_plan_id DROP NOT NULL;
ALTER TABLE edu_week_plans ADD COLUMN day_dossier_id bigint
    REFERENCES edu_plan_documents (id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED;
CREATE UNIQUE INDEX uq_edu_week_plans_dossier ON edu_week_plans (day_dossier_id, week_start)
    WHERE day_dossier_id IS NOT NULL;

-- 5.1 Chuyển weekPart sang dòng tuần của hồ sơ (dev: 0 dòng có nội dung; người sửa phần tuần đi theo)
DO $$
DECLARE
    r record;
    new_id bigint;
BEGIN
    FOR r IN
        SELECT m.week_start, m.day_dossier_id, m.week_last_author_id, m.content->'weekPart' AS part,
               d.code, d.classroom_id, d.team_plan_id, d.theme_id, d.status, d.review_round, d.created_by,
               d.created_at, d.updated_at, td.id AS theme_plan_id
        FROM edu_day_plans m
        JOIN edu_plan_documents d ON d.id = m.id
        LEFT JOIN edu_plan_documents td ON td.doc_type = 'THEME' AND td.classroom_id = d.classroom_id
            AND td.team_plan_id = d.team_plan_id AND td.theme_id = d.theme_id
        WHERE m.day_date = m.week_start AND m.content->'weekPart' NOT IN ('null'::jsonb, '{}'::jsonb)
    LOOP
        IF r.theme_plan_id IS NULL THEN
            RAISE EXCEPTION 'V269: hồ sơ % có phần tuần nhưng lớp chưa có kế hoạch chủ đề', r.code;
        END IF;
        new_id := nextval('edu_class_doc_id_seq');
        INSERT INTO edu_plan_documents (id, doc_type, code, status, classroom_id, team_plan_id, theme_id, version_no,
            review_round, approvals, created_by, last_author_id, updated_by, created_at, updated_at, lock_version)
        VALUES (new_id, 'WEEK', left(r.code, -2) || '_w', r.status, r.classroom_id, r.team_plan_id, r.theme_id, 1,
            r.review_round, '[]', r.created_by, r.week_last_author_id, coalesce(r.week_last_author_id, r.created_by),
            r.created_at, r.updated_at, 0);
        INSERT INTO edu_week_plans (id, theme_plan_id, day_dossier_id, week_start, content)
        VALUES (new_id, r.theme_plan_id, r.day_dossier_id, r.week_start, r.part);
    END LOOP;
END $$;
UPDATE edu_day_plans SET content = content - 'weekPart' WHERE content ? 'weekPart';

-- 5.2 View giáo án tuần của hồ sơ ngày: ghép các dòng ngày + dòng tuần (cột ra giữ nguyên)
CREATE OR REPLACE VIEW edu_day_plan_weeks AS
SELECT m.id, left(d.code::text, -2)::varchar(80) AS doc_key, d.classroom_id, d.team_plan_id, d.theme_id,
       m.week_start, d.status,
       (SELECT edu_merge_day_week(jsonb_object_agg((x.day_date - x.week_start)::text,
                CASE WHEN x.day_date = x.week_start
                     THEN x.content || jsonb_build_object('weekPart', coalesce(
                         (SELECT wr.content FROM edu_week_plans wr
                          WHERE wr.day_dossier_id = m.day_dossier_id AND wr.week_start = m.week_start), '{}'::jsonb))
                     ELSE x.content END))
        FROM edu_day_plans x WHERE x.day_dossier_id = m.day_dossier_id AND x.week_start = m.week_start) AS content,
       d.approvals, edu_history(d.id) AS history, NULL::jsonb AS sign_chain, d.source_id AS source_doc_id,
       d.review_round, d.applied_policy_revision, NULL::jsonb AS completion_policy, d.print_snapshot, d.completed_at,
       d.created_by,
       (SELECT wd.last_author_id FROM edu_week_plans wr JOIN edu_plan_documents wd ON wd.id = wr.id
        WHERE wr.day_dossier_id = m.day_dossier_id AND wr.week_start = m.week_start) AS last_author_id,
       d.updated_by, d.created_at, d.updated_at, d.lock_version AS version
-- Không LEFT JOIN: Hibernate khóa dòng view (FOR UPDATE) không áp được lên phía nullable của outer join
FROM edu_day_plans m
JOIN edu_plan_documents d ON d.id = m.id
WHERE m.day_date = m.week_start;

-- 5.3 Kế hoạch tuần thường không gồm dòng tuần của hồ sơ ngày
CREATE OR REPLACE VIEW edu_week_plan_docs AS
SELECT d.id, d.code::varchar(80) AS doc_key, d.classroom_id, d.team_plan_id, d.status, w.content, d.approvals,
       edu_history(d.id) AS history, NULL::jsonb AS sign_chain, d.source_id AS source_doc_id, d.review_round,
       d.applied_policy_revision, NULL::jsonb AS completion_policy, d.print_snapshot, d.completed_at, d.created_by,
       d.last_author_id, d.updated_by, d.created_at, d.updated_at, d.lock_version AS version, d.theme_id, w.week_start
FROM edu_plan_documents d JOIN edu_week_plans w ON w.id = d.id
WHERE w.day_dossier_id IS NULL;

-- 5.4 Ghi giáo án tuần: dòng ngày tìm theo (hồ sơ, ngày) thay vì week_plan_id; phần tuần ghi vào dòng tuần của hồ sơ
CREATE OR REPLACE FUNCTION edu_write_day_rows(base edu_day_plan_weeks, weekly_content jsonb) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    split jsonb := edu_split_day_week(weekly_content);
    part jsonb := split->'weekPart';
    week_id bigint;
    dossier_id bigint;
    theme_plan bigint;
    dossier_week bigint;
    previous_id bigint;
    row_id bigint;
    day_part jsonb;
    day_content jsonb;
    i integer;
BEGIN
    SELECT w.id INTO week_id FROM edu_week_plans w JOIN edu_plan_documents d ON d.id = w.id
    WHERE d.classroom_id = base.classroom_id AND d.team_plan_id = base.team_plan_id
        AND d.theme_id = base.theme_id AND w.week_start = base.week_start AND w.day_dossier_id IS NULL;
    SELECT id INTO dossier_id FROM edu_plan_documents
    WHERE doc_type = 'DOSSIER' AND classroom_id = base.classroom_id AND team_plan_id = base.team_plan_id
        AND theme_id = base.theme_id;
    FOR i IN 0..4 LOOP
        SELECT x.id INTO previous_id FROM edu_day_plans x
        WHERE x.day_dossier_id = dossier_id AND x.day_date = base.week_start + i;
        day_part := split->'days'->(i::text);
        IF i > 0 AND day_part IS NULL AND NOT EXISTS (SELECT FROM edu_resource_attachments a
                WHERE a.day_plan_id IN (base.id, previous_id)
                    AND left(a.activity_key, 10) = (base.week_start + i)::text) THEN
            IF previous_id IS NOT NULL THEN DELETE FROM edu_plan_documents WHERE id = previous_id; END IF;
            CONTINUE;
        END IF;
        row_id := CASE WHEN i = 0 THEN base.id ELSE coalesce(previous_id, nextval('edu_class_doc_id_seq')) END;
        day_content := coalesce(day_part, '{}');
        IF i = 0 THEN day_content := day_content || jsonb_build_object('weekShape', split->'weekShape'); END IF;
        INSERT INTO edu_plan_documents AS d (id, doc_type, code, status, classroom_id, team_plan_id, theme_id,
            source_id, review_round, approvals, applied_policy_revision,
            print_snapshot, completed_at, created_by, last_author_id, updated_by, created_at, updated_at, lock_version)
        VALUES (row_id, 'DAY', base.doc_key || '_' || i, base.status, base.classroom_id, base.team_plan_id,
            base.theme_id, base.source_doc_id, base.review_round, base.approvals,
            base.applied_policy_revision, base.print_snapshot, base.completed_at,
            base.created_by, base.last_author_id, base.updated_by, base.created_at, base.updated_at, base.version)
        ON CONFLICT (id) DO UPDATE SET code = excluded.code, status = excluded.status, approvals = excluded.approvals,
            source_id = excluded.source_id,
            review_round = excluded.review_round, applied_policy_revision = excluded.applied_policy_revision,
            print_snapshot = excluded.print_snapshot,
            completed_at = excluded.completed_at, updated_by = excluded.updated_by, updated_at = excluded.updated_at,
            lock_version = excluded.lock_version,
            -- Người soạn cuối của ngày chỉ đổi khi nội dung ngày đó đổi
            last_author_id = CASE WHEN (SELECT x.content - 'weekShape' FROM edu_day_plans x WHERE x.id = d.id)
                    IS DISTINCT FROM (day_content - 'weekShape')
                THEN excluded.last_author_id ELSE d.last_author_id END;
        PERFORM edu_save_history(row_id, base.history);
        INSERT INTO edu_day_plans (id, week_start, day_date, week_plan_id, day_dossier_id, content)
        VALUES (row_id, base.week_start, base.week_start + i, week_id, dossier_id, day_content)
        ON CONFLICT (id) DO UPDATE SET content = excluded.content, week_plan_id = excluded.week_plan_id;
    END LOOP;
    -- D13: phần tuần của hồ sơ là một dòng kế hoạch tuần riêng; người sửa chỉ đổi khi phần tuần đổi
    SELECT w.id INTO dossier_week FROM edu_week_plans w
    WHERE w.day_dossier_id = dossier_id AND w.week_start = base.week_start;
    IF part IS NULL OR jsonb_typeof(part) <> 'object' OR part = '{}'::jsonb THEN
        IF dossier_week IS NOT NULL THEN DELETE FROM edu_plan_documents WHERE id = dossier_week; END IF;
        RETURN;
    END IF;
    IF dossier_week IS NULL THEN
        SELECT id INTO theme_plan FROM edu_plan_documents
        WHERE doc_type = 'THEME' AND classroom_id = base.classroom_id AND team_plan_id = base.team_plan_id
            AND theme_id = base.theme_id;
        IF theme_plan IS NULL THEN
            RAISE foreign_key_violation USING MESSAGE = 'Chưa có kế hoạch chủ đề của lớp cho phần tuần';
        END IF;
        dossier_week := nextval('edu_class_doc_id_seq');
        INSERT INTO edu_plan_documents (id, doc_type, code, status, classroom_id, team_plan_id, theme_id, version_no,
            review_round, approvals, created_by, last_author_id, updated_by, created_at, updated_at, lock_version)
        VALUES (dossier_week, 'WEEK', base.doc_key || '_w', base.status, base.classroom_id, base.team_plan_id,
            base.theme_id, 1, base.review_round, '[]', base.created_by, base.last_author_id, base.updated_by,
            base.created_at, base.updated_at, 0);
        INSERT INTO edu_week_plans (id, theme_plan_id, day_dossier_id, week_start, content)
        VALUES (dossier_week, theme_plan, dossier_id, base.week_start, part);
    ELSIF (SELECT content FROM edu_week_plans WHERE id = dossier_week) IS DISTINCT FROM part THEN
        UPDATE edu_week_plans SET content = part WHERE id = dossier_week;
        UPDATE edu_plan_documents SET last_author_id = base.last_author_id, updated_by = base.updated_by,
            updated_at = base.updated_at, status = base.status
        WHERE id = dossier_week;
    END IF;
END $$;

CREATE OR REPLACE FUNCTION edu_write_day_week() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    dossier bigint;
    monday date;
BEGIN
    IF TG_OP <> 'INSERT' THEN
        PERFORM 1 FROM edu_plan_documents WHERE id = OLD.id AND lock_version = OLD.version FOR UPDATE;
        IF NOT FOUND THEN RETURN NULL; END IF;
    END IF;
    IF TG_OP = 'DELETE' THEN
        SELECT day_dossier_id, week_start INTO dossier, monday FROM edu_day_plans WHERE id = OLD.id;
        DELETE FROM edu_plan_documents
        WHERE id IN (SELECT id FROM edu_day_plans WHERE day_dossier_id = dossier AND week_start = monday)
           OR id IN (SELECT id FROM edu_week_plans WHERE day_dossier_id = dossier AND week_start = monday);
        RETURN OLD;
    END IF;
    IF TG_OP = 'INSERT' AND EXISTS (SELECT FROM edu_plan_documents
            WHERE id = NEW.id OR code = NEW.doc_key || '_0') THEN
        RAISE unique_violation USING MESSAGE = 'Giáo án của tuần này đã tồn tại';
    END IF;
    PERFORM edu_write_day_rows(NEW, NEW.content);
    RETURN NEW;
END $$;

ALTER TABLE edu_day_plans DROP COLUMN week_last_author_id;

-- ===================================================================================================
-- 6. Ràng buộc năm/tổ (trạng thái, phiên bản, mã nay ở bảng chung ⇒ kiểm bằng trigger)
--    - mỗi loại + năm học + nhóm tuổi: tối đa 1 bản chưa ban hành, phiên bản không trùng, mã không trùng (bản chưa ẩn)
--    - phiên bản 1 ⇔ không có nguồn
--    - EDU-91: nguồn của kế hoạch tổ là kế hoạch năm học ĐÃ BAN HÀNH cùng năm học, nhóm tuổi;
--      năm học đang là nguồn thì không được rời Đã ban hành (thay khóa ngoại tới published_source_id)
-- ===================================================================================================
CREATE FUNCTION edu_check_age_plan() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    doc edu_plan_documents;
    yr bigint; ag bigint; dis boolean; src bigint;
BEGIN
    SELECT * INTO doc FROM edu_plan_documents WHERE id = NEW.id;
    IF NOT FOUND OR doc.doc_type NOT IN ('YEAR', 'TEAM') THEN RETURN NULL; END IF;
    IF doc.doc_type = 'YEAR' THEN
        SELECT school_year_id, age_group_id, disabled INTO yr, ag, dis FROM edu_year_plans WHERE id = doc.id;
    ELSE
        SELECT school_year_id, age_group_id, disabled, year_plan_id INTO yr, ag, dis, src
        FROM edu_team_plans WHERE id = doc.id;
    END IF;
    IF yr IS NULL THEN RETURN NULL; END IF;  -- view chèn dòng chung trước, dòng năm/tổ sau: kiểm khi dòng sau vào
    IF (doc.version_no = 1) <> (doc.source_id IS NULL) THEN
        RAISE check_violation USING MESSAGE = 'Phiên bản 1 không có nguồn, phiên bản sau phải có nguồn';
    END IF;
    IF doc.doc_type = 'YEAR' AND doc.status <> 'APPROVED'
            AND EXISTS (SELECT 1 FROM edu_team_plans t WHERE t.year_plan_id = doc.id) THEN
        RAISE foreign_key_violation USING MESSAGE = 'Kế hoạch năm học đang là nguồn của kế hoạch tổ';
    END IF;
    IF dis THEN RETURN NULL; END IF;
    PERFORM pg_advisory_xact_lock(hashtext(doc.doc_type || ':' || yr || ':' || ag));
    IF EXISTS (SELECT 1 FROM edu_plan_documents o
               JOIN (SELECT id, school_year_id, age_group_id, disabled FROM edu_year_plans
                     UNION ALL SELECT id, school_year_id, age_group_id, disabled FROM edu_team_plans) p ON p.id = o.id
               WHERE o.doc_type = doc.doc_type AND o.id <> doc.id AND NOT p.disabled
                 AND p.school_year_id = yr AND p.age_group_id = ag
                 AND ((o.status <> 'APPROVED' AND doc.status <> 'APPROVED') OR o.version_no = doc.version_no)) THEN
        RAISE unique_violation USING MESSAGE = 'Đã có bản đang soạn hoặc trùng phiên bản của nhóm tuổi trong năm học';
    END IF;
    IF EXISTS (SELECT 1 FROM edu_plan_documents o
               JOIN (SELECT id, disabled FROM edu_year_plans UNION ALL SELECT id, disabled FROM edu_team_plans) p
                 ON p.id = o.id
               WHERE o.doc_type = doc.doc_type AND o.code = doc.code AND o.id <> doc.id AND NOT p.disabled) THEN
        RAISE unique_violation USING MESSAGE = 'Mã kế hoạch đã được dùng';
    END IF;
    IF doc.doc_type = 'TEAM' AND NOT EXISTS (
            SELECT 1 FROM edu_year_plans y JOIN edu_plan_documents yd ON yd.id = y.id
            WHERE y.id = src AND yd.status = 'APPROVED' AND y.school_year_id = yr AND y.age_group_id = ag) THEN
        RAISE foreign_key_violation USING
            MESSAGE = 'Nguồn của kế hoạch tổ phải là kế hoạch năm học đã ban hành cùng năm, nhóm tuổi';
    END IF;
    RETURN NULL;
END $$;
CREATE TRIGGER trg_edu_age_plan_document AFTER INSERT OR UPDATE ON edu_plan_documents
    FOR EACH ROW WHEN (NEW.doc_type IN ('YEAR', 'TEAM')) EXECUTE FUNCTION edu_check_age_plan();
CREATE TRIGGER trg_edu_age_plan_year AFTER INSERT OR UPDATE ON edu_year_plans
    FOR EACH ROW EXECUTE FUNCTION edu_check_age_plan();
CREATE TRIGGER trg_edu_age_plan_team AFTER INSERT OR UPDATE ON edu_team_plans
    FOR EACH ROW EXECUTE FUNCTION edu_check_age_plan();

-- Kiểm dữ liệu hiện có theo ràng buộc mới
DO $$
DECLARE
    r record;
BEGIN
    FOR r IN SELECT id FROM edu_plan_documents WHERE doc_type IN ('YEAR', 'TEAM') LOOP
        UPDATE edu_plan_documents SET id = id WHERE id = r.id;  -- kích trigger kiểm
    END LOOP;
END $$;
