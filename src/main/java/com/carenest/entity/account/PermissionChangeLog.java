package com.carenest.entity.account;

import com.carenest.entity.audit.JsonObjectConverter;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.PermissionScope;
import com.carenest.utils.enums.PermissionState;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Converter;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

/**
 * Một dòng lịch sử phân quyền (AUTH-14); chỉ thêm, không sửa/xóa. Đích là đúng một trong role hoặc user. Lưu ở
 * {@code audit_events} loại {@code PERMISSION}: role ở {@code entity_key}, user ở {@code entity_id}, mã quyền ở
 * {@code action}, trạng thái/phạm vi trước–sau trong {@code changes}.
 */
@Getter
@Entity
@Table(name = "audit_events")
@SQLRestriction("entity_type = 'PERMISSION'")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PermissionChangeLog {

    /** Chi tiết trước–sau của một lần đổi quyền. */
    public record Change(
            UUID batchId,
            PermissionState beforeState,
            PermissionState afterState,
            PermissionScope beforeScope,
            PermissionScope afterScope,
            Long beforeCampusId,
            Long afterCampusId) {}

    @Converter
    public static class ChangeConverter extends JsonObjectConverter<Change> {
        public ChangeConverter() {
            super(Change.class);
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Getter(AccessLevel.NONE)
    @Column(name = "entity_type", nullable = false, updatable = false, length = 30)
    private String entityType = "PERMISSION";

    @Column(name = "actor_id", nullable = false, updatable = false)
    private Long actorUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_key", updatable = false, length = 64)
    private CareNestRole targetRole;

    @Column(name = "entity_id", updatable = false)
    private Long targetUserId;

    @Column(name = "action", nullable = false, updatable = false, length = 64)
    private String permissionCode;

    @Getter(AccessLevel.NONE)
    @Convert(converter = ChangeConverter.class)
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Change changes;

    @Column(nullable = false, updatable = false, length = 500)
    private String reason;

    @CreationTimestamp
    @Column(name = "at", nullable = false, updatable = false)
    private Instant changedAt;

    public static PermissionChangeLog forRole(
            UUID batchId,
            Long actorUserId,
            CareNestRole targetRole,
            String permissionCode,
            PermissionState before,
            PermissionState after,
            String reason) {
        PermissionChangeLog log = base(batchId, actorUserId, permissionCode, before, after, reason);
        log.targetRole = targetRole;
        return log;
    }

    public static PermissionChangeLog forUser(
            UUID batchId,
            Long actorUserId,
            Long targetUserId,
            String permissionCode,
            PermissionState before,
            PermissionState after,
            String reason) {
        PermissionChangeLog log = base(batchId, actorUserId, permissionCode, before, after, reason);
        log.targetUserId = targetUserId;
        return log;
    }

    /** Phạm vi GRANT trước/sau (AUTH-20); chỉ ngoại lệ từng người có phạm vi. */
    public PermissionChangeLog withScopes(PermissionScope before, PermissionScope after) {
        Change c = changes;
        changes = new Change(
                c.batchId(), c.beforeState(), c.afterState(), before, after, c.beforeCampusId(), c.afterCampusId());
        return this;
    }

    /** Điểm trường được giao cụ thể trước/sau; null = điểm trường PHT đang phân công. */
    public PermissionChangeLog withCampuses(Long before, Long after) {
        Change c = changes;
        changes = new Change(
                c.batchId(), c.beforeState(), c.afterState(), c.beforeScope(), c.afterScope(), before, after);
        return this;
    }

    public UUID getBatchId() {
        return changes.batchId();
    }

    public PermissionState getBeforeState() {
        return changes.beforeState();
    }

    public PermissionState getAfterState() {
        return changes.afterState();
    }

    public PermissionScope getBeforeScope() {
        return changes.beforeScope();
    }

    public PermissionScope getAfterScope() {
        return changes.afterScope();
    }

    public Long getBeforeCampusId() {
        return changes.beforeCampusId();
    }

    public Long getAfterCampusId() {
        return changes.afterCampusId();
    }

    private static PermissionChangeLog base(
            UUID batchId,
            Long actorUserId,
            String permissionCode,
            PermissionState before,
            PermissionState after,
            String reason) {
        PermissionChangeLog log = new PermissionChangeLog();
        log.actorUserId = actorUserId;
        log.permissionCode = permissionCode;
        log.changes = new Change(batchId, before, after, null, null, null, null);
        log.reason = reason;
        return log;
    }
}
