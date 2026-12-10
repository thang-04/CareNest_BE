-- EDU-21/EDU-54 (Tiền chốt 08/12/2026): kế hoạch năm học / tổ chỉ lưu người tạo + người soạn cuối như tài liệu lớp.
-- Người gửi, ngày gửi lấy từ sự kiện SUBMIT; người ban hành lấy từ approvals; ngày ban hành = completed_at.
-- Không chuyển dữ liệu cũ: Tiền chốt xóa dữ liệu kế hoạch giáo dục để test lại theo nghiệp vụ chuẩn.

ALTER TABLE edu_year_plans RENAME COLUMN owner_id TO created_by;
ALTER TABLE edu_year_plans RENAME CONSTRAINT fk_edu_year_plans_owner_id TO fk_edu_year_plans_created_by;
ALTER TABLE edu_year_plans
    DROP COLUMN owner_title,
    DROP COLUMN sent_by,
    DROP COLUMN sent_at,
    DROP COLUMN issued_by,
    DROP COLUMN issued_at,
    DROP COLUMN published_by;

ALTER TABLE edu_team_plans RENAME COLUMN owner_id TO created_by;
ALTER TABLE edu_team_plans RENAME CONSTRAINT fk_edu_team_plans_owner_id TO fk_edu_team_plans_created_by;
ALTER TABLE edu_team_plans
    DROP COLUMN owner_title,
    DROP COLUMN sent_by,
    DROP COLUMN sent_at,
    DROP COLUMN issued_by,
    DROP COLUMN issued_at,
    DROP COLUMN published_by;
