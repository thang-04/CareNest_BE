-- FEAT-185 phương án A (Tiền duyệt 08/12/2026, chọn cách 1 ngày 09/12/2026): mỗi loại tài liệu lớp một bảng, bỏ edu_class_docs.
-- Mỗi bảng giữ classroom_id + team_plan_id để truy vấn theo lớp; cột riêng (theme_id, week_start, semester_no) NOT NULL đúng bảng.
-- Giữ id cũ qua một sequence chung để API, liên kết cũ không đổi id.

ALTER SEQUENCE edu_class_docs_id_seq OWNED BY NONE;
ALTER SEQUENCE edu_class_docs_id_seq RENAME TO edu_class_doc_id_seq;

DO $$
DECLARE
    t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY['edu_branch_calendars', 'edu_semester_packages', 'edu_theme_plans',
                             'edu_week_plans', 'edu_day_dossiers', 'edu_day_plans'] LOOP
        EXECUTE format($f$
            CREATE TABLE %1$I (
                id                      BIGINT PRIMARY KEY DEFAULT nextval('edu_class_doc_id_seq'),
                doc_key                 VARCHAR(80) NOT NULL CONSTRAINT %2$I UNIQUE,
                classroom_id            BIGINT NOT NULL REFERENCES classrooms (id),
                team_plan_id            BIGINT NOT NULL REFERENCES edu_team_plans (id) ON DELETE CASCADE,
                status                  VARCHAR(20) NOT NULL DEFAULT 'DRAFT'
                                        CHECK (status IN ('DRAFT', 'REVIEW', 'APPROVED')),
                content                 JSONB NOT NULL DEFAULT '{}' CHECK (jsonb_typeof(content) = 'object'),
                approvals               JSONB NOT NULL DEFAULT '[]' CHECK (jsonb_typeof(approvals) = 'array'),
                history                 JSONB NOT NULL DEFAULT '[]' CHECK (jsonb_typeof(history) = 'array'),
                sign_chain              JSONB CHECK (sign_chain IS NULL OR jsonb_typeof(sign_chain) = 'array'),
                source_doc_id           BIGINT REFERENCES %1$I (id) ON DELETE SET NULL,
                review_round            INTEGER NOT NULL DEFAULT 0,
                applied_policy_revision BIGINT,
                completion_policy       JSONB,
                print_snapshot          JSONB,
                completed_at            TIMESTAMPTZ,
                created_by              BIGINT NOT NULL REFERENCES user_accounts (id),
                last_author_id          BIGINT REFERENCES user_accounts (id),
                updated_by              BIGINT NOT NULL REFERENCES user_accounts (id),
                created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
                updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
                version                 BIGINT NOT NULL DEFAULT 0
            )$f$, t, 'uq_' || t || '_doc_key');
        EXECUTE format('CREATE INDEX %I ON %I (team_plan_id)', 'idx_' || t || '_team_plan', t);
    END LOOP;
END $$;

ALTER TABLE edu_branch_calendars
    ADD CONSTRAINT uq_edu_branch_calendars_class UNIQUE (classroom_id, team_plan_id);

ALTER TABLE edu_semester_packages
    ADD COLUMN semester_no SMALLINT NOT NULL CHECK (semester_no IN (1, 2)),
    ADD CONSTRAINT uq_edu_semester_packages_class UNIQUE (classroom_id, team_plan_id, semester_no);

ALTER TABLE edu_theme_plans
    ADD COLUMN theme_id BIGINT NOT NULL REFERENCES edu_themes (id),
    ADD CONSTRAINT uq_edu_theme_plans_class UNIQUE (classroom_id, team_plan_id, theme_id);

ALTER TABLE edu_day_dossiers
    ADD COLUMN theme_id BIGINT NOT NULL REFERENCES edu_themes (id),
    ADD CONSTRAINT uq_edu_day_dossiers_class UNIQUE (classroom_id, team_plan_id, theme_id);

ALTER TABLE edu_week_plans
    ADD COLUMN theme_id BIGINT NOT NULL REFERENCES edu_themes (id),
    ADD COLUMN week_start DATE NOT NULL CHECK (EXTRACT(ISODOW FROM week_start) = 1),
    ADD CONSTRAINT uq_edu_week_plans_class UNIQUE (classroom_id, team_plan_id, theme_id, week_start);

ALTER TABLE edu_day_plans
    ADD COLUMN theme_id BIGINT NOT NULL REFERENCES edu_themes (id),
    ADD COLUMN week_start DATE NOT NULL CHECK (EXTRACT(ISODOW FROM week_start) = 1),
    ADD CONSTRAINT uq_edu_day_plans_class UNIQUE (classroom_id, team_plan_id, theme_id, week_start);

-- Chép dữ liệu (môi trường còn dữ liệu); bản nguồn chỉ giữ khi cùng loại
DO $$
DECLARE
    m TEXT[];
    common TEXT := 'id, doc_key, classroom_id, team_plan_id, status, content, approvals, history, sign_chain, '
        'review_round, applied_policy_revision, completion_policy, print_snapshot, completed_at, created_by, '
        'last_author_id, updated_by, created_at, updated_at, version';
BEGIN
    FOREACH m SLICE 1 IN ARRAY ARRAY[
            ['edu_branch_calendars', 'branch', ''],
            ['edu_semester_packages', 'semester', ', semester_no'],
            ['edu_theme_plans', 'theme', ', theme_id'],
            ['edu_day_dossiers', 'dossier', ', theme_id'],
            ['edu_week_plans', 'week', ', theme_id, week_start'],
            ['edu_day_plans', 'day', ', theme_id, week_start']] LOOP
        EXECUTE format(
            'INSERT INTO %1$I (%2$s%3$s, source_doc_id) SELECT %2$s%3$s, '
            || '(SELECT s.id FROM edu_class_docs s WHERE s.id = d.source_doc_id AND s.kind = d.kind) '
            || 'FROM edu_class_docs d WHERE d.kind = %4$L ORDER BY d.id',
            m[1], common, m[3], m[2]);
    END LOOP;
END $$;

-- Bản phát hành chỉ của gói học kỳ hoặc hồ sơ giáo án ngày
ALTER TABLE edu_class_doc_releases
    ADD COLUMN semester_package_id BIGINT REFERENCES edu_semester_packages (id),
    ADD COLUMN day_dossier_id BIGINT REFERENCES edu_day_dossiers (id);
UPDATE edu_class_doc_releases r SET
    semester_package_id = (SELECT p.id FROM edu_semester_packages p WHERE p.id = r.class_doc_id),
    day_dossier_id = (SELECT s.id FROM edu_day_dossiers s WHERE s.id = r.class_doc_id);
ALTER TABLE edu_class_doc_releases
    DROP COLUMN class_doc_id,
    ADD CONSTRAINT ck_edu_class_doc_releases_owner CHECK (num_nonnulls(semester_package_id, day_dossier_id) = 1),
    ADD CONSTRAINT uq_edu_class_doc_releases_semester UNIQUE (semester_package_id, dossier_version),
    ADD CONSTRAINT uq_edu_class_doc_releases_dossier UNIQUE (day_dossier_id, dossier_version);

-- EDU-81: học liệu chỉ gắn vào giáo án ngày
ALTER TABLE edu_resource_attachments ADD COLUMN day_plan_id BIGINT REFERENCES edu_day_plans (id) ON DELETE CASCADE;
UPDATE edu_resource_attachments a SET day_plan_id = a.class_doc_id;
ALTER TABLE edu_resource_attachments
    DROP COLUMN class_doc_id,
    ALTER COLUMN day_plan_id SET NOT NULL,
    ADD CONSTRAINT uq_resource_attachment UNIQUE (day_plan_id, activity_key, item_id);

-- EDU-19: kết quả hoạt động ghi theo kế hoạch tuần đã ban hành
ALTER TABLE daily_activity_results ADD COLUMN week_plan_id BIGINT REFERENCES edu_week_plans (id);
UPDATE daily_activity_results r SET week_plan_id = r.class_doc_id;
ALTER TABLE daily_activity_results
    DROP COLUMN class_doc_id,
    ALTER COLUMN week_plan_id SET NOT NULL;

DROP TABLE edu_class_docs;
