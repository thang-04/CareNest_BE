-- Gộp 4 bảng khóa bảo mật sống ngắn (token mật khẩu, mã kích hoạt phụ huynh, đếm gửi OTP, phiên Web bị thu hồi)
-- vào một bảng auth_tokens phân loại bằng kind. Cả 4 đều tra theo khóa, có hạn dùng, không bị FK nào trỏ vào.
-- token_key: hash token/bucket (64 hex), id phiên Keycloak, hoặc id tài khoản (mã kích hoạt) — không thể trùng nhau.
-- Cột dùng chung: secret_hash = otp_hmac/code_hash; attempts = lần sai/lần đã gửi; created_at = lúc tạo/lúc thu hồi;
-- consumed_at = lúc dùng token/lúc kích hoạt; purpose = mục đích token mật khẩu/lý do thu hồi phiên.
CREATE TABLE auth_tokens (
    token_key           VARCHAR(64)  PRIMARY KEY,
    kind                VARCHAR(20)  NOT NULL,
    purpose             VARCHAR(20),
    user_id             BIGINT       REFERENCES user_accounts (id) ON DELETE CASCADE,
    keycloak_user_id    VARCHAR(36),
    lookup_hash         VARCHAR(64),
    provider_cipher     TEXT,
    secret_hash         VARCHAR(64),
    attempts            INTEGER      NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at             TIMESTAMPTZ,
    expires_at          TIMESTAMPTZ  NOT NULL,
    resend_available_at TIMESTAMPTZ,
    consumed_at         TIMESTAMPTZ,
    processing_owner    VARCHAR(43),
    CONSTRAINT ck_auth_tokens_kind CHECK (kind IN ('PASSWORD', 'ACTIVATION', 'OTP_LIMIT', 'REVOKED_SESSION')),
    CONSTRAINT ck_auth_tokens_attempts CHECK (attempts >= 0 AND (kind = 'OTP_LIMIT' OR attempts <= 5)),
    CONSTRAINT ck_auth_tokens_password CHECK (kind <> 'PASSWORD' OR (
        expires_at > created_at
        AND ((purpose = 'OTP' AND secret_hash IS NOT NULL AND provider_cipher IS NULL AND lookup_hash IS NOT NULL)
            OR (purpose IN ('FIRST_LOGIN', 'RESET') AND user_id IS NOT NULL AND keycloak_user_id IS NOT NULL
                AND provider_cipher IS NOT NULL AND secret_hash IS NULL)))),
    CONSTRAINT ck_auth_tokens_activation CHECK (kind <> 'ACTIVATION' OR (
        token_key = user_id::text AND secret_hash IS NOT NULL AND sent_at IS NOT NULL AND expires_at > sent_at
        AND purpose IS NULL)),
    CONSTRAINT ck_auth_tokens_otp_limit CHECK (kind <> 'OTP_LIMIT' OR (purpose IS NULL AND user_id IS NULL)),
    CONSTRAINT ck_auth_tokens_revoked_session CHECK (kind <> 'REVOKED_SESSION' OR (
        keycloak_user_id IS NOT NULL AND purpose IN ('REPLACED', 'ENDED') AND expires_at > created_at))
);
CREATE INDEX idx_auth_tokens_user ON auth_tokens (user_id);
CREATE INDEX idx_auth_tokens_kind_expiry ON auth_tokens (kind, expires_at);

INSERT INTO auth_tokens (token_key, kind, purpose, user_id, keycloak_user_id, lookup_hash, provider_cipher,
                         secret_hash, attempts, created_at, expires_at, resend_available_at, consumed_at,
                         processing_owner)
SELECT token_hash, 'PASSWORD', purpose, user_id, keycloak_user_id, lookup_hash, provider_cipher,
       otp_hmac, attempts, created_at, expires_at, resend_available_at, consumed_at, processing_owner
FROM password_tokens;

INSERT INTO auth_tokens (token_key, kind, user_id, secret_hash, attempts, created_at, sent_at, expires_at,
                         consumed_at)
SELECT user_id::text, 'ACTIVATION', user_id, code_hash, failed_attempts, created_at, sent_at, expires_at,
       activated_at
FROM parent_activation_codes;

INSERT INTO auth_tokens (token_key, kind, attempts, expires_at)
SELECT bucket_hash, 'OTP_LIMIT', used, expires_at
FROM otp_send_limits;

INSERT INTO auth_tokens (token_key, kind, purpose, keycloak_user_id, created_at, expires_at)
SELECT session_id, 'REVOKED_SESSION', reason, keycloak_user_id, revoked_at, expires_at
FROM revoked_web_sessions;

DROP TABLE password_tokens;
DROP TABLE parent_activation_codes;
DROP TABLE otp_send_limits;
DROP TABLE revoked_web_sessions;
