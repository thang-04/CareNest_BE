package com.carenest.entity.eduplan;

import com.carenest.utils.enums.EduPlanLevel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

// V269 (D28): dòng chung edu_plan_documents + bảng riêng edu_year_plans cùng id
@Entity
@Table(name = "edu_plan_documents")
@jakarta.persistence.SecondaryTable(
        name = "edu_year_plans",
        pkJoinColumns = @jakarta.persistence.PrimaryKeyJoinColumn(name = "id"))
@org.hibernate.annotations.SecondaryRow(table = "edu_year_plans", optional = false)
@org.hibernate.annotations.SQLRestriction("doc_type = 'YEAR'")
@jakarta.persistence.AttributeOverrides({
    @jakarta.persistence.AttributeOverride(
            name = "schoolYearId",
            column = @Column(name = "school_year_id", table = "edu_year_plans", nullable = false, updatable = false)),
    @jakarta.persistence.AttributeOverride(
            name = "ageGroupId",
            column = @Column(name = "age_group_id", table = "edu_year_plans", nullable = false, updatable = false)),
    @jakarta.persistence.AttributeOverride(
            name = "title",
            column = @Column(name = "title", table = "edu_year_plans", nullable = false, length = 150)),
    @jakarta.persistence.AttributeOverride(
            name = "description",
            column = @Column(name = "description", table = "edu_year_plans", nullable = false, length = 500)),
    @jakarta.persistence.AttributeOverride(
            name = "disabled",
            column = @Column(name = "disabled", table = "edu_year_plans", nullable = false)),
    @jakarta.persistence.AttributeOverride(
            name = "lastSaveRequestId",
            column = @Column(name = "last_save_request_id", table = "edu_year_plans")),
    @jakarta.persistence.AttributeOverride(
            name = "createdRequestId",
            column = @Column(name = "created_request_id", table = "edu_year_plans", updatable = false))
})
public class EduYearPlan extends EduPlan {
    public EduYearPlan() {
        docType = "YEAR";
    }

    @Override
    public EduPlanLevel getPlanLevel() {
        return EduPlanLevel.SCHOOL_YEAR;
    }
}
