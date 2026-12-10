-- NUT-08: một tuần thực đơn có nhiều ngày (quan hệ 1–N), mỗi ngày có cờ nghỉ và ghi chú ⇒ trả lại bảng con
-- meal_plan_days thay cho mảng JSON meal_plan_weeks.days (V83). Món của ngày vẫn ở meal_plan_items theo menu_date.
CREATE TABLE meal_plan_days (
    week_id   BIGINT       NOT NULL REFERENCES meal_plan_weeks (id) ON DELETE CASCADE,
    menu_date DATE         NOT NULL,
    off       BOOLEAN      NOT NULL DEFAULT FALSE,
    note      VARCHAR(300) NOT NULL DEFAULT '',
    CONSTRAINT meal_plan_days_pkey PRIMARY KEY (week_id, menu_date)
);

INSERT INTO meal_plan_days (week_id, menu_date, off, note)
SELECT w.id, (d ->> 'date')::DATE, coalesce((d ->> 'off')::BOOLEAN, FALSE), coalesce(d ->> 'note', '')
FROM meal_plan_weeks w
CROSS JOIN LATERAL jsonb_array_elements(w.days) AS d
ON CONFLICT (week_id, menu_date) DO NOTHING;

ALTER TABLE meal_plan_weeks DROP COLUMN days;
