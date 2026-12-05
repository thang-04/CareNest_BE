package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Lịch chủ đề nhánh của lớp (bp_), không mang trạng thái duyệt riêng. */
@Getter
@Entity
@Table(name = "edu_class_branch_calendars")
@DiscriminatorValue(EduClassDoc.BRANCH)
@PrimaryKeyJoinColumn(name = "id")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduClassBranchCalendar extends EduClassDoc {
    // Chép lớp + kế hoạch tổ của bảng định danh để FK ghép và unique tự nhiên nằm ở bảng con
    @Getter(AccessLevel.NONE)
    @Column(name = "classroom_id", nullable = false, updatable = false)
    private Long ownerClassroomId;

    @Getter(AccessLevel.NONE)
    @Column(name = "team_plan_id", nullable = false, updatable = false)
    private Long ownerPlanId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "duration_policy_snapshot", columnDefinition = "jsonb")
    private String durationPolicySnapshot;

    @Override
    public void setDurationPolicySnapshot(String snapshot) {
        this.durationPolicySnapshot = snapshot;
    }

    @Override
    void assignKeys(Long classroomId, Long yearPlanId, Long themeId, LocalDate weekStart) {
        this.ownerClassroomId = classroomId;
        this.ownerPlanId = yearPlanId;
    }
}
