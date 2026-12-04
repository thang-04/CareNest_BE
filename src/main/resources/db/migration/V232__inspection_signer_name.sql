-- INS-03: chốt biên bản kiểm thực không còn ảnh chữ ký, chỉ ghi tên người ký (trống ⇒ trường ký tay trên bản in)
-- ⇒ bỏ sổ ảnh chữ ký của tài khoản; tệp ảnh cũ trên kho S3 không còn được tham chiếu.
ALTER TABLE user_accounts DROP CONSTRAINT IF EXISTS ck_user_accounts_signatures_array;
ALTER TABLE user_accounts DROP COLUMN signatures;

-- Biên bản đã chốt: tên người ký lấy theo tài khoản đã ký, bỏ thông tin ảnh
UPDATE inspection_sheets
SET signature = (signature - 'imageKey' - 'contentType' - 'sizeBytes')
                || jsonb_build_object('signerName', signature -> 'signedByName')
WHERE signature IS NOT NULL;

UPDATE inspection_sheets
SET history = (SELECT coalesce(jsonb_agg(e - 'imageKey' ORDER BY ord), '[]'::jsonb)
               FROM jsonb_array_elements(history) WITH ORDINALITY AS h(e, ord))
WHERE history @? '$[*].imageKey';
