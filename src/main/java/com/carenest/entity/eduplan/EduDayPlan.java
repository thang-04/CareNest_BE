package com.carenest.entity.eduplan;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;

/** V258: view ghép các dòng ngày thành bản tuần cho luồng duyệt và API (EDU-79, EDU-98). */
@Entity
@Table(name = "edu_day_plan_weeks")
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
