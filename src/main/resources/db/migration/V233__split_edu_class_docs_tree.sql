-- BE-FEAT-185 (Tiền duyệt 05/12/2026, plan docs/plans/active/2026-12-05-split-class-docs.md):
-- edu_class_docs thành bảng định danh + cột chung (trạng thái, nội dung, duyệt), khóa riêng từng loại xuống 6 bảng con
-- nối cây cha–con như V35. Giữ nguyên ID và doc_key nên FK ngoài, bản ban hành và API không đổi.

-- 0. Dữ liệu phải đặt được vào cây; lệch thì dừng, không đoán
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM edu_class_docs WHERE school_year_plan_id IS NOT NULL OR team_plan_id IS NULL) THEN
        RAISE EXCEPTION 'edu_class_docs: còn tài liệu không thuộc kế hoạch tổ';
    END IF;
    IF EXISTS (SELECT 1 FROM edu_class_docs w WHERE w.kind = 'week' AND NOT EXISTS (
            SELECT 1 FROM edu_class_docs t WHERE t.kind = 'theme' AND t.classroom_id = w.classroom_id
              AND t.team_plan_id = w.team_plan_id AND t.theme_id = w.theme_id)) THEN
        RAISE EXCEPTION 'edu_class_docs: kế hoạch tuần thiếu kế hoạch chủ đề';
    END IF;
    IF EXISTS (SELECT 1 FROM edu_class_docs d WHERE d.kind = 'day' AND NOT EXISTS (
            SELECT 1 FROM edu_class_docs s WHERE s.kind = 'dossier' AND s.classroom_id = d.classroom_id
              AND s.team_plan_id = d.team_plan_id AND s.theme_id = d.theme_id)) THEN
        RAISE EXCEPTION 'edu_class_docs: giáo án ngày thiếu kế hoạch giáo dục ngày';
    END IF;
    IF EXISTS (SELECT 1 FROM edu_class_docs WHERE duration_policy_snapshot IS NOT NULL AND kind <> 'branch') THEN
        RAISE EXCEPTION 'edu_class_docs: duration_policy_snapshot ngoài lịch nhánh';
    END IF;
END $$;

CREATE TEMP TABLE v233_before ON COMMIT DROP AS
SELECT id, kind, classroom_id, team_plan_id, theme_id, week_start, semester_no, duration_policy_snapshot::text AS dps
FROM edu_class_docs;

-- 1. Bảng định danh: đích FK ghép để dòng con không lệch loại/lớp/kế hoạch
ALTER TABLE edu_class_docs ALTER COLUMN team_plan_id SET NOT NULL;
ALTER TABLE edu_class_docs ADD CONSTRAINT uq_edu_class_docs_identity UNIQUE (id, kind, classroom_id, team_plan_id);

-- 2. Sáu bảng con (id = id bảng định danh). ON UPDATE CASCADE: đổi lớp/kế hoạch ở bảng định danh vẫn được như trước;
-- FK chủ đề kiểm cuối giao dịch vì xóa kế hoạch tổ xóa chủ đề và tài liệu lớp qua hai nhánh CASCADE khác độ sâu
CREATE TABLE edu_class_semester_plans (
    id           BIGINT      PRIMARY KEY,
    kind         VARCHAR(10) NOT NULL DEFAULT 'semester' CHECK (kind = 'semester'),
    classroom_id BIGINT      NOT NULL,
    team_plan_id BIGINT      NOT NULL,
    semester_no  SMALLINT    NOT NULL CHECK (semester_no IN (1, 2)),
    CONSTRAINT fk_edu_class_semester_plans_doc FOREIGN KEY (id, kind, classroom_id, team_plan_id)
        REFERENCES edu_class_docs (id, kind, classroom_id, team_plan_id) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT uq_edu_class_semester_plans UNIQUE (classroom_id, team_plan_id, semester_no)
);

CREATE TABLE edu_class_branch_calendars (
    id                       BIGINT      PRIMARY KEY,
    kind                     VARCHAR(10) NOT NULL DEFAULT 'branch' CHECK (kind = 'branch'),
    classroom_id             BIGINT      NOT NULL,
    team_plan_id             BIGINT      NOT NULL,
    duration_policy_snapshot JSONB,
    CONSTRAINT fk_edu_class_branch_calendars_doc FOREIGN KEY (id, kind, classroom_id, team_plan_id)
        REFERENCES edu_class_docs (id, kind, classroom_id, team_plan_id) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT uq_edu_class_branch_calendars UNIQUE (classroom_id, team_plan_id)
);

CREATE TABLE edu_class_theme_plans (
    id           BIGINT      PRIMARY KEY,
    kind         VARCHAR(10) NOT NULL DEFAULT 'theme' CHECK (kind = 'theme'),
    classroom_id BIGINT      NOT NULL,
    team_plan_id BIGINT      NOT NULL,
    theme_id     BIGINT      NOT NULL REFERENCES edu_themes (id) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT fk_edu_class_theme_plans_doc FOREIGN KEY (id, kind, classroom_id, team_plan_id)
        REFERENCES edu_class_docs (id, kind, classroom_id, team_plan_id) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT uq_edu_class_theme_plans UNIQUE (classroom_id, team_plan_id, theme_id)
);

-- Kế hoạch tuần là con của kế hoạch chủ đề (EDU-64: lưu kế hoạch chủ đề trước, mã 7111)
CREATE TABLE edu_class_week_plans (
    id           BIGINT      PRIMARY KEY,
    kind         VARCHAR(10) NOT NULL DEFAULT 'week' CHECK (kind = 'week'),
    classroom_id BIGINT      NOT NULL,
    team_plan_id BIGINT      NOT NULL,
    theme_id     BIGINT      NOT NULL,
    week_start   DATE        NOT NULL CHECK (EXTRACT(ISODOW FROM week_start) = 1),
    CONSTRAINT fk_edu_class_week_plans_doc FOREIGN KEY (id, kind, classroom_id, team_plan_id)
        REFERENCES edu_class_docs (id, kind, classroom_id, team_plan_id) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_edu_class_week_plans_theme_plan FOREIGN KEY (classroom_id, team_plan_id, theme_id)
        REFERENCES edu_class_theme_plans (classroom_id, team_plan_id, theme_id) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT uq_edu_class_week_plans UNIQUE (classroom_id, team_plan_id, theme_id, week_start)
);

CREATE TABLE edu_class_day_dossiers (
    id           BIGINT      PRIMARY KEY,
    kind         VARCHAR(10) NOT NULL DEFAULT 'dossier' CHECK (kind = 'dossier'),
    classroom_id BIGINT      NOT NULL,
    team_plan_id BIGINT      NOT NULL,
    theme_id     BIGINT      NOT NULL REFERENCES edu_themes (id) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT fk_edu_class_day_dossiers_doc FOREIGN KEY (id, kind, classroom_id, team_plan_id)
        REFERENCES edu_class_docs (id, kind, classroom_id, team_plan_id) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT uq_edu_class_day_dossiers UNIQUE (classroom_id, team_plan_id, theme_id)
);

-- Giáo án ngày là con của kế hoạch giáo dục ngày; hồ sơ tạo cùng giao dịch lưu (ensureRoots) nên FK kiểm lúc commit
CREATE TABLE edu_class_day_plans (
    id           BIGINT      PRIMARY KEY,
    kind         VARCHAR(10) NOT NULL DEFAULT 'day' CHECK (kind = 'day'),
    classroom_id BIGINT      NOT NULL,
    team_plan_id BIGINT      NOT NULL,
    theme_id     BIGINT      NOT NULL,
    week_start   DATE        NOT NULL CHECK (EXTRACT(ISODOW FROM week_start) = 1),
    CONSTRAINT fk_edu_class_day_plans_doc FOREIGN KEY (id, kind, classroom_id, team_plan_id)
        REFERENCES edu_class_docs (id, kind, classroom_id, team_plan_id) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_edu_class_day_plans_dossier FOREIGN KEY (classroom_id, team_plan_id, theme_id)
        REFERENCES edu_class_day_dossiers (classroom_id, team_plan_id, theme_id) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT uq_edu_class_day_plans UNIQUE (classroom_id, team_plan_id, theme_id, week_start)
);

-- 3. Chuyển dữ liệu, giữ ID
INSERT INTO edu_class_semester_plans (id, classroom_id, team_plan_id, semester_no)
SELECT id, classroom_id, team_plan_id, semester_no FROM edu_class_docs WHERE kind = 'semester';
INSERT INTO edu_class_branch_calendars (id, classroom_id, team_plan_id, duration_policy_snapshot)
SELECT id, classroom_id, team_plan_id, duration_policy_snapshot FROM edu_class_docs WHERE kind = 'branch';
INSERT INTO edu_class_theme_plans (id, classroom_id, team_plan_id, theme_id)
SELECT id, classroom_id, team_plan_id, theme_id FROM edu_class_docs WHERE kind = 'theme';
INSERT INTO edu_class_week_plans (id, classroom_id, team_plan_id, theme_id, week_start)
SELECT id, classroom_id, team_plan_id, theme_id, week_start FROM edu_class_docs WHERE kind = 'week';
INSERT INTO edu_class_day_dossiers (id, classroom_id, team_plan_id, theme_id)
SELECT id, classroom_id, team_plan_id, theme_id FROM edu_class_docs WHERE kind = 'dossier';
INSERT INTO edu_class_day_plans (id, classroom_id, team_plan_id, theme_id, week_start)
SELECT id, classroom_id, team_plan_id, theme_id, week_start FROM edu_class_docs WHERE kind = 'day';

-- 4. Dựng lại dạng cũ từ cây, khác bản chụp dù 1 dòng thì dừng
DO $$
DECLARE diff BIGINT;
BEGIN
    WITH rebuilt AS (
        SELECT d.id, d.kind, d.classroom_id, d.team_plan_id,
               COALESCE(t.theme_id, w.theme_id, s.theme_id, y.theme_id) AS theme_id,
               COALESCE(w.week_start, y.week_start) AS week_start,
               p.semester_no,
               b.duration_policy_snapshot::text AS dps
        FROM edu_class_docs d
        LEFT JOIN edu_class_semester_plans p ON p.id = d.id
        LEFT JOIN edu_class_branch_calendars b ON b.id = d.id
        LEFT JOIN edu_class_theme_plans t ON t.id = d.id
        LEFT JOIN edu_class_week_plans w ON w.id = d.id
        LEFT JOIN edu_class_day_dossiers s ON s.id = d.id
        LEFT JOIN edu_class_day_plans y ON y.id = d.id)
    SELECT count(*) INTO diff FROM (
        (SELECT * FROM v233_before EXCEPT ALL SELECT * FROM rebuilt)
        UNION ALL
        (SELECT * FROM rebuilt EXCEPT ALL SELECT * FROM v233_before)) x;
    IF diff <> 0 THEN
        RAISE EXCEPTION 'edu_class_docs: % dòng khác sau khi tách', diff;
    END IF;
END $$;

-- 5. Bỏ cột đã chuyển xuống con và cột cũ không dùng (school_year_plan_id: 0 dòng từ V102)
DROP INDEX uq_edu_class_docs_natural_team;
DROP INDEX uq_edu_class_docs_natural_sy;
ALTER TABLE edu_class_docs
    DROP CONSTRAINT ck_edu_class_docs_shape,
    DROP CONSTRAINT ck_edu_class_docs_owner,
    DROP CONSTRAINT fk_edu_class_docs_year_plan_sy,
    DROP CONSTRAINT fk_edu_class_docs_theme,
    DROP COLUMN school_year_plan_id,
    DROP COLUMN theme_id,
    DROP COLUMN week_start,
    DROP COLUMN semester_no,
    DROP COLUMN duration_policy_snapshot;

-- 6. Index cho truy vấn hay dùng: tài liệu theo lớp + kế hoạch tổ, hàng chờ duyệt/job theo trạng thái
CREATE INDEX idx_edu_class_docs_class_plan ON edu_class_docs (classroom_id, team_plan_id);
CREATE INDEX idx_edu_class_docs_status ON edu_class_docs (status);
