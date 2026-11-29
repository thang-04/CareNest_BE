-- HLT-22: giáo viên đánh dấu một lần ghi nhận sức khỏe là ghi nhầm; dòng sai vẫn được giữ lại
ALTER TABLE daily_health_entries
    ADD COLUMN mistaken_by BIGINT REFERENCES user_accounts (id),
    ADD COLUMN mistaken_at TIMESTAMPTZ,
    ADD COLUMN mistaken_reason VARCHAR(300),
    ADD CONSTRAINT ck_daily_health_entries_mistake CHECK (
        (mistaken_by IS NULL AND mistaken_at IS NULL AND mistaken_reason IS NULL)
        OR (mistaken_by IS NOT NULL AND mistaken_at IS NOT NULL AND mistaken_reason IS NOT NULL));
