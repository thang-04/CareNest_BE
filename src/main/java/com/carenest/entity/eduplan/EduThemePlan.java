package com.carenest.entity.eduplan;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Kế hoạch chủ đề của lớp (EDU-78). */
@Entity
@Table(name = "edu_theme_plan_docs")
public class EduThemePlan extends EduThemeScopedClassDoc {
    protected EduThemePlan() {}

    EduThemePlan(Long themeId) {
        super(themeId);
    }

    @Override
    public String getKind() {
        return THEME;
    }
}
