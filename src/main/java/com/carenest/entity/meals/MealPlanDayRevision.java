package com.carenest.entity.meals;

import com.carenest.entity.audit.JsonObjectConverter;
import com.carenest.utils.enums.MealSession;
import com.carenest.utils.enums.MenuBlock;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Converter;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

/**
 * Một lần sửa ngoại lệ một ngày của thực đơn tuần đã công bố (NUT-08, P-39); chỉ thêm, không sửa, không xóa. Lưu ở
 * {@code audit_events} loại {@code MEAL_PLAN_DAY}: tuần ở {@code entity_id}, nội dung trước–sau trong {@code changes}.
 */
@Getter
@Entity
@Table(name = "audit_events")
@SQLRestriction("entity_type = 'MEAL_PLAN_DAY'")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MealPlanDayRevision {

    private static final String AMENDED = "AMENDED";

    /** Món lúc sửa; giữ tên để lịch sử đọc được cả khi món đổi tên sau này. */
    public record Item(MealSession session, MenuBlock block, Long dishId, String dishName) {}

    /** Cảnh báo kiểm cân đối của ngày lúc sửa (không chặn lưu). */
    public record Issue(String severity, String code, String message) {}

    /** Nội dung ngày trước và sau khi sửa. */
    public record Change(
            LocalDate menuDate,
            String beforeNote,
            List<Item> beforeItems,
            String afterNote,
            List<Item> afterItems,
            List<Issue> issues) {}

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
    private String entityType = "MEAL_PLAN_DAY";

    @Getter(AccessLevel.NONE)
    @Column(nullable = false, updatable = false, length = 64)
    private String action = AMENDED;

    @Column(name = "entity_id", nullable = false)
    private Long weekId;

    @Getter(AccessLevel.NONE)
    @Convert(converter = ChangeConverter.class)
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Change changes;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "actor_id", nullable = false)
    private Long changedBy;

    @Column(name = "at", nullable = false)
    private Instant changedAt;

    public static MealPlanDayRevision of(
            Long weekId,
            LocalDate menuDate,
            String beforeNote,
            List<Item> beforeItems,
            String afterNote,
            List<Item> afterItems,
            String reason,
            List<Issue> issues,
            Long changedBy,
            Instant changedAt) {
        MealPlanDayRevision revision = new MealPlanDayRevision();
        revision.weekId = weekId;
        revision.changes = new Change(
                menuDate,
                beforeNote == null ? "" : beforeNote,
                List.copyOf(beforeItems),
                afterNote == null ? "" : afterNote,
                List.copyOf(afterItems),
                List.copyOf(issues));
        revision.reason = reason;
        revision.changedBy = changedBy;
        revision.changedAt = changedAt;
        return revision;
    }

    public LocalDate getMenuDate() {
        return changes.menuDate();
    }

    public String getBeforeNote() {
        return changes.beforeNote();
    }

    public List<Item> getBeforeItems() {
        return listOrEmpty(changes.beforeItems());
    }

    public String getAfterNote() {
        return changes.afterNote();
    }

    public List<Item> getAfterItems() {
        return listOrEmpty(changes.afterItems());
    }

    public List<Issue> getIssues() {
        return listOrEmpty(changes.issues());
    }

    private static <T> List<T> listOrEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }
}
