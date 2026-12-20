-- App phụ huynh/giáo viên/bếp chạy dạng PWA cũng nhận thông báo đẩy: thêm nền tảng WEB.
ALTER TABLE device_tokens
    DROP CONSTRAINT ck_device_tokens_platform,
    ADD CONSTRAINT ck_device_tokens_platform CHECK (platform IN ('ANDROID', 'IOS', 'WEB'));
