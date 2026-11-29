package com.carenest.entity.account;

import com.carenest.utils.enums.PermissionEffect;
import com.carenest.utils.enums.PermissionScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * Ngoại lệ quyền của một người (GRANT/REVOKE) so với ma trận role của họ. Dùng chung bảng {@code permission_grants}
 * với {@link RolePermission}; entity này chỉ thấy dòng người.
 */
@Getter
@Entity
@Table(name = "permission_grants")
@SQLRestriction("user_id IS NOT NULL")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserPermissionOverride {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "permission_code", nullable = false, updatable = false, length = 64)
    private String permissionCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private PermissionEffect effect;

    // AUTH-20: chỉ GRANT có phạm vi (CHECK DB); REVOKE luôn null
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private PermissionScope scope;

    // Điểm trường được giao cụ thể (chỉ GRANT phạm vi CAMPUS); null = điểm trường PHT đang phân công
    @Column(name = "campus_id")
    private Long campusId;

    // AUTH-30: năm học của việc giao riêng; năm đóng thì dòng hết hiệu lực. Null chỉ khi hệ thống chưa có năm học nào
    @Column(name = "school_year_id")
    private Long schoolYearId;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "granted_by", nullable = false)
    private Long createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static UserPermissionOverride create(
            Long userId, String permissionCode, PermissionEffect effect, String reason, Long createdBy) {
        return create(userId, permissionCode, effect, defaultScope(effect), null, reason, createdBy);
    }

    public static UserPermissionOverride create(
            Long userId,
            String permissionCode,
            PermissionEffect effect,
            PermissionScope scope,
            String reason,
            Long createdBy) {
        return create(userId, permissionCode, effect, scope, null, reason, createdBy);
    }

    public static UserPermissionOverride create(
            Long userId,
            String permissionCode,
            PermissionEffect effect,
            PermissionScope scope,
            Long campusId,
            String reason,
            Long createdBy) {
        UserPermissionOverride override = new UserPermissionOverride();
        override.userId = userId;
        override.permissionCode = permissionCode;
        override.effect = effect;
        override.scope = scope;
        override.campusId = campusId;
        override.reason = reason;
        override.createdBy = createdBy;
        return override;
    }

    public void change(
            PermissionEffect newEffect, PermissionScope newScope, Long newCampusId, String newReason, Long changedBy) {
        this.effect = newEffect;
        this.scope = newScope;
        this.campusId = newCampusId;
        this.reason = newReason;
        this.createdBy = changedBy;
    }

    public void assignSchoolYear(Long newSchoolYearId) {
        this.schoolYearId = newSchoolYearId;
    }

    public static PermissionScope defaultScope(PermissionEffect effect) {
        return effect == PermissionEffect.GRANT ? PermissionScope.CAMPUS : null;
    }
}
