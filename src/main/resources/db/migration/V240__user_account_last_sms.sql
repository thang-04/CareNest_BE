-- L-15: màn hồ sơ trẻ chỉ cần trạng thái và thời điểm lần gửi SMS tài khoản gần nhất của mỗi phụ huynh ⇒ bỏ bảng
-- parent_sms_logs, giữ hai cột trên tài khoản (quan hệ 1–1 với tài khoản). Không lưu nội dung tin, không lưu mật khẩu.
ALTER TABLE user_accounts
    ADD COLUMN last_sms_status VARCHAR(10),
    ADD COLUMN last_sms_at     TIMESTAMPTZ,
    ADD CONSTRAINT ck_user_accounts_last_sms_status CHECK (last_sms_status IN ('SENT', 'FAILED')),
    ADD CONSTRAINT ck_user_accounts_last_sms_pair CHECK ((last_sms_status IS NULL) = (last_sms_at IS NULL));

UPDATE user_accounts u
SET last_sms_status = s.status, last_sms_at = s.sent_at
FROM (SELECT DISTINCT ON (user_id) user_id, status, sent_at
      FROM parent_sms_logs
      ORDER BY user_id, sent_at DESC, id DESC) s
WHERE s.user_id = u.id;

DROP TABLE parent_sms_logs;
