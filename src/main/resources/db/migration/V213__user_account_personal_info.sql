-- AUTH-29: người dùng tự cập nhật ngày sinh, giới tính, địa chỉ của chính mình ở Hồ sơ cá nhân; tài khoản cũ để trống
ALTER TABLE user_accounts
    ADD COLUMN date_of_birth DATE,
    ADD COLUMN gender        VARCHAR(10),
    ADD COLUMN address       VARCHAR(255),
    ADD CONSTRAINT ck_user_accounts_gender CHECK (gender IN ('MALE', 'FEMALE'));
