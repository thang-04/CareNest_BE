package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.SecondaryTable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SecondaryRow;
import org.hibernate.type.SqlTypes;

/** Kế hoạch chủ đề của lớp (EDU-78): dòng chung + edu_theme_plans cùng id. */
@Entity
@DiscriminatorValue("THEME")
@SecondaryTable(name = "edu_theme_plans", pkJoinColumns = @PrimaryKeyJoinColumn(name = "id"))
@SecondaryRow(table = "edu_theme_plans", optional = false)
public class EduThemePlan extends EduThemeScopedClassDoc {
    protected EduThemePlan() {}

    EduThemePlan(Long themeId) {
        super(themeId);
    }

    @Column(name = "content", table = "edu_theme_plans", nullable = false, columnDefinition = "jsonb")
    @JdbcTypeCode(SqlTypes.JSON)
    private String body = "{}";

    @Override
    protected String loadContent() {
        return body;
    }

    @Override
    protected void storeContent(String value) {
        body = value;
    }

    @Override
    public String getKind() {
        return THEME;
    }
}
