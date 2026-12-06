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

/** Kế hoạch giáo dục chủ đề theo học kỳ (sp_): gốc duyệt của lớp + kế hoạch tổ + học kỳ. */
@Getter
@Entity
@Table(name = "edu_class_semester_plans")
@DiscriminatorValue(EduClassDoc.SEMESTER)
@PrimaryKeyJoinColumn(name = "id")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduClassSemesterPlan extends EduClassDoc {
    // Chép lớp + kế hoạch tổ của bảng định danh để FK ghép và unique tự nhiên nằm ở bảng con
    @Getter(AccessLevel.NONE)
    @Column(name = "classroom_id", nullable = false, updatable = false)
    private Long ownerClassroomId;

    @Getter(AccessLevel.NONE)
    @Column(name = "team_plan_id", nullable = false, updatable = false)
    private Long ownerPlanId;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "semester_no", nullable = false, updatable = false)
    private Integer semesterNo;

    void assignSemester(int semesterNo) {
        this.semesterNo = semesterNo;
    }

    @Override
    void assignKeys(Long classroomId, Long yearPlanId, Long themeId, LocalDate weekStart) {
        this.ownerClassroomId = classroomId;
        this.ownerPlanId = yearPlanId;
    }
}
