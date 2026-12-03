-- NUT-31: số trẻ theo điểm trường × nhóm tuổi của bản cân đối là bản chụp lúc lưu, luôn đọc/ghi cùng phiếu
-- ⇒ mảng JSON trên day_balances [{campusId, ageGroupId, children}]. Bỏ bảng day_balance_counts.
ALTER TABLE day_balances ADD COLUMN counts JSONB NOT NULL DEFAULT '[]';
UPDATE day_balances b
SET counts = c.counts
FROM (SELECT day_balance_id,
             jsonb_agg(jsonb_build_object('campusId', campus_id, 'ageGroupId', age_group_id, 'children', children)
                       ORDER BY campus_id, age_group_id) AS counts
      FROM day_balance_counts
      GROUP BY day_balance_id) c
WHERE b.id = c.day_balance_id;
ALTER TABLE day_balances
    ADD CONSTRAINT ck_day_balances_counts_array CHECK (jsonb_typeof(counts) = 'array');
DROP TABLE day_balance_counts;
