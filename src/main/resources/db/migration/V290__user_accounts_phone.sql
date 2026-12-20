-- SĐT liên hệ của tài khoản, hiện ở Hồ sơ cá nhân. Tài khoản đăng nhập bằng SĐT lấy luôn tên đăng nhập; tài khoản có tên
-- đăng nhập dạng chữ để trống tới khi được bổ sung. Không UNIQUE: bếp dùng chung SĐT cơ sở.
ALTER TABLE user_accounts
    ADD COLUMN phone VARCHAR(10),
    ADD CONSTRAINT ck_user_accounts_phone CHECK (phone ~ '^0[0-9]{9}$');

UPDATE user_accounts
SET phone = username
WHERE username ~ '^0[0-9]{9}$';
