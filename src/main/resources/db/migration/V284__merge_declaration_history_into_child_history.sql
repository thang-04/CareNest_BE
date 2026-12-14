-- Thiết kế 16 bảng (Giáp, 12/12/2026): lịch sử khai báo sức khỏe gộp vào child_history, phân biệt bằng category.
-- PROFILE = lịch sử hồ sơ (như cũ); HEALTH_DECLARATION = lịch sử khai báo, changes = {allergy, history} (JSON từ/đến).
ALTER TABLE child_history
    ADD COLUMN category VARCHAR(24) NOT NULL DEFAULT 'PROFILE',
    ALTER COLUMN action TYPE VARCHAR(30);

ALTER TABLE child_history DROP CONSTRAINT ck_child_history_action;
ALTER TABLE child_history
    ADD CONSTRAINT ck_child_history_category CHECK (category IN ('PROFILE', 'HEALTH_DECLARATION')),
    ADD CONSTRAINT ck_child_history_action CHECK (
        (category = 'PROFILE'
            AND action IN ('ENROLLED', 'UPDATED', 'WITHDRAWN', 'READMITTED', 'LEAVE_SCHEDULED', 'LEAVE_CANCELLED'))
        OR (category = 'HEALTH_DECLARATION'
            AND action IN ('DECLARED', 'UPDATED', 'UPDATED_FROM_FOLLOW_UP', 'UPDATED_FROM_EXAM')));

INSERT INTO child_history (child_id, category, action, user_id, note, changes, created_at)
SELECT h.child_id,
       'HEALTH_DECLARATION',
       h.action,
       h.user_id,
       h.note,
       NULLIF(jsonb_strip_nulls(jsonb_build_object('allergy', h.allergy_change, 'history', h.history_change)), '{}'),
       h.created_at
FROM child_health_declaration_history h
ORDER BY h.created_at, h.id;

DROP TABLE child_health_declaration_history;
