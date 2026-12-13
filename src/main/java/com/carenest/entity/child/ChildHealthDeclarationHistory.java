package com.carenest.entity.child;

import com.carenest.utils.enums.HealthDeclarationAction;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.StringJoiner;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

/**
 * Lịch sử khai báo sức khỏe, chỉ thêm; lưu chung bảng {@code child_history} với category HEALTH_DECLARATION (V283).
 * {@code changes} = {@code {allergy, history}} (JSON trước/sau), mỗi khóa chỉ có khi phần đó đổi (sửa khai báo, phiếu
 * khám); khai báo lần đầu khi tiếp nhận không có.
 */
@Getter
@Entity
@Table(name = "child_history")
@SQLRestriction("category = 'HEALTH_DECLARATION'")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChildHealthDeclarationHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "child_id", nullable = false, updatable = false)
    private Long childId;

    @Column(nullable = false, updatable = false, length = 24)
    private String category = "HEALTH_DECLARATION";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private HealthDeclarationAction action;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(updatable = false, length = 500)
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(updatable = false, columnDefinition = "jsonb")
    private String changes;

    public static ChildHealthDeclarationHistory record(
            Long childId, HealthDeclarationAction action, Long userId, String note, Instant at) {
        return record(childId, action, userId, note, null, null, at);
    }

    public static ChildHealthDeclarationHistory record(
            Long childId,
            HealthDeclarationAction action,
            Long userId,
            String note,
            String allergyChangeJson,
            String historyChangeJson,
            Instant at) {
        ChildHealthDeclarationHistory entry = new ChildHealthDeclarationHistory();
        entry.childId = childId;
        entry.action = action;
        entry.userId = userId;
        entry.note = note;
        entry.changes = changesOf(allergyChangeJson, historyChangeJson);
        entry.createdAt = at;
        return entry;
    }

    // Hai phần đổi là JSON hợp lệ do service tạo; ghép thành một object, bỏ khóa của phần không đổi.
    private static String changesOf(String allergyChangeJson, String historyChangeJson) {
        if (allergyChangeJson == null && historyChangeJson == null) {
            return null;
        }
        StringJoiner json = new StringJoiner(",", "{", "}");
        if (allergyChangeJson != null) {
            json.add("\"allergy\":" + allergyChangeJson);
        }
        if (historyChangeJson != null) {
            json.add("\"history\":" + historyChangeJson);
        }
        return json.toString();
    }
}
