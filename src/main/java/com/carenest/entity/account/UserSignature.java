package com.carenest.entity.account;

import java.time.Instant;

/**
 * Ảnh chữ ký của một tài khoản nhân sự (SIG-01); ảnh nằm trong kho tệp theo {@code storageKey}. Lưu trong cột jsonb
 * {@code user_accounts.signatures} (tối đa vài ảnh, luôn đọc/ghi cùng tài khoản); {@code id} duy nhất trong tài khoản.
 */
public record UserSignature(
        Long id, String storageKey, String contentType, int sizeBytes, boolean defaultSignature, Instant createdAt) {

    public static UserSignature of(
            Long id, String storageKey, String contentType, int sizeBytes, boolean defaultSignature, Instant at) {
        return new UserSignature(id, storageKey, contentType, sizeBytes, defaultSignature, at);
    }

    UserSignature withDefault(boolean value) {
        return new UserSignature(id, storageKey, contentType, sizeBytes, value, createdAt);
    }
}
