package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.PrimaryKeyJoinColumn;
import jakarta.persistence.SecondaryTable;
import java.time.LocalDate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SecondaryRow;
import org.hibernate.type.SqlTypes;

/** Kế hoạch tuần của lớp: dòng chung + edu_week_plans cùng id (theme_plan_id do trigger bảng điền, V277). */
@Entity
@DiscriminatorValue("WEEK")
@SecondaryTable(name = "edu_week_plans", pkJoinColumns = @PrimaryKeyJoinColumn(name = "id"))
@SecondaryRow(table = "edu_week_plans", optional = false)
public class EduWeekPlan extends EduWeekScopedClassDoc {
    protected EduWeekPlan() {}

    EduWeekPlan(Long themeId, LocalDate weekStart) {
        super(themeId, weekStart);
    }

    @Column(name = "content", table = "edu_week_plans", nullable = false, columnDefinition = "jsonb")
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
        return WEEK;
    }
}
