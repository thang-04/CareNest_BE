package com.carenest.entity.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLRestriction;

/**
 * Mã kích hoạt hiện hành của một tài khoản phụ huynh (AUTH-18, ADR-0026). Chỉ lưu hash, không lưu mã gốc. Lưu ở
 * {@code auth_tokens} loại {@code ACTIVATION}, khóa = id tài khoản nên mỗi tài khoản một dòng.
 */
@Getter
@Entity
@Table(name = "auth_tokens")
@SQLRestriction("kind = 'ACTIVATION'")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ParentActivationCode {
    public static final int MAX_FAILED_ATTEMPTS = 5;

    @Getter(AccessLevel.NONE)
    @Id
    @Column(name = "token_key", length = 64)
    private String tokenKey;

    @Getter(AccessLevel.NONE)
    @Column(nullable = false, updatable = false, length = 20)
    private String kind = "ACTIVATION";

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "secret_hash", nullable = false, length = 64)
    private String codeHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "attempts", nullable = false)
    private int failedAttempts;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    @Column(name = "consumed_at")
    private Instant activatedAt;

    @Column(name = "created_at", nullable = false, updatable = false, insertable = false)
    private Instant createdAt;

    public static ParentActivationCode issue(Long userId, String codeHash, Instant sentAt, Instant expiresAt) {
        ParentActivationCode row = new ParentActivationCode();
        row.tokenKey = userId.toString();
        row.userId = userId;
        row.reissue(codeHash, sentAt, expiresAt);
        return row;
    }

    /** Gửi lại: mã mới thay mã cũ, đếm lần sai lại từ đầu. */
    public void reissue(String codeHash, Instant sentAt, Instant expiresAt) {
        this.codeHash = codeHash;
        this.sentAt = sentAt;
        this.expiresAt = expiresAt;
        this.failedAttempts = 0;
    }

    public boolean usable(Instant now) {
        return activatedAt == null && failedAttempts < MAX_FAILED_ATTEMPTS && now.isBefore(expiresAt);
    }

    public void failAttempt() {
        failedAttempts = Math.min(MAX_FAILED_ATTEMPTS, failedAttempts + 1);
    }

    public void markActivated(Instant now) {
        activatedAt = now;
    }
}
