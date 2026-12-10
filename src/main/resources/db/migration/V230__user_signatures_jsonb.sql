-- SIG-01: mỗi tài khoản chỉ vài ảnh chữ ký, luôn đọc/ghi cùng tài khoản; biên bản đã ký chép ảnh vào snapshot nên không
-- tham chiếu dòng chữ ký ⇒ mảng JSON trên user_accounts
-- [{id, storageKey, contentType, sizeBytes, defaultSignature, createdAt}]. Giữ id cũ để đường dẫn API cũ còn đúng.
ALTER TABLE user_accounts ADD COLUMN signatures JSONB NOT NULL DEFAULT '[]';
UPDATE user_accounts u
SET signatures = s.signatures
FROM (SELECT user_id,
             jsonb_agg(jsonb_build_object(
                           'id', id, 'storageKey', storage_key, 'contentType', content_type, 'sizeBytes', size_bytes,
                           'defaultSignature', is_default,
                           'createdAt', to_char(created_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"'))
                       ORDER BY id) AS signatures
      FROM user_signatures
      GROUP BY user_id) s
WHERE u.id = s.user_id;
ALTER TABLE user_accounts
    ADD CONSTRAINT ck_user_accounts_signatures_array CHECK (jsonb_typeof(signatures) = 'array');
DROP TABLE user_signatures;
