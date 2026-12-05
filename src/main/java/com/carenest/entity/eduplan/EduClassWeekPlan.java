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

/** Kế hoạch tuần (wp_), con của kế hoạch chủ đề cùng lớp + kế hoạch tổ + chủ đề. */
@Getter
@Entity
@Table(name = "edu_class_week_plans")
@DiscriminatorValue(EduClassDoc.WEEK)
@PrimaryKeyJoinColumn(name = "id")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduClassWeekPlan extends EduClassDoc {
    // Chép lớp + kế hoạch tổ của bảng định danh để FK ghép và unique tự nhiên nằm ở bảng con
    @Getter(AccessLevel.NONE)
    @Column(name = "classroom_id", nullable = false, updatable = false)
    private Long ownerClassroomId;

    @Getter(AccessLevel.NONE)
    @Column(name = "team_plan_id", nullable = false, updatable = false)
    private Long ownerPlanId;

    @Column(name = "theme_id", nullable = false, updatable = false)
    private Long themeId;

    @Column(name = "week_start", nullable = false, updatable = false)
    private LocalDate weekStart;

    @Override
    void assignKeys(Long classroomId, Long yearPlanId, Long themeId, LocalDate weekStart) {
        this.ownerClassroomId = classroomId;
        this.ownerPlanId = yearPlanId;
        this.themeId = themeId;
        this.weekStart = weekStart;
    }
}
