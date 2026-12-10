-- Gộp mở lại đánh giá ngày (assessment_day_unlocks) và nhận xét tuần (weekly_comment_unlocks) vào evaluation_unlocks.
-- kind DAY: period_key = ngày 'YYYY-MM-DD'; kind WEEK: period_key = thứ Hai đầu tuần 'YYYY-MM-DD'.
ALTER TABLE evaluation_unlocks DROP CONSTRAINT ck_evaluation_unlocks_kind;
ALTER TABLE evaluation_unlocks
    ADD CONSTRAINT ck_evaluation_unlocks_kind CHECK (kind IN ('DAY', 'WEEK', 'THEME', 'SEMESTER', 'YEAR'));
ALTER TABLE evaluation_unlocks
    ADD CONSTRAINT ck_evaluation_unlocks_date_key CHECK (
        kind NOT IN ('DAY', 'WEEK') OR period_key ~ '^\d{4}-\d{2}-\d{2}$');
ALTER TABLE evaluation_unlocks
    ADD CONSTRAINT ck_evaluation_unlocks_week_monday CHECK (
        kind <> 'WEEK' OR EXTRACT(ISODOW FROM period_key::date) = 1);

-- Bảng mở lại ngày không có ràng buộc lý do; lý do rỗng (nếu có) ghi rõ thay vì làm hỏng migration
INSERT INTO evaluation_unlocks (kind, classroom_id, campus_id, period_key, valid_until, reason,
        unlocked_by, unlocked_at, revoked_by, revoked_at)
SELECT 'DAY', classroom_id, campus_id, to_char(date, 'YYYY-MM-DD'), valid_until,
       COALESCE(NULLIF(btrim(reason), ''), 'Không ghi lý do'),
       unlocked_by, unlocked_at, revoked_by, revoked_at
FROM assessment_day_unlocks
ORDER BY id;

INSERT INTO evaluation_unlocks (kind, classroom_id, campus_id, period_key, valid_until, reason,
        unlocked_by, unlocked_at, revoked_by, revoked_at)
SELECT 'WEEK', classroom_id, campus_id, to_char(week_start, 'YYYY-MM-DD'), valid_until, reason,
       unlocked_by, unlocked_at, revoked_by, revoked_at
FROM weekly_comment_unlocks
ORDER BY id;

-- Nhắc việc sắp hết hạn tìm theo valid_until
CREATE INDEX idx_evaluation_unlocks_valid_until ON evaluation_unlocks (valid_until);

DROP TABLE assessment_day_unlocks;
DROP TABLE weekly_comment_unlocks;
