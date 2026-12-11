package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.time.LocalDate;
import lombok.Getter;

/** Tài liệu lớp theo một tuần dạy: kế hoạch tuần, giáo án ngày. */
@Getter
@MappedSuperclass
public abstract class EduWeekScopedClassDoc extends EduThemeScopedClassDoc {
    // Kế hoạch tuần: cột ở bảng riêng edu_week_plans (giáo án tuần chưa là entity, D28)
    @Column(name = "week_start", table = "edu_week_plans", updatable = false)
    private LocalDate weekStart;

    protected EduWeekScopedClassDoc() {}

    protected EduWeekScopedClassDoc(Long themeId, LocalDate weekStart) {
        super(themeId);
        this.weekStart = weekStart;
    }
}
