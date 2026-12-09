-- EDU-54, EDU-21 (Tiền chốt 08/12/2026): mỗi hồ sơ chỉ lưu người tạo + người soạn cuối (người lưu nội dung gần nhất).
-- Bỏ bảng đồng tác giả edu_document_authors và các cột chỉ ghi, không ai đọc (completion_mode, author_*).

ALTER TABLE edu_class_docs ADD COLUMN last_author_id BIGINT REFERENCES user_accounts (id);
ALTER TABLE edu_year_plans ADD COLUMN last_author_id BIGINT REFERENCES user_accounts (id);
ALTER TABLE edu_team_plans ADD COLUMN last_author_id BIGINT REFERENCES user_accounts (id);

-- Người soạn cuối = người có last_authored_at mới nhất trong bảng cũ; không có thì người tạo
UPDATE edu_class_docs d SET last_author_id = COALESCE(
    (SELECT a.user_id FROM edu_document_authors a WHERE a.class_doc_id = d.id
     ORDER BY a.last_authored_at DESC NULLS LAST, a.id DESC LIMIT 1), d.created_by);
UPDATE edu_year_plans p SET last_author_id = COALESCE(
    (SELECT a.user_id FROM edu_document_authors a WHERE a.school_year_plan_id = p.id
     ORDER BY a.last_authored_at DESC NULLS LAST, a.id DESC LIMIT 1), p.owner_id);
UPDATE edu_team_plans p SET last_author_id = COALESCE(
    (SELECT a.user_id FROM edu_document_authors a WHERE a.team_plan_id = p.id
     ORDER BY a.last_authored_at DESC NULLS LAST, a.id DESC LIMIT 1), p.owner_id);

DROP TABLE edu_document_authors;

ALTER TABLE edu_class_docs
    DROP COLUMN completion_mode,
    DROP COLUMN author_tracking_since,
    DROP COLUMN author_coverage;
ALTER TABLE edu_year_plans
    DROP COLUMN completion_mode,
    DROP COLUMN author_tracking_since,
    DROP COLUMN author_coverage;
ALTER TABLE edu_team_plans
    DROP COLUMN completion_mode,
    DROP COLUMN author_tracking_since,
    DROP COLUMN author_coverage;
