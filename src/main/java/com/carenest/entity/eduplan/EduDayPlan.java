package com.carenest.entity.eduplan;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** Giáo án 5 ngày của một tuần; content.week = kế hoạch tuần GVCN sửa (EDU-79). */
@Entity
@Table(name = "edu_day_plans")
public class EduDayPlan extends EduWeekScopedClassDoc {
    protected EduDayPlan() {}

    EduDayPlan(Long themeId, LocalDate weekStart) {
        super(themeId, weekStart);
    }

    @Override
    public String getKind() {
        return DAY;
    }
}
