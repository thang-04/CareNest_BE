package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import lombok.Getter;

/** Tài liệu lớp thuộc một chủ đề: kế hoạch chủ đề, hồ sơ giáo án ngày, kế hoạch tuần, giáo án ngày. */
@Getter
@Entity
public abstract class EduThemeScopedClassDoc extends EduClassDoc {
    @Column(name = "theme_id", nullable = false, updatable = false)
    private Long themeId;

    protected EduThemeScopedClassDoc() {}

    protected EduThemeScopedClassDoc(Long themeId) {
        this.themeId = themeId;
    }
}
