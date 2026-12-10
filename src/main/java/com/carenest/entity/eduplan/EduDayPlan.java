package com.carenest.entity.eduplan;

import java.time.LocalDate;

/**
 * Giáo án tuần ghép từ các dòng ngày (V258, EDU-79, EDU-98). D28 bước 2b: chưa là entity, repository đọc/ghi qua
 * edu_day_plan_weeks; bước 2c chuyển sang dòng ngày trong Java.
 */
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
