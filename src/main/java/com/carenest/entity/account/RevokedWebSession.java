package com.carenest.entity.account;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLRestriction;

/** Phiên Web bị thay thế (AUTH-28) hoặc đã đăng xuất; access token còn hạn mang sid này bị từ chối tới expiresAt. */
@Getter
@Entity
@Table(name = "auth_tokens")
@SQLRestriction("kind = 'REVOKED_SESSION'")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RevokedWebSession {
    @Id
    @Column(name = "token_key", length = 64)
    private String sessionId;

    @Getter(AccessLevel.NONE)
    @Column(nullable = false, updatable = false, length = 20)
    private String kind = "REVOKED_SESSION";

    @Column(name = "keycloak_user_id", length = 36, nullable = false)
    private String keycloakUserId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant revokedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    // REPLACED | ENDED (WebSessionRevocations.Reason)
    @Column(name = "purpose", length = 20, nullable = false)
    private String reason;

    public RevokedWebSession(
            String sessionId, String keycloakUserId, Instant revokedAt, Instant expiresAt, String reason) {
        this.sessionId = sessionId;
        this.keycloakUserId = keycloakUserId;
        this.revokedAt = revokedAt;
        this.expiresAt = expiresAt;
        this.reason = reason;
    }
}
