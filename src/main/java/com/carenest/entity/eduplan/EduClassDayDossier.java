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

/** Kế hoạch giáo dục ngày (ds_): gốc duyệt các giáo án ngày của một chủ đề. */
@Getter
@Entity
@Table(name = "edu_class_day_dossiers")
@DiscriminatorValue(EduClassDoc.DOSSIER)
@PrimaryKeyJoinColumn(name = "id")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduClassDayDossier extends EduClassDoc {
    // Chép lớp + kế hoạch tổ của bảng định danh để FK ghép và unique tự nhiên nằm ở bảng con
    @Getter(AccessLevel.NONE)
    @Column(name = "classroom_id", nullable = false, updatable = false)
    private Long ownerClassroomId;

    @Getter(AccessLevel.NONE)
    @Column(name = "team_plan_id", nullable = false, updatable = false)
    private Long ownerPlanId;

    @Column(name = "theme_id", nullable = false, updatable = false)
    private Long themeId;

    @Override
    void assignKeys(Long classroomId, Long yearPlanId, Long themeId, LocalDate weekStart) {
        this.ownerClassroomId = classroomId;
        this.ownerPlanId = yearPlanId;
        this.themeId = themeId;
    }
}
