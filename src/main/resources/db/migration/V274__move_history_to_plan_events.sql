-- Giai đoạn 5: lịch sử của mọi hồ sơ nằm ở edu_plan_events (mỗi sự kiện một dòng).
-- Bỏ cột history, sign_chain, completion_policy của edu_plan_documents. Giữ đủ nội dung lịch sử.

ALTER TABLE edu_plan_events
    ADD COLUMN document_id BIGINT REFERENCES edu_plan_documents (id) ON DELETE CASCADE,
    ADD COLUMN detail JSONB,
    DROP CONSTRAINT ck_edu_plan_events_owner;
ALTER TABLE edu_plan_events
    ADD CONSTRAINT ck_edu_plan_events_owner CHECK (num_nonnulls(school_year_plan_id, team_plan_id, document_id) = 1),
    ADD CONSTRAINT ck_edu_plan_events_detail CHECK ((document_id IS NULL) = (detail IS NULL));
CREATE INDEX idx_edu_plan_events_document ON edu_plan_events (document_id, id) WHERE document_id IS NOT NULL;

CREATE FUNCTION edu_history(p_document BIGINT) RETURNS JSONB LANGUAGE sql STABLE AS $$
    SELECT coalesce(jsonb_agg(detail ORDER BY id), '[]'::jsonb) FROM edu_plan_events WHERE document_id = p_document
$$;

-- Ứng dụng ghi cả danh sách lịch sử; đổi thì thay toàn bộ dòng của hồ sơ.
CREATE FUNCTION edu_save_history(p_document BIGINT, p_history JSONB) RETURNS VOID LANGUAGE plpgsql AS $$
BEGIN
    IF coalesce(p_history, '[]'::jsonb) = edu_history(p_document) THEN
        RETURN;
    END IF;
    DELETE FROM edu_plan_events WHERE document_id = p_document;
    INSERT INTO edu_plan_events (document_id, detail, action, action_label, actor_id, actor_name, actor_role_label,
        tone, note, occurred_at)
    SELECT p_document, h.e,
        left(coalesce(h.e->>'action', ''), 30),
        left(coalesce(h.e->>'action', ''), 200),
        (SELECT u.id FROM user_accounts u WHERE u.id::text = h.e->>'actorId'),
        left(coalesce(h.e->>'by', ''), 100),
        left(h.e->>'role', 100),
        CASE WHEN h.e->>'tone' IN ('ok', 'warn', 'err') THEN h.e->>'tone' ELSE '' END,
        h.e->>'note',
        coalesce(nullif(h.e->>'at', '')::timestamptz, now())
    FROM jsonb_array_elements(coalesce(p_history, '[]'::jsonb)) WITH ORDINALITY h(e, ord)
    ORDER BY h.ord;
END $$;

SELECT edu_save_history(id, history) FROM edu_plan_documents WHERE history <> '[]'::jsonb ORDER BY id;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM edu_plan_documents d WHERE d.history <> edu_history(d.id)) THEN
        RAISE EXCEPTION 'Chuyển lịch sử không khớp';
    END IF;
END $$;

CREATE OR REPLACE VIEW edu_semester_packages AS
SELECT id,
    code::character varying(80) AS doc_key,
    classroom_id,
    team_plan_id,
    status,
    '{}'::jsonb AS content,
    approvals,
    edu_history(d.id) AS history,
    NULL::jsonb AS sign_chain,
    source_id AS source_doc_id,
    review_round,
    applied_policy_revision,
    NULL::jsonb AS completion_policy,
    print_snapshot,
    completed_at,
    created_by,
    last_author_id,
    updated_by,
    created_at,
    updated_at,
    lock_version AS version,
    semester_no
   FROM edu_plan_documents d
  WHERE doc_type::text = 'SEMESTER'::text;

CREATE OR REPLACE VIEW edu_day_dossiers AS
SELECT id,
    code::character varying(80) AS doc_key,
    classroom_id,
    team_plan_id,
    status,
    '{}'::jsonb AS content,
    approvals,
    edu_history(d.id) AS history,
    NULL::jsonb AS sign_chain,
    source_id AS source_doc_id,
    review_round,
    applied_policy_revision,
    NULL::jsonb AS completion_policy,
    print_snapshot,
    completed_at,
    created_by,
    last_author_id,
    updated_by,
    created_at,
    updated_at,
    lock_version AS version,
    theme_id
   FROM edu_plan_documents d
  WHERE doc_type::text = 'DOSSIER'::text;

CREATE OR REPLACE VIEW edu_theme_plan_docs AS
SELECT d.id,
    d.code::character varying(80) AS doc_key,
    d.classroom_id,
    d.team_plan_id,
    d.status,
    t.content,
    d.approvals,
    edu_history(d.id) AS history,
    NULL::jsonb AS sign_chain,
    d.source_id AS source_doc_id,
    d.review_round,
    d.applied_policy_revision,
    NULL::jsonb AS completion_policy,
    d.print_snapshot,
    d.completed_at,
    d.created_by,
    d.last_author_id,
    d.updated_by,
    d.created_at,
    d.updated_at,
    d.lock_version AS version,
    d.theme_id
   FROM edu_plan_documents d
     JOIN edu_theme_plans t ON t.id = d.id;

CREATE OR REPLACE VIEW edu_week_plan_docs AS
SELECT d.id,
    d.code::character varying(80) AS doc_key,
    d.classroom_id,
    d.team_plan_id,
    d.status,
    w.content,
    d.approvals,
    edu_history(d.id) AS history,
    NULL::jsonb AS sign_chain,
    d.source_id AS source_doc_id,
    d.review_round,
    d.applied_policy_revision,
    NULL::jsonb AS completion_policy,
    d.print_snapshot,
    d.completed_at,
    d.created_by,
    d.last_author_id,
    d.updated_by,
    d.created_at,
    d.updated_at,
    d.lock_version AS version,
    d.theme_id,
    w.week_start
   FROM edu_plan_documents d
     JOIN edu_week_plans w ON w.id = d.id;

CREATE OR REPLACE VIEW edu_day_plan_weeks AS
SELECT m.id,
    "left"(d.code::text, '-2'::integer)::character varying(80) AS doc_key,
    d.classroom_id,
    d.team_plan_id,
    d.theme_id,
    m.week_start,
    d.status,
    ( SELECT edu_merge_day_week(jsonb_object_agg((x.day_date - x.week_start)::text, x.content)) AS edu_merge_day_week
           FROM edu_day_plans x
          WHERE x.week_plan_id = m.week_plan_id) AS content,
    d.approvals,
    edu_history(d.id) AS history,
    NULL::jsonb AS sign_chain,
    d.source_id AS source_doc_id,
    d.review_round,
    d.applied_policy_revision,
    NULL::jsonb AS completion_policy,
    d.print_snapshot,
    d.completed_at,
    d.created_by,
    m.week_last_author_id AS last_author_id,
    d.updated_by,
    d.created_at,
    d.updated_at,
    d.lock_version AS version
   FROM edu_day_plans m
     JOIN edu_plan_documents d ON d.id = m.id
  WHERE m.day_date = m.week_start;

CREATE OR REPLACE VIEW edu_year_plan_docs AS
SELECT p.id,
    p.code,
    p.school_year_id,
    p.age_group_id,
    p.title,
    p.description,
    p.status,
    p.created_by,
    p.created_at,
    p.updated_at,
    p.content_revision,
    p.last_save_request_id,
    p.created_request_id,
    p.version_no,
    p.source_plan_id,
    p.disabled,
    d.review_round,
    d.approvals,
    d.applied_policy_revision,
    NULL::jsonb AS completion_policy,
    d.print_snapshot,
    d.completed_at,
    d.last_author_id
   FROM edu_year_plans p
     JOIN edu_plan_documents d ON d.id = p.document_id;

CREATE OR REPLACE VIEW edu_team_plan_docs AS
SELECT p.id,
    p.code,
    p.school_year_id,
    p.age_group_id,
    p.title,
    p.description,
    p.status,
    p.created_by,
    p.created_at,
    p.updated_at,
    p.content_revision,
    p.last_save_request_id,
    p.created_request_id,
    p.version_no,
    p.source_plan_id,
    p.disabled,
    d.review_round,
    d.approvals,
    d.applied_policy_revision,
    NULL::jsonb AS completion_policy,
    d.print_snapshot,
    d.completed_at,
    d.last_author_id,
    p.curriculum_source_plan_id,
    p.previous_source_plan_id,
    false AS legacy_team_without_source
   FROM edu_team_plans p
     JOIN edu_plan_documents d ON d.id = p.document_id;

CREATE OR REPLACE FUNCTION edu_write_plan_document() RETURNS trigger LANGUAGE plpgsql AS $$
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
            source_id, review_round, approvals, applied_policy_revision,
            print_snapshot, completed_at, created_by, last_author_id, updated_by, created_at, updated_at, lock_version)
        VALUES (NEW.id, kind, NEW.doc_key, NEW.status, NEW.classroom_id, NEW.team_plan_id, (j->>'theme_id')::bigint,
            (j->>'semester_no')::smallint, NEW.source_doc_id, NEW.review_round, NEW.approvals,
            NEW.applied_policy_revision, NEW.print_snapshot, NEW.completed_at,
            NEW.created_by, NEW.last_author_id, NEW.updated_by, NEW.created_at, NEW.updated_at, NEW.version);
        PERFORM edu_save_history(NEW.id, NEW.history);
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
        review_round = NEW.review_round, approvals = NEW.approvals,
        applied_policy_revision = NEW.applied_policy_revision, print_snapshot = NEW.print_snapshot,
        completed_at = NEW.completed_at, last_author_id = NEW.last_author_id, updated_by = NEW.updated_by,
        updated_at = NEW.updated_at, lock_version = NEW.version
    WHERE id = OLD.id AND lock_version = OLD.version;
    IF NOT FOUND THEN RETURN NULL; END IF;
    PERFORM edu_save_history(OLD.id, NEW.history);
    IF kind = 'THEME' THEN
        UPDATE edu_theme_plans SET content = NEW.content WHERE id = OLD.id;
    ELSIF kind = 'WEEK' THEN
        UPDATE edu_week_plans SET content = NEW.content WHERE id = OLD.id;
    END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION edu_write_day_rows(base edu_day_plan_weeks, weekly_content jsonb) RETURNS void LANGUAGE plpgsql AS $$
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
        INSERT INTO edu_day_plans (id, week_start, day_date, week_plan_id, day_dossier_id, content, week_last_author_id)
        VALUES (row_id, base.week_start, base.week_start + i, week_id, dossier_id, day_content,
            CASE WHEN i = 0 THEN base.last_author_id END)
        ON CONFLICT (id) DO UPDATE SET content = excluded.content, week_last_author_id = excluded.week_last_author_id;
    END LOOP;
END $$;

CREATE OR REPLACE FUNCTION edu_write_week_attachment() RETURNS trigger LANGUAGE plpgsql AS $$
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
            approvals, created_by, last_author_id, updated_by)
        SELECT target_id, 'DAY', left(code, -1) || (target_date - m.week_start), status, classroom_id, team_plan_id,
            theme_id, review_round, approvals, created_by, last_author_id, updated_by
        FROM edu_plan_documents WHERE id = m.id;
        PERFORM edu_save_history(target_id, edu_history(m.id));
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

CREATE OR REPLACE FUNCTION edu_write_age_plan() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    is_team boolean := TG_ARGV[0] = 'TEAM';
    doc_id bigint;
    j jsonb;
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF is_team THEN
            DELETE FROM edu_team_plans WHERE id = OLD.id RETURNING document_id INTO doc_id;
        ELSE
            DELETE FROM edu_year_plans WHERE id = OLD.id RETURNING document_id INTO doc_id;
        END IF;
        IF doc_id IS NULL THEN RETURN NULL; END IF;
        DELETE FROM edu_plan_documents WHERE id = doc_id;
        RETURN OLD;
    END IF;
    j := to_jsonb(NEW);
    IF TG_OP = 'INSERT' THEN
        doc_id := nextval('edu_class_doc_id_seq');
        INSERT INTO edu_plan_documents (id, doc_type, code, status, review_round, approvals, applied_policy_revision,
            print_snapshot, completed_at, created_by, last_author_id, updated_by, created_at,
            updated_at, version_no)
        VALUES (doc_id, TG_ARGV[0], lower(TG_ARGV[0]) || '_' || NEW.id, NEW.status, NEW.review_round, NEW.approvals,
            NEW.applied_policy_revision, NEW.print_snapshot, NEW.completed_at, NEW.created_by,
            NEW.last_author_id, coalesce(NEW.last_author_id, NEW.created_by), NEW.created_at, NEW.updated_at,
            NEW.version_no);
        IF is_team THEN
            INSERT INTO edu_team_plans (id, code, school_year_id, age_group_id, title, description, status, created_by,
                created_at, updated_at, content_revision, last_save_request_id, created_request_id, version_no,
                source_plan_id, disabled, curriculum_source_plan_id, previous_source_plan_id, document_id)
            VALUES (NEW.id, NEW.code, NEW.school_year_id, NEW.age_group_id, NEW.title, NEW.description, NEW.status,
                NEW.created_by, NEW.created_at, NEW.updated_at, NEW.content_revision, NEW.last_save_request_id,
                NEW.created_request_id, NEW.version_no, NEW.source_plan_id, NEW.disabled,
                (j->>'curriculum_source_plan_id')::bigint, (j->>'previous_source_plan_id')::bigint, doc_id);
        ELSE
            INSERT INTO edu_year_plans (id, code, school_year_id, age_group_id, title, description, status, created_by,
                created_at, updated_at, content_revision, last_save_request_id, created_request_id, version_no,
                source_plan_id, disabled, document_id)
            VALUES (NEW.id, NEW.code, NEW.school_year_id, NEW.age_group_id, NEW.title, NEW.description, NEW.status,
                NEW.created_by, NEW.created_at, NEW.updated_at, NEW.content_revision, NEW.last_save_request_id,
                NEW.created_request_id, NEW.version_no, NEW.source_plan_id, NEW.disabled, doc_id);
        END IF;
        RETURN NEW;
    END IF;
    IF is_team THEN
        UPDATE edu_team_plans SET title = NEW.title, description = NEW.description, status = NEW.status,
            updated_at = NEW.updated_at, content_revision = NEW.content_revision,
            last_save_request_id = NEW.last_save_request_id, disabled = NEW.disabled,
            curriculum_source_plan_id = (j->>'curriculum_source_plan_id')::bigint,
            previous_source_plan_id = (j->>'previous_source_plan_id')::bigint
        WHERE id = OLD.id RETURNING document_id INTO doc_id;
    ELSE
        UPDATE edu_year_plans SET title = NEW.title, description = NEW.description, status = NEW.status,
            updated_at = NEW.updated_at, content_revision = NEW.content_revision,
            last_save_request_id = NEW.last_save_request_id, disabled = NEW.disabled
        WHERE id = OLD.id RETURNING document_id INTO doc_id;
    END IF;
    IF doc_id IS NULL THEN RETURN NULL; END IF;
    UPDATE edu_plan_documents SET status = NEW.status, review_round = NEW.review_round, approvals = NEW.approvals,
        applied_policy_revision = NEW.applied_policy_revision,
        print_snapshot = NEW.print_snapshot, completed_at = NEW.completed_at, last_author_id = NEW.last_author_id,
        updated_by = coalesce(NEW.last_author_id, NEW.created_by), updated_at = NEW.updated_at
    WHERE id = doc_id;
    RETURN NEW;
END $$;

ALTER TABLE edu_plan_documents DROP COLUMN history, DROP COLUMN sign_chain, DROP COLUMN completion_policy;
