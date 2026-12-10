-- Giai đoạn 4: gửi duyệt của kế hoạch năm, tổ lưu chung ở edu_plan_documents. Giữ nguyên dữ liệu và ID kế hoạch.
-- Bảng năm/tổ thêm document_id; status giữ lại ở bảng vì ràng buộc "mỗi nhóm tuổi một bản đang soạn" dùng nó.

-- 1. Bảng chung nhận thêm 2 loại, không bắt buộc lớp.
ALTER TABLE edu_plan_documents
    ALTER COLUMN classroom_id DROP NOT NULL,
    ALTER COLUMN team_plan_id DROP NOT NULL,
    DROP CONSTRAINT edu_plan_documents_doc_type_check,
    DROP CONSTRAINT ck_edu_plan_documents_scope;
ALTER TABLE edu_plan_documents
    ADD CONSTRAINT edu_plan_documents_doc_type_check
        CHECK (doc_type IN ('SEMESTER', 'THEME', 'WEEK', 'DOSSIER', 'DAY', 'RELEASE', 'YEAR', 'TEAM')),
    ADD CONSTRAINT ck_edu_plan_documents_scope CHECK (
        CASE
            WHEN doc_type IN ('YEAR', 'TEAM') THEN
                classroom_id IS NULL AND team_plan_id IS NULL AND theme_id IS NULL AND semester_no IS NULL
            WHEN classroom_id IS NULL OR team_plan_id IS NULL THEN FALSE
            WHEN doc_type = 'RELEASE' THEN source_id IS NOT NULL AND completed_at IS NOT NULL AND print_snapshot IS NOT NULL
            WHEN doc_type = 'SEMESTER' THEN semester_no IS NOT NULL AND theme_id IS NULL
            ELSE semester_no IS NULL AND theme_id IS NOT NULL
        END);

-- 2. Mỗi kế hoạch năm/tổ có một dòng ở bảng chung.
ALTER TABLE edu_year_plans ADD COLUMN document_id BIGINT;
ALTER TABLE edu_team_plans ADD COLUMN document_id BIGINT;
UPDATE edu_year_plans SET document_id = nextval('edu_class_doc_id_seq');
UPDATE edu_team_plans SET document_id = nextval('edu_class_doc_id_seq');

DO $$
DECLARE
    m TEXT[];
BEGIN
    FOREACH m SLICE 1 IN ARRAY ARRAY[['edu_year_plans', 'YEAR', 'year_'], ['edu_team_plans', 'TEAM', 'team_']] LOOP
        EXECUTE format(
            'INSERT INTO edu_plan_documents (id, doc_type, code, status, review_round, approvals, '
            'applied_policy_revision, completion_policy, print_snapshot, completed_at, created_by, last_author_id, '
            'updated_by, created_at, updated_at, version_no) '
            'SELECT document_id, %L, %L || id, status, review_round, approvals, applied_policy_revision, '
            'completion_policy, print_snapshot, completed_at, created_by, last_author_id, '
            'coalesce(last_author_id, created_by), created_at, updated_at, version_no FROM %I', m[2], m[3], m[1]);
    END LOOP;
END $$;

SET CONSTRAINTS ALL IMMEDIATE;

ALTER TABLE edu_year_plans
    ALTER COLUMN document_id SET NOT NULL,
    ADD CONSTRAINT uq_edu_year_plans_document UNIQUE (document_id),
    ADD CONSTRAINT fk_edu_year_plans_document FOREIGN KEY (document_id) REFERENCES edu_plan_documents (id),
    DROP COLUMN review_round, DROP COLUMN approvals, DROP COLUMN applied_policy_revision,
    DROP COLUMN completion_policy, DROP COLUMN print_snapshot, DROP COLUMN completed_at, DROP COLUMN last_author_id;
-- D17: mọi kế hoạch tổ đều có kế hoạch năm nguồn (EDU-91)
ALTER TABLE edu_team_plans
    ALTER COLUMN document_id SET NOT NULL,
    ADD CONSTRAINT uq_edu_team_plans_document UNIQUE (document_id),
    ADD CONSTRAINT fk_edu_team_plans_document FOREIGN KEY (document_id) REFERENCES edu_plan_documents (id),
    DROP CONSTRAINT ck_edu_team_plan_source,
    DROP COLUMN legacy_team_without_source,
    ALTER COLUMN curriculum_source_plan_id SET NOT NULL,
    DROP COLUMN review_round, DROP COLUMN approvals, DROP COLUMN applied_policy_revision,
    DROP COLUMN completion_policy, DROP COLUMN print_snapshot, DROP COLUMN completed_at, DROP COLUMN last_author_id;

-- 3. View giữ hình dạng cũ cho ứng dụng.
CREATE VIEW edu_year_plan_docs AS
SELECT p.id, p.code, p.school_year_id, p.age_group_id, p.title, p.description, p.status, p.created_by, p.created_at,
    p.updated_at, p.content_revision, p.last_save_request_id, p.created_request_id, p.version_no, p.source_plan_id,
    p.disabled, d.review_round, d.approvals, d.applied_policy_revision, d.completion_policy, d.print_snapshot,
    d.completed_at, d.last_author_id
FROM edu_year_plans p JOIN edu_plan_documents d ON d.id = p.document_id;

CREATE VIEW edu_team_plan_docs AS
SELECT p.id, p.code, p.school_year_id, p.age_group_id, p.title, p.description, p.status, p.created_by, p.created_at,
    p.updated_at, p.content_revision, p.last_save_request_id, p.created_request_id, p.version_no, p.source_plan_id,
    p.disabled, d.review_round, d.approvals, d.applied_policy_revision, d.completion_policy, d.print_snapshot,
    d.completed_at, d.last_author_id, p.curriculum_source_plan_id, p.previous_source_plan_id,
    FALSE AS legacy_team_without_source
FROM edu_team_plans p JOIN edu_plan_documents d ON d.id = p.document_id;

CREATE FUNCTION edu_write_age_plan() RETURNS trigger LANGUAGE plpgsql AS $$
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
            completion_policy, print_snapshot, completed_at, created_by, last_author_id, updated_by, created_at,
            updated_at, version_no)
        VALUES (doc_id, TG_ARGV[0], lower(TG_ARGV[0]) || '_' || NEW.id, NEW.status, NEW.review_round, NEW.approvals,
            NEW.applied_policy_revision, NEW.completion_policy, NEW.print_snapshot, NEW.completed_at, NEW.created_by,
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
        applied_policy_revision = NEW.applied_policy_revision, completion_policy = NEW.completion_policy,
        print_snapshot = NEW.print_snapshot, completed_at = NEW.completed_at, last_author_id = NEW.last_author_id,
        updated_by = coalesce(NEW.last_author_id, NEW.created_by), updated_at = NEW.updated_at
    WHERE id = doc_id;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_edu_year_plan_docs_write INSTEAD OF INSERT OR UPDATE OR DELETE ON edu_year_plan_docs
    FOR EACH ROW EXECUTE FUNCTION edu_write_age_plan('YEAR');
CREATE TRIGGER trg_edu_team_plan_docs_write INSTEAD OF INSERT OR UPDATE OR DELETE ON edu_team_plan_docs
    FOR EACH ROW EXECUTE FUNCTION edu_write_age_plan('TEAM');

DO $$
DECLARE
    v TEXT;
BEGIN
    FOREACH v IN ARRAY ARRAY['edu_year_plan_docs', 'edu_team_plan_docs'] LOOP
        EXECUTE format('ALTER VIEW %I ALTER COLUMN id SET DEFAULT nextval(''edu_plan_id_seq'')', v);
        EXECUTE format('ALTER VIEW %I ALTER COLUMN description SET DEFAULT ''''', v);
        EXECUTE format('ALTER VIEW %I ALTER COLUMN content_revision SET DEFAULT 0', v);
        EXECUTE format('ALTER VIEW %I ALTER COLUMN version_no SET DEFAULT 1', v);
        EXECUTE format('ALTER VIEW %I ALTER COLUMN review_round SET DEFAULT 0', v);
        EXECUTE format('ALTER VIEW %I ALTER COLUMN approvals SET DEFAULT ''[]''', v);
        EXECUTE format('ALTER VIEW %I ALTER COLUMN disabled SET DEFAULT FALSE', v);
        EXECUTE format('ALTER VIEW %I ALTER COLUMN created_at SET DEFAULT now()', v);
        EXECUTE format('ALTER VIEW %I ALTER COLUMN updated_at SET DEFAULT now()', v);
    END LOOP;
END $$;
