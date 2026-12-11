-- D28 (Tiền 11/12/2026): Java làm việc thẳng với edu_plan_documents + bảng riêng ⇒ bỏ các view đọc ghi, trigger
-- INSTEAD OF và hàm đi kèm. Lịch sử là dòng edu_plan_events (mã thao tác enum, vai trò mã; câu hiển thị, màu dựng từ
-- enum). Tiền cho phép không giữ dữ liệu kế hoạch giáo dục khi đổi cấu trúc ⇒ xóa dữ liệu trước.

-- 1. Xóa dữ liệu kế hoạch giáo dục (năm, tổ, hồ sơ lớp, nhánh, mục tiêu, lịch sử, học liệu gắn, kết quả hoạt động)
TRUNCATE edu_plan_documents CASCADE;

-- 2. View đọc ghi (kéo theo trigger INSTEAD OF trên view); hàm nhận kiểu dòng của view bỏ trước
DROP FUNCTION edu_write_day_rows(edu_day_plan_weeks, jsonb);
DROP VIEW edu_class_doc_releases, edu_branch_calendars, edu_semester_packages, edu_day_dossiers, edu_theme_plan_docs,
    edu_year_plan_docs, edu_team_plan_docs, edu_day_plan_weeks, edu_week_plan_docs, edu_week_resource_attachments;

-- 3. Hàm không còn dùng (ghép/tách tuần, lịch sử, ghi qua view): đã chuyển sang Java
DROP FUNCTION edu_write_day_week(), edu_write_plan_document(), edu_write_age_plan(), edu_write_release(),
    edu_write_week_attachment(), edu_ignore_branch_calendar_write(), edu_save_history(bigint, jsonb),
    edu_history(bigint), edu_split_day_week(jsonb), edu_merge_day_week(jsonb), edu_day_fields(jsonb),
    edu_day_has_input(jsonb);

-- 4. Lịch sử: bỏ câu hiển thị, màu; vai trò lưu mã; mã thao tác theo enum EduPlanEventAction
ALTER TABLE edu_plan_events DROP COLUMN action_label, DROP COLUMN tone, DROP COLUMN actor_role_label,
    ADD COLUMN actor_role varchar(30),
    ADD CONSTRAINT ck_edu_plan_events_action CHECK (action IN ('SUBMIT', 'APPROVE', 'ISSUE', 'RETURN',
        'PRINCIPAL_PUBLISH', 'EXTEND', 'REOPEN_REVIEW_DEADLINE', 'UNLOCK', 'REVISE', 'CREATE_VERSION',
        'DISCARD_REVISION', 'WEEK_CHANGED', 'COMPLETED_BY_POLICY', 'POLICY_RECONCILED')),
    ADD CONSTRAINT ck_edu_plan_events_actor_role CHECK (actor_role IN ('PRINCIPAL', 'VICE_PRINCIPAL', 'TEAM_LEADER',
        'AUTHOR'));

-- 5. Bảng chung: người sửa nội dung cuối = last_author_id, người duyệt/trả lại ở edu_plan_events
ALTER TABLE edu_plan_documents DROP COLUMN updated_by;
