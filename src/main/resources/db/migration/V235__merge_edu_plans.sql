-- Gộp kế hoạch năm học + kế hoạch tổ vào edu_plans (Tiền duyệt 07/12/2026, bản vẽ tab 11).
-- Bảng con dùng 1 cột plan_id; lượt duyệt sang bảng edu_plan_approvals; completion_policy sang 2 cột mảng;
-- edu_plan_defaults sang 2 cột của edu_settings.

-- 1. Bảng con: 2 cột khóa → plan_id (DROP COLUMN CASCADE bỏ luôn FK/unique/check/index cũ dựa trên 2 cột)
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['edu_breaks', 'edu_themes', 'edu_plan_branch_templates', 'edu_plan_sub_domains',
            'edu_plan_expected_results', 'edu_plan_goals', 'edu_plan_events', 'edu_document_authors'] LOOP
        EXECUTE format('ALTER TABLE %I ADD COLUMN plan_id BIGINT', t);
        EXECUTE format('UPDATE %I SET plan_id = COALESCE(school_year_plan_id, team_plan_id)', t);
        EXECUTE format('ALTER TABLE %I DROP COLUMN school_year_plan_id CASCADE, DROP COLUMN team_plan_id CASCADE', t);
    END LOOP;
END $$;

-- 2. Kế hoạch năm học thành edu_plans, chép kế hoạch tổ vào (id chung sequence edu_plan_id_seq nên không trùng)
ALTER TABLE edu_year_plans RENAME TO edu_plans;
ALTER TABLE edu_plans
    ADD COLUMN plan_level VARCHAR(20) NOT NULL DEFAULT 'SCHOOL_YEAR',
    ADD COLUMN curriculum_source_plan_id BIGINT,
    ADD COLUMN previous_source_plan_id BIGINT,
    ADD COLUMN legacy_team_without_source BOOLEAN NOT NULL DEFAULT FALSE;
DROP INDEX uq_edu_year_plan_version;
DROP INDEX uq_edu_year_plan_open;
DROP INDEX uq_edu_year_plan_active_code;
ALTER TABLE edu_plans DROP CONSTRAINT uq_edu_year_plan_create_request;

INSERT INTO edu_plans (id, code, school_year_id, age_group_id, title, description, status, owner_id, owner_title,
    sent_by, sent_at, issued_by, issued_at, created_at, updated_at, content_revision, last_save_request_id,
    created_request_id, version_no, source_plan_id, review_round, approvals, applied_policy_revision,
    completion_policy, print_snapshot, published_by, completion_mode, completed_at, author_tracking_since,
    author_coverage, disabled, plan_level, curriculum_source_plan_id, previous_source_plan_id,
    legacy_team_without_source)
SELECT id, code, school_year_id, age_group_id, title, description, status, owner_id, owner_title,
    sent_by, sent_at, issued_by, issued_at, created_at, updated_at, content_revision, last_save_request_id,
    created_request_id, version_no, source_plan_id, review_round, approvals, applied_policy_revision,
    completion_policy, print_snapshot, published_by, completion_mode, completed_at, author_tracking_since,
    author_coverage, disabled, 'TEAM', curriculum_source_plan_id, previous_source_plan_id,
    legacy_team_without_source
FROM edu_team_plans;

ALTER TABLE edu_plans ALTER COLUMN plan_level DROP DEFAULT;
ALTER TABLE edu_class_docs DROP CONSTRAINT fk_edu_class_docs_year_plan_team;
ALTER TABLE edu_team_review_items
    DROP CONSTRAINT edu_team_review_items_team_plan_id_fkey,
    DROP CONSTRAINT edu_team_review_items_source_plan_id_fkey;
DROP TABLE edu_team_plans CASCADE;

ALTER TABLE edu_plans RENAME CONSTRAINT edu_year_plans_pkey TO edu_plans_pkey;
CREATE UNIQUE INDEX uq_edu_plans_version ON edu_plans (plan_level, school_year_id, age_group_id, version_no)
    WHERE disabled = FALSE;
CREATE UNIQUE INDEX uq_edu_plans_open ON edu_plans (plan_level, school_year_id, age_group_id)
    WHERE status <> 'APPROVED' AND disabled = FALSE;
CREATE UNIQUE INDEX uq_edu_plans_active_code ON edu_plans (code) WHERE disabled = FALSE;
ALTER TABLE edu_plans ADD CONSTRAINT uq_edu_plans_create_request UNIQUE (owner_id, created_request_id);
CREATE INDEX idx_edu_plans_curriculum_source ON edu_plans (curriculum_source_plan_id);
ALTER TABLE edu_plans
    ADD CONSTRAINT ck_edu_plans_level CHECK (plan_level IN ('SCHOOL_YEAR', 'TEAM')),
    -- Chỉ kế hoạch tổ có nguồn (EDU-91): tổ thiếu nguồn phải đánh dấu dữ liệu cũ
    ADD CONSTRAINT ck_edu_plans_source CHECK (
        (plan_level = 'SCHOOL_YEAR' AND curriculum_source_plan_id IS NULL AND previous_source_plan_id IS NULL
            AND NOT legacy_team_without_source)
        OR (plan_level = 'TEAM' AND (legacy_team_without_source = (curriculum_source_plan_id IS NULL)))),
    ADD CONSTRAINT fk_edu_plans_curriculum_source FOREIGN KEY (curriculum_source_plan_id) REFERENCES edu_plans (id),
    ADD CONSTRAINT fk_edu_plans_previous_source FOREIGN KEY (previous_source_plan_id) REFERENCES edu_plans (id);

ALTER TABLE edu_class_docs ADD CONSTRAINT fk_edu_class_docs_plan
    FOREIGN KEY (team_plan_id) REFERENCES edu_plans (id) ON DELETE CASCADE;
ALTER TABLE edu_team_review_items
    ADD CONSTRAINT fk_edu_team_review_items_plan FOREIGN KEY (team_plan_id) REFERENCES edu_plans (id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_edu_team_review_items_source FOREIGN KEY (source_plan_id) REFERENCES edu_plans (id);

-- 3. Khóa và chỉ mục mới của bảng con
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['edu_breaks', 'edu_themes', 'edu_plan_branch_templates', 'edu_plan_sub_domains',
            'edu_plan_expected_results', 'edu_plan_goals', 'edu_plan_events', 'edu_document_authors'] LOOP
        EXECUTE format('ALTER TABLE %I ADD CONSTRAINT %I FOREIGN KEY (plan_id) REFERENCES edu_plans (id) ON DELETE CASCADE',
            t, 'fk_' || t || '_plan');
        EXECUTE format('CREATE INDEX %I ON %I (plan_id)', 'idx_' || t || '_plan', t);
        IF t <> 'edu_document_authors' THEN
            EXECUTE format('ALTER TABLE %I ALTER COLUMN plan_id SET NOT NULL', t);
        END IF;
    END LOOP;
END $$;

ALTER TABLE edu_document_authors
    ADD CONSTRAINT ck_edu_document_authors_owner CHECK (num_nonnulls(plan_id, class_doc_id) = 1);
CREATE UNIQUE INDEX uq_edu_document_authors_plan ON edu_document_authors (plan_id, user_id) WHERE plan_id IS NOT NULL;

ALTER TABLE edu_themes ADD CONSTRAINT uq_edu_themes_plan_id UNIQUE (plan_id, id);
ALTER TABLE edu_plan_branch_templates ADD CONSTRAINT fk_edu_template_theme
    FOREIGN KEY (plan_id, theme_id) REFERENCES edu_themes (plan_id, id) ON DELETE CASCADE;
CREATE INDEX idx_edu_templates_plan_theme ON edu_plan_branch_templates (plan_id, theme_id, sort_order);

ALTER TABLE edu_plan_sub_domains ADD CONSTRAINT uq_edu_plan_sub_domains_plan UNIQUE (id, plan_id, domain_id);
CREATE INDEX idx_edu_plan_sub_domains_plan_domain ON edu_plan_sub_domains (plan_id, domain_id, sort_order);

ALTER TABLE edu_plan_expected_results
    ADD CONSTRAINT uq_edu_plan_expected_results_plan UNIQUE (id, plan_id, domain_id, sub_domain_key),
    ADD CONSTRAINT fk_edu_plan_expected_results_sub_domain FOREIGN KEY (sub_domain_id, plan_id, domain_id)
        REFERENCES edu_plan_sub_domains (id, plan_id, domain_id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED;
CREATE INDEX idx_edu_plan_expected_results_plan_domain ON edu_plan_expected_results (plan_id, domain_id, sort_order);

ALTER TABLE edu_plan_goals
    ADD CONSTRAINT fk_edu_plan_goals_expected_result FOREIGN KEY (expected_result_id, plan_id, domain_id, sub_domain_key)
        REFERENCES edu_plan_expected_results (id, plan_id, domain_id, sub_domain_key)
        ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED,
    ADD CONSTRAINT fk_edu_plan_goals_sub_domain FOREIGN KEY (sub_domain_id, plan_id, domain_id)
        REFERENCES edu_plan_sub_domains (id, plan_id, domain_id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED;
CREATE INDEX idx_edu_plan_goals_plan_domain ON edu_plan_goals (plan_id, domain_id, sort_order);

-- 4. Lượt duyệt: JSON → bảng
CREATE TABLE edu_plan_approvals (
    plan_id BIGINT NOT NULL REFERENCES edu_plans (id) ON DELETE CASCADE,
    sort_order INTEGER NOT NULL,
    user_id BIGINT REFERENCES user_accounts (id),
    approver_name VARCHAR(150),
    role_key VARCHAR(30),
    round INTEGER NOT NULL,
    note TEXT,
    approved_at TIMESTAMPTZ,
    PRIMARY KEY (plan_id, sort_order)
);
INSERT INTO edu_plan_approvals (plan_id, sort_order, user_id, approver_name, role_key, round, note, approved_at)
SELECT p.id, a.ord - 1,
       CASE WHEN EXISTS (SELECT 1 FROM user_accounts u WHERE u.id = (a.v ->> 'userId')::bigint)
            THEN (a.v ->> 'userId')::bigint END,
       a.v ->> 'name', a.v ->> 'roleKey', COALESCE((a.v ->> 'round')::int, 0), a.v ->> 'note',
       (a.v ->> 'at')::timestamptz
FROM edu_plans p CROSS JOIN LATERAL jsonb_array_elements(p.approvals) WITH ORDINALITY AS a(v, ord);

-- 5. completion_policy JSON → 2 cột mảng vai trò
ALTER TABLE edu_plans ADD COLUMN creator_roles VARCHAR(30)[], ADD COLUMN reviewer_roles VARCHAR(30)[];
UPDATE edu_plans SET
    creator_roles = ARRAY(SELECT jsonb_array_elements_text(completion_policy -> 'creators')),
    reviewer_roles = ARRAY(SELECT jsonb_array_elements_text(completion_policy -> 'reviewers'))
WHERE completion_policy IS NOT NULL AND jsonb_typeof(completion_policy) = 'object';
ALTER TABLE edu_plans DROP COLUMN approvals, DROP COLUMN completion_policy;

-- 6. edu_plan_defaults → 2 cột của edu_settings
ALTER TABLE edu_settings ADD COLUMN config_reset JSONB, ADD COLUMN day_template JSONB;
UPDATE edu_settings s SET
    config_reset = (SELECT value FROM edu_plan_defaults WHERE key = 'config_reset'),
    day_template = (SELECT value FROM edu_plan_defaults WHERE key = 'day_template')
WHERE s.id = 1;
DROP TABLE edu_plan_defaults;
