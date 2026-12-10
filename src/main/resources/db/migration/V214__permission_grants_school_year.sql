-- AUTH-30: việc HT giao riêng cho từng người (GRANT/REVOKE/phạm vi) thuộc một năm học và hết hiệu lực khi năm đó đóng.
-- Dòng ma trận theo vai trò (user_id NULL) không gắn năm. NULL ở dòng người chỉ còn khi hệ thống chưa có năm học nào.
ALTER TABLE permission_grants ADD COLUMN school_year_id BIGINT;
ALTER TABLE permission_grants
    ADD CONSTRAINT fk_permission_grants_school_year_id FOREIGN KEY (school_year_id) REFERENCES school_years (id);
ALTER TABLE permission_grants
    ADD CONSTRAINT ck_permission_grants_year_only_user_rows CHECK (user_id IS NOT NULL OR school_year_id IS NULL);
CREATE INDEX idx_permission_grants_school_year_id ON permission_grants (school_year_id) WHERE school_year_id IS NOT NULL;

-- Dòng đang có ⇒ năm đang hoạt động; chưa có năm hoạt động thì năm sắp diễn ra sớm nhất
UPDATE permission_grants
SET school_year_id = (
    SELECT id FROM school_years
    WHERE status IN ('ACTIVE', 'PLANNED')
    ORDER BY CASE status WHEN 'ACTIVE' THEN 0 ELSE 1 END, start_date
    LIMIT 1)
WHERE user_id IS NOT NULL;
