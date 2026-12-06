package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Một lượt duyệt của kế hoạch năm học / tổ (bảng edu_plan_approvals, thay cột approvals JSON). */
@Getter
@Embeddable
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class EduPlanApproval {
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "approver_name", length = 150)
    private String approverName;

    @Column(name = "role_key", length = 30)
    private String roleKey;

    @Column(name = "round", nullable = false)
    private int round;

    @Column(name = "note", columnDefinition = "text")
    private String note;

    @Column(name = "approved_at")
    private Instant approvedAt;
}
