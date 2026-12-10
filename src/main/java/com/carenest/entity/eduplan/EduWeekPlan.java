package com.carenest.entity.eduplan;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** Kế hoạch tuần của lớp. */
@Entity
@Table(name = "edu_week_plan_docs")
public class EduWeekPlan extends EduWeekScopedClassDoc {
    protected EduWeekPlan() {}

    EduWeekPlan(Long themeId, LocalDate weekStart) {
        super(themeId, weekStart);
    }

    @Override
    public String getKind() {
        return WEEK;
    }
}
