-- Thiết kế lại DB (Tiền 10/12/2026): nhánh của lớp lưu thẳng classroom_id, bỏ bảng edu_branch_calendars.
-- Lịch nhánh của lớp không có trạng thái, phiên bản riêng.

-- 1. Nhánh của lớp cũ được phép mất; nhánh mẫu của kế hoạch năm, tổ giữ nguyên.
DELETE FROM edu_branches WHERE calendar_id IS NOT NULL;

ALTER TABLE edu_branches
    DROP CONSTRAINT fk_edu_branches_calendar,
    DROP CONSTRAINT ck_edu_branches_scope;
DROP INDEX uq_edu_branches_calendar_key;
DROP INDEX idx_edu_branches_calendar;
ALTER TABLE edu_branches DROP COLUMN calendar_id;

ALTER TABLE edu_branches
    ADD COLUMN classroom_id BIGINT REFERENCES classrooms (id) ON DELETE CASCADE,
    ADD COLUMN updated_by   BIGINT REFERENCES user_accounts (id),
    ADD COLUMN lock_version BIGINT NOT NULL DEFAULT 0,
    -- classroom_id rỗng = nhánh mẫu của kế hoạch năm hoặc tổ
    ADD CONSTRAINT ck_edu_branches_scope CHECK (
        (classroom_id IS NULL) = (branch_key IS NULL)
        AND (classroom_id IS NULL OR team_plan_id IS NOT NULL));

CREATE UNIQUE INDEX uq_edu_branches_class_key
    ON edu_branches (classroom_id, team_plan_id, branch_key) WHERE classroom_id IS NOT NULL;
CREATE INDEX idx_edu_branches_class
    ON edu_branches (classroom_id, team_plan_id, sort_order) WHERE classroom_id IS NOT NULL;

DROP TABLE edu_branch_calendars;

-- 2. View chỉ đọc cho API "lịch nhánh của lớp": suy ra từ nhánh và gói học kỳ, không lưu gì.
--    Lớp có gói học kỳ mà không còn nhánh = giáo viên đã xóa hết (không lấy lại nhánh của tổ).
CREATE VIEW edu_branch_calendars AS
WITH keys AS (
    SELECT classroom_id, team_plan_id FROM edu_branches WHERE classroom_id IS NOT NULL
    UNION
    SELECT classroom_id, team_plan_id FROM edu_semester_packages
)
SELECT -(k.classroom_id * 1000000000 + k.team_plan_id)          AS id,
       ('bp_' || k.classroom_id || '_' || k.team_plan_id)::varchar(80) AS doc_key,
       k.classroom_id,
       k.team_plan_id,
       (CASE WHEN s.in_review THEN 'REVIEW' WHEN s.approved THEN 'APPROVED' ELSE 'DRAFT' END)::varchar(20) AS status,
       '{}'::jsonb          AS content,
       '[]'::jsonb          AS approvals,
       '[]'::jsonb          AS history,
       NULL::jsonb          AS sign_chain,
       NULL::bigint         AS source_doc_id,
       0                    AS review_round,
       NULL::bigint         AS applied_policy_revision,
       NULL::jsonb          AS completion_policy,
       '{}'::jsonb          AS print_snapshot,
       NULL::timestamptz    AS completed_at,
       coalesce(b.author, s.created_by)   AS created_by,
       coalesce(b.author, s.created_by)   AS last_author_id,
       coalesce(b.author, s.created_by)   AS updated_by,
       coalesce(b.created_at, s.created_at) AS created_at,
       coalesce(b.updated_at, s.updated_at) AS updated_at,
       coalesce(b.version, 0)::bigint     AS version
FROM keys k
CROSS JOIN LATERAL (
    SELECT max(lock_version) AS version, min(created_at) AS created_at, max(updated_at) AS updated_at,
           (array_agg(updated_by ORDER BY updated_at DESC) FILTER (WHERE updated_by IS NOT NULL))[1] AS author
    FROM edu_branches e
    WHERE e.classroom_id = k.classroom_id AND e.team_plan_id = k.team_plan_id) b
CROSS JOIN LATERAL (
    SELECT bool_or(status = 'REVIEW') AS in_review, bool_or(status = 'APPROVED') AS approved,
           min(created_by) AS created_by, min(created_at) AS created_at, max(updated_at) AS updated_at
    FROM edu_semester_packages p
    WHERE p.classroom_id = k.classroom_id AND p.team_plan_id = k.team_plan_id) s;

-- Mọi thay đổi ghi vào edu_branches; ghi vào view bị bỏ qua.
CREATE FUNCTION edu_ignore_branch_calendar_write() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_edu_branch_calendars_readonly INSTEAD OF INSERT OR UPDATE OR DELETE ON edu_branch_calendars
    FOR EACH ROW EXECUTE FUNCTION edu_ignore_branch_calendar_write();
