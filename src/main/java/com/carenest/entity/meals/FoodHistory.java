package com.carenest.entity.meals;

import com.carenest.entity.audit.JsonObjectConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Converter;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

/**
 * Một trường của thực phẩm đã đổi (hoặc sự kiện tạo, đổi trạng thái); chỉ thêm, không sửa. Lưu ở {@code audit_events}
 * loại {@code FOOD}: thực phẩm ở {@code entity_id}, trường và giá trị cũ/mới trong {@code changes}.
 */
@Getter
@Entity
@Table(name = "audit_events")
@SQLRestriction("entity_type = 'FOOD'")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FoodHistory {

    public static final String CREATED = "CREATED";
    public static final String UPDATED = "UPDATED";
    public static final String STATUS_CHANGED = "STATUS_CHANGED";
    public static final String PRICE_ADJUSTED = "PRICE_ADJUSTED";

    /** Trường đã đổi; cả ba null ở sự kiện tạo. */
    public record Change(String field, String oldValue, String newValue) {}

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
    private String entityType = "FOOD";

    @Column(name = "entity_id", nullable = false)
    private Long foodId;

    @Column(name = "actor_id")
    private Long userId;

    @Column(name = "at", nullable = false)
    private Instant changedAt;

    @Column(nullable = false, length = 64)
    private String action;

    /** Lý do đổi giá/NCC (số phụ lục, hợp đồng); null ở các sự kiện khác. */
    @Column(length = 500)
    private String reason;

    @Getter(AccessLevel.NONE)
    @Convert(converter = ChangeConverter.class)
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Change changes;

    public static FoodHistory of(
            Long foodId,
            Long userId,
            Instant changedAt,
            String action,
            String field,
            String oldValue,
            String newValue) {
        FoodHistory history = new FoodHistory();
        history.foodId = foodId;
        history.userId = userId;
        history.changedAt = changedAt;
        history.action = action;
        history.changes = new Change(field, oldValue, newValue);
        return history;
    }

    public static FoodHistory priceChange(
            Long foodId,
            Long userId,
            Instant changedAt,
            String field,
            String oldValue,
            String newValue,
            String reason) {
        FoodHistory history = of(foodId, userId, changedAt, PRICE_ADJUSTED, field, oldValue, newValue);
        history.reason = reason == null || reason.isBlank() ? null : reason;
        return history;
    }

    public String getField() {
        return changes == null ? null : changes.field();
    }

    public String getOldValue() {
        return changes == null ? null : changes.oldValue();
    }

    public String getNewValue() {
        return changes == null ? null : changes.newValue();
    }
}
