-- Nhật ký thao tác dùng chung: chỉ nhận bảng lịch sử chỉ ghi thêm, chỉ để hiển thị, không bị FK nào trỏ vào và không
-- được logic nghiệp vụ đọc lại. Gộp nhật ký đổi quyền (ADR-0017), lịch sử thực phẩm (NUT-04) và lịch sử sửa thực đơn
-- tuần đã công bố (NUT-08, P-39). Chi tiết riêng từng loại nằm trong changes (khóa ghi ở DATA_DICTIONARY).
CREATE TABLE audit_events (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    entity_type VARCHAR(30)  NOT NULL,
    entity_id   BIGINT,
    entity_key  VARCHAR(64),
    action      VARCHAR(64)  NOT NULL,
    reason      VARCHAR(500),
    changes     JSONB        NOT NULL DEFAULT '{}',
    actor_id    BIGINT       REFERENCES user_accounts (id),
    at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_audit_events_type CHECK (entity_type IN ('PERMISSION', 'FOOD', 'MEAL_PLAN_DAY')),
    CONSTRAINT ck_audit_events_changes CHECK (jsonb_typeof(changes) = 'object'),
    -- Đổi quyền: đúng một đích (vai trò ở entity_key hoặc tài khoản ở entity_id), có người làm và lý do
    CONSTRAINT ck_audit_events_permission CHECK (
        entity_type <> 'PERMISSION'
        OR ((entity_key IS NULL) <> (entity_id IS NULL) AND actor_id IS NOT NULL AND reason IS NOT NULL)),
    CONSTRAINT ck_audit_events_meal_plan_day CHECK (
        entity_type <> 'MEAL_PLAN_DAY'
        OR (entity_id IS NOT NULL AND actor_id IS NOT NULL AND char_length(btrim(reason)) >= 10)),
    CONSTRAINT ck_audit_events_food CHECK (entity_type <> 'FOOD' OR entity_id IS NOT NULL)
);
CREATE INDEX idx_audit_events_entity ON audit_events (entity_type, entity_id, at);
CREATE INDEX idx_audit_events_key ON audit_events (entity_type, entity_key, at) WHERE entity_key IS NOT NULL;
CREATE INDEX idx_audit_events_at ON audit_events (entity_type, at DESC);

INSERT INTO audit_events (entity_type, entity_id, entity_key, action, reason, changes, actor_id, at)
SELECT 'PERMISSION', target_user_id, target_role, permission_code, reason,
       jsonb_build_object('batchId', batch_id, 'beforeState', before_state, 'afterState', after_state,
                          'beforeScope', before_scope, 'afterScope', after_scope,
                          'beforeCampusId', before_campus_id, 'afterCampusId', after_campus_id),
       actor_user_id, changed_at
FROM permission_change_log
ORDER BY id;

INSERT INTO audit_events (entity_type, entity_id, action, changes, actor_id, at)
SELECT 'FOOD', food_id, action, jsonb_build_object('field', field, 'oldValue', old_value, 'newValue', new_value),
       user_id, changed_at
FROM food_history
ORDER BY id;

INSERT INTO audit_events (entity_type, entity_id, action, reason, changes, actor_id, at)
SELECT 'MEAL_PLAN_DAY', week_id, 'AMENDED', reason,
       jsonb_build_object('menuDate', menu_date, 'beforeNote', before_note, 'beforeItems', before_items,
                          'afterNote', after_note, 'afterItems', after_items, 'issues', issues),
       changed_by, changed_at
FROM meal_plan_day_revisions
ORDER BY id;

DROP TABLE permission_change_log;
DROP TABLE food_history;
DROP TABLE meal_plan_day_revisions;
