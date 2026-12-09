-- NUT-08, NUT-13: thực đơn tuần và bộ thực đơn mẫu 4 tuần cùng là thực đơn (món theo bữa, theo thứ tự) ⇒ một bảng
-- meal_plans phân loại bằng kind (WEEK theo ngày cụ thể, TEMPLATE theo tuần 1–4 × thứ 2–6) và một bảng meal_plan_items.
-- Bỏ bảng menu_template_sets, menu_template_items.
ALTER TABLE meal_plan_weeks RENAME TO meal_plans;
ALTER TABLE meal_plans RENAME CONSTRAINT uk_meal_plan_weeks_week_start TO uk_meal_plans_week_start;
ALTER TABLE meal_plans RENAME CONSTRAINT ck_meal_plan_weeks_monday TO ck_meal_plans_monday;
ALTER TABLE meal_plans DROP CONSTRAINT ck_meal_plan_weeks_status;

ALTER TABLE meal_plans
    ADD COLUMN kind          VARCHAR(10)  NOT NULL DEFAULT 'WEEK',
    ADD COLUMN name          VARCHAR(100),
    ADD COLUMN season_label  VARCHAR(50),
    ADD COLUMN menu_block    VARCHAR(20),
    ADD COLUMN legacy_set_id BIGINT,
    ALTER COLUMN week_start DROP NOT NULL;

INSERT INTO meal_plans (kind, name, season_label, menu_block, status, created_by, updated_by, created_at, updated_at,
                        legacy_set_id)
SELECT 'TEMPLATE', name, season_label, menu_block, status, created_by, updated_by, created_at, updated_at, id
FROM menu_template_sets
ORDER BY id;

ALTER TABLE meal_plan_items
    ADD COLUMN week_no SMALLINT,
    ADD COLUMN weekday SMALLINT,
    ALTER COLUMN menu_date DROP NOT NULL,
    ALTER COLUMN menu_block DROP NOT NULL;

INSERT INTO meal_plan_items (week_id, week_no, weekday, session, dish_id, sort_order)
SELECT p.id, i.week_no, i.weekday, i.session, i.dish_id, i.sort_order
FROM menu_template_items i
JOIN meal_plans p ON p.legacy_set_id = i.set_id
ORDER BY i.id;

ALTER TABLE meal_plans DROP COLUMN legacy_set_id;
ALTER TABLE meal_plans
    ADD CONSTRAINT ck_meal_plans_kind CHECK (kind IN ('WEEK', 'TEMPLATE')),
    -- Tuần có ngày bắt đầu và trạng thái công bố; mẫu có tên, nhãn mùa, khối và trạng thái dùng/ngừng
    ADD CONSTRAINT ck_meal_plans_week CHECK (
        kind <> 'WEEK' OR (week_start IS NOT NULL AND name IS NULL AND menu_block IS NULL
            AND status IN ('DRAFT', 'PUBLISHED'))),
    ADD CONSTRAINT ck_meal_plans_template CHECK (
        kind <> 'TEMPLATE' OR (week_start IS NULL AND name IS NOT NULL AND season_label IS NOT NULL
            AND menu_block IN ('NURSERY', 'KINDERGARTEN') AND status IN ('ACTIVE', 'INACTIVE')));

-- Món của tuần có ngày và khối; món của mẫu có tuần 1–4, thứ 2–6, khối lấy theo mẫu
ALTER TABLE meal_plan_items
    ADD CONSTRAINT ck_meal_plan_items_slot CHECK (
        (menu_date IS NOT NULL AND menu_block IS NOT NULL AND week_no IS NULL AND weekday IS NULL)
        OR (menu_date IS NULL AND menu_block IS NULL AND week_no BETWEEN 1 AND 4 AND weekday BETWEEN 1 AND 5)),
    ADD CONSTRAINT uk_meal_plan_items_template UNIQUE (week_id, week_no, weekday, session, dish_id);

DROP TABLE menu_template_items;
DROP TABLE menu_template_sets;
