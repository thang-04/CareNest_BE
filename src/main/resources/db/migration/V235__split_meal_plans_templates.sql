-- NUT-08, NUT-13: một dòng thực đơn tuần (một tuần cụ thể) và một bộ thực đơn mẫu (4 tuần theo mùa) là hai đối tượng
-- khác nhau ⇒ tách meal_plans (V228) lại thành meal_plan_weeks/meal_plan_items và menu_template_sets/menu_template_items.
-- Giữ nguyên id của bộ mẫu và món mẫu để đường dẫn API cũ còn đúng.
CREATE TABLE menu_template_sets (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name         VARCHAR(100) NOT NULL,
    season_label VARCHAR(50)  NOT NULL DEFAULT '',
    menu_block   VARCHAR(20)  NOT NULL,
    status       VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE',
    created_by   BIGINT REFERENCES user_accounts (id),
    updated_by   BIGINT REFERENCES user_accounts (id),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_menu_template_sets_block CHECK (menu_block IN ('NURSERY', 'KINDERGARTEN')),
    CONSTRAINT ck_menu_template_sets_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE TABLE menu_template_items (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    set_id     BIGINT      NOT NULL REFERENCES menu_template_sets (id) ON DELETE CASCADE,
    week_no    SMALLINT    NOT NULL,
    weekday    SMALLINT    NOT NULL,
    session    VARCHAR(20) NOT NULL,
    dish_id    BIGINT      NOT NULL REFERENCES dishes (id),
    sort_order SMALLINT    NOT NULL DEFAULT 0,
    CONSTRAINT ck_menu_template_items_session CHECK (session IN ('MORNING', 'LUNCH', 'AFTERNOON')),
    CONSTRAINT ck_menu_template_items_week CHECK (week_no BETWEEN 1 AND 4),
    CONSTRAINT ck_menu_template_items_weekday CHECK (weekday BETWEEN 1 AND 5),
    CONSTRAINT uk_menu_template_items UNIQUE (set_id, week_no, weekday, session, dish_id)
);
CREATE INDEX idx_menu_template_items_dish ON menu_template_items (dish_id);

INSERT INTO menu_template_sets (id, name, season_label, menu_block, status, created_by, updated_by, created_at,
                                updated_at)
OVERRIDING SYSTEM VALUE
SELECT id, name, coalesce(season_label, ''), menu_block, status, created_by, updated_by, created_at, updated_at
FROM meal_plans
WHERE kind = 'TEMPLATE';

INSERT INTO menu_template_items (id, set_id, week_no, weekday, session, dish_id, sort_order)
OVERRIDING SYSTEM VALUE
SELECT i.id, i.week_id, i.week_no, i.weekday, i.session, i.dish_id, i.sort_order
FROM meal_plan_items i
WHERE i.week_no IS NOT NULL;

SELECT setval(pg_get_serial_sequence('menu_template_sets', 'id'), coalesce((SELECT max(id) FROM menu_template_sets), 0) + 1,
              false);
SELECT setval(pg_get_serial_sequence('menu_template_items', 'id'),
              coalesce((SELECT max(id) FROM menu_template_items), 0) + 1, false);

-- Phần còn lại là thực đơn tuần: trả về meal_plan_weeks như trước V228
DELETE FROM meal_plan_items WHERE week_no IS NOT NULL;
DELETE FROM meal_plans WHERE kind = 'TEMPLATE';

ALTER TABLE meal_plan_items
    DROP CONSTRAINT ck_meal_plan_items_slot,
    DROP CONSTRAINT uk_meal_plan_items_template;
ALTER TABLE meal_plan_items
    DROP COLUMN week_no,
    DROP COLUMN weekday,
    ALTER COLUMN menu_date SET NOT NULL,
    ALTER COLUMN menu_block SET NOT NULL;

ALTER TABLE meal_plans
    DROP CONSTRAINT ck_meal_plans_kind,
    DROP CONSTRAINT ck_meal_plans_week,
    DROP CONSTRAINT ck_meal_plans_template;
ALTER TABLE meal_plans
    DROP COLUMN kind,
    DROP COLUMN name,
    DROP COLUMN season_label,
    DROP COLUMN menu_block,
    ALTER COLUMN week_start SET NOT NULL,
    ADD CONSTRAINT ck_meal_plan_weeks_status CHECK (status IN ('DRAFT', 'PUBLISHED'));
ALTER TABLE meal_plans RENAME CONSTRAINT uk_meal_plans_week_start TO uk_meal_plan_weeks_week_start;
ALTER TABLE meal_plans RENAME CONSTRAINT ck_meal_plans_monday TO ck_meal_plan_weeks_monday;
ALTER TABLE meal_plans RENAME TO meal_plan_weeks;
