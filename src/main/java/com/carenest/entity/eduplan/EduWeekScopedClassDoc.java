package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import java.time.LocalDate;
import lombok.Getter;

/** Tài liệu lớp theo một tuần dạy: kế hoạch tuần, giáo án ngày. */
@Getter
@Entity
public abstract class EduWeekScopedClassDoc extends EduThemeScopedClassDoc {
    @Column(name = "week_start", nullable = false, updatable = false)
    private LocalDate weekStart;

    protected EduWeekScopedClassDoc() {}

    protected EduWeekScopedClassDoc(Long themeId, LocalDate weekStart) {
        super(themeId);
        this.weekStart = weekStart;
    }
}
