-- Thiết kế 16 bảng (Giáp, 12/12/2026): lịch sử đợt khám/kỳ cân đo và lịch sử sửa số đo gộp một bảng.
-- CAMPAIGN: thao tác trên đợt (tạo, sửa, đóng, mở lại, hủy); tự đóng (V67) không có người.
-- MEASUREMENT_EDIT: sửa số đo đã lưu, luôn có người, lý do và nội dung đổi.
CREATE TABLE health_audit_events (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_type     VARCHAR(24)  NOT NULL,
    campaign_id    BIGINT,
    measurement_id BIGINT,
    action         VARCHAR(24)  NOT NULL,
    user_id        BIGINT,
    reason         VARCHAR(300),
    changes        JSONB,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_health_audit_events_campaign_id FOREIGN KEY (campaign_id) REFERENCES health_check_campaigns (id),
    CONSTRAINT fk_health_audit_events_measurement_id FOREIGN KEY (measurement_id) REFERENCES health_measurements (id),
    CONSTRAINT fk_health_audit_events_user_id FOREIGN KEY (user_id) REFERENCES user_accounts (id),
    CONSTRAINT ck_health_audit_events_event_type CHECK (event_type IN ('CAMPAIGN', 'MEASUREMENT_EDIT')),
    CONSTRAINT ck_health_audit_events_target CHECK (
        (event_type = 'CAMPAIGN' AND campaign_id IS NOT NULL AND measurement_id IS NULL)
        OR (event_type = 'MEASUREMENT_EDIT' AND measurement_id IS NOT NULL AND campaign_id IS NULL)),
    CONSTRAINT ck_health_audit_events_action CHECK (
        (event_type = 'CAMPAIGN' AND action IN ('CREATED', 'UPDATED', 'CLOSED', 'REOPENED', 'CANCELLED'))
        OR (event_type = 'MEASUREMENT_EDIT' AND action = 'EDIT')),
    CONSTRAINT ck_health_audit_events_actor CHECK (user_id IS NOT NULL OR (event_type = 'CAMPAIGN' AND action = 'CLOSED')),
    CONSTRAINT ck_health_audit_events_edit CHECK (
        event_type <> 'MEASUREMENT_EDIT' OR (reason IS NOT NULL AND changes IS NOT NULL))
);

CREATE INDEX idx_health_audit_events_campaign_id ON health_audit_events (campaign_id) WHERE campaign_id IS NOT NULL;
CREATE INDEX idx_health_audit_events_measurement_id ON health_audit_events (measurement_id)
    WHERE measurement_id IS NOT NULL;

INSERT INTO health_audit_events (event_type, campaign_id, action, user_id, reason, created_at)
SELECT 'CAMPAIGN', h.campaign_id, h.action, h.user_id, h.reason, h.created_at
FROM health_check_campaign_history h
ORDER BY h.created_at, h.id;

INSERT INTO health_audit_events (event_type, measurement_id, action, user_id, reason, changes, created_at)
SELECT 'MEASUREMENT_EDIT', e.measurement_id, 'EDIT', e.user_id, e.reason, e.changes, e.created_at
FROM health_measurement_edits e
ORDER BY e.created_at, e.id;

DROP TABLE health_check_campaign_history;
DROP TABLE health_measurement_edits;
