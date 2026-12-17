package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Lịch sử thao tác; lưu tên, vai trò lúc thao tác để lịch sử không đổi khi tài khoản đổi tên. */
@Getter
@Entity
@Table(name = "edu_plan_events")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduPlanEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // V275: id kế hoạch năm/tổ = id dòng edu_plan_documents ⇒ sự kiện gắn thẳng document_id
    @Column(name = "document_id", nullable = false, updatable = false)
    private Long yearPlanId;

    public void initializeOwner(EduPlan plan) {
        if (yearPlanId != null && !yearPlanId.equals(plan.getId()))
            throw new IllegalArgumentException("Plan owner differs");
        yearPlanId = plan.getId();
    }

    // D28: mã thao tác (enum); câu hiển thị, màu dựng từ enum khi đọc
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "action", nullable = false, length = 30)
    @lombok.Getter(lombok.AccessLevel.NONE)
    private com.carenest.utils.enums.EduPlanEventAction type;

    @Column(name = "actor_id")
    private Long actorId;

    @Column(name = "actor_name", nullable = false, length = 100)
    private String actorName;

    // Vai trò lúc thao tác (mã); nhãn dịch khi đọc
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "actor_role", length = 30)
    private com.carenest.utils.enums.EduActorRole actorRole;

    @Column(columnDefinition = "text")
    private String note;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    /** Spec 004: hạn mới khi Hiệu trưởng mở khóa (action = unlock). */
    @Column(name = "deadline")
    private LocalDate deadline;

    public EduPlanEvent withDeadline(LocalDate value) {
        deadline = value;
        return this;
    }

    /** Mã kế hoạch năm/tổ trả API (giữ chuỗi cũ: SUBMIT, ISSUE, RETURN, unlock…). */
    public String getAction() {
        return type.planCode();
    }

    public com.carenest.utils.enums.EduPlanEventAction getType() {
        return type;
    }

    public String getActorRoleLabel() {
        return actorRole == null ? null : actorRole.planLabel();
    }

    public String getTone() {
        return type.tone();
    }

    /** Câu hiển thị; tạo phiên bản cần số phiên bản mới và bản nguồn. */
    public String actionLabel(Integer versionNo, Integer sourceVersionNo) {
        return type.label(getActorRoleLabel(), deadline, versionNo, sourceVersionNo);
    }

    /** action: mã enum (SUBMIT, APPROVE, ISSUE, RETURN, UNLOCK…, không phân biệt hoa thường); vai trò theo nhãn. */
    public static EduPlanEvent of(
            Long yearPlanId,
            String action,
            Long actorId,
            String actorName,
            String actorRoleLabel,
            String note,
            Instant occurredAt) {
        EduPlanEvent event = new EduPlanEvent();
        event.yearPlanId = yearPlanId;
        event.type = com.carenest.utils.enums.EduPlanEventAction.valueOf(action.toUpperCase(java.util.Locale.ROOT));
        event.actorId = actorId;
        event.actorName = actorName;
        event.actorRole = com.carenest.utils.enums.EduActorRole.fromLabel(actorRoleLabel);
        event.note = note;
        event.occurredAt = occurredAt;
        return event;
    }
}
