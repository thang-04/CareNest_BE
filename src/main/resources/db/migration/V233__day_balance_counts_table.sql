-- NUT-31: số trẻ theo điểm trường × nhóm tuổi của bản cân đối là quan hệ 1–N (một phiếu, nhiều dòng) ⇒ trả lại bảng con
-- day_balance_counts có FK tới điểm trường và nhóm tuổi thay cho mảng JSON day_balances.counts (V226).
CREATE TABLE day_balance_counts (
    day_balance_id BIGINT  NOT NULL REFERENCES day_balances (id) ON DELETE CASCADE,
    campus_id      BIGINT  NOT NULL REFERENCES campuses (id),
    age_group_id   BIGINT  NOT NULL REFERENCES age_groups (id),
    children       INTEGER NOT NULL,
    CONSTRAINT day_balance_counts_pkey PRIMARY KEY (day_balance_id, campus_id, age_group_id),
    CONSTRAINT ck_day_balance_counts_children CHECK (children >= 0)
);

INSERT INTO day_balance_counts (day_balance_id, campus_id, age_group_id, children)
SELECT b.id, (c ->> 'campusId')::BIGINT, (c ->> 'ageGroupId')::BIGINT, (c ->> 'children')::INTEGER
FROM day_balances b
CROSS JOIN LATERAL jsonb_array_elements(b.counts) AS c;

ALTER TABLE day_balances DROP CONSTRAINT ck_day_balances_counts_array;
ALTER TABLE day_balances DROP COLUMN counts;
