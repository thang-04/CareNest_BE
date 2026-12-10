package com.carenest.entity.account;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLRestriction;

/** Bộ đếm số lần gửi OTP/SMS theo bucket; lưu ở {@code auth_tokens} loại {@code OTP_LIMIT}, attempts = số lần đã gửi. */
@Getter
@Entity
@Table(name = "auth_tokens")
@SQLRestriction("kind = 'OTP_LIMIT'")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OtpSendLimit {
    @Id
    @Column(name = "token_key", length = 64)
    private String bucketHash;

    @Getter(AccessLevel.NONE)
    @Column(nullable = false, updatable = false, length = 20)
    private String kind = "OTP_LIMIT";

    @Column(name = "attempts", nullable = false)
    private int used;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
}
