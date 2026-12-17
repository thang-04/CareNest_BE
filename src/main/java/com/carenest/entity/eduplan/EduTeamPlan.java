package com.carenest.entity.eduplan;

import com.carenest.utils.enums.EduPlanLevel;
import jakarta.persistence.*;

// V275 (D28): dòng chung edu_plan_documents + bảng riêng edu_team_plans cùng id
@Entity
@Table(name = "edu_plan_documents")
@jakarta.persistence.SecondaryTable(
        name = "edu_team_plans",
        pkJoinColumns = @jakarta.persistence.PrimaryKeyJoinColumn(name = "id"))
@org.hibernate.annotations.SecondaryRow(table = "edu_team_plans", optional = false)
@org.hibernate.annotations.SQLRestriction("doc_type = 'TEAM'")
@jakarta.persistence.AttributeOverrides({
    @jakarta.persistence.AttributeOverride(
            name = "schoolYearId",
            column = @Column(name = "school_year_id", table = "edu_team_plans", nullable = false, updatable = false)),
    @jakarta.persistence.AttributeOverride(
            name = "ageGroupId",
            column = @Column(name = "age_group_id", table = "edu_team_plans", nullable = false, updatable = false)),
    @jakarta.persistence.AttributeOverride(
            name = "title",
            column = @Column(name = "title", table = "edu_team_plans", nullable = false, length = 150)),
    @jakarta.persistence.AttributeOverride(
            name = "description",
            column = @Column(name = "description", table = "edu_team_plans", nullable = false, length = 500)),
    @jakarta.persistence.AttributeOverride(
            name = "disabled",
            column = @Column(name = "disabled", table = "edu_team_plans", nullable = false)),
    @jakarta.persistence.AttributeOverride(
            name = "lastSaveRequestId",
            column = @Column(name = "last_save_request_id", table = "edu_team_plans")),
    @jakarta.persistence.AttributeOverride(
            name = "createdRequestId",
            column = @Column(name = "created_request_id", table = "edu_team_plans", updatable = false))
})
public class EduTeamPlan extends EduPlan {
    @Column(name = "previous_year_plan_id", table = "edu_team_plans")
    private Long previousSourcePlanId;

    public EduTeamPlan() {
        docType = "TEAM";
    }

    @Override
    public EduPlanLevel getPlanLevel() {
        return EduPlanLevel.TEAM;
    }

    @Override
    @Access(AccessType.PROPERTY)
    @Column(name = "year_plan_id", table = "edu_team_plans")
    public Long getCurriculumSourcePlanId() {
        return curriculumSourcePlanId;
    }

    protected void setCurriculumSourcePlanId(Long value) {
        curriculumSourcePlanId = value;
    }

    public Long getPreviousSourcePlanId() {
        return previousSourcePlanId;
    }

    public void changeCurriculumSource(Long sourceId, java.time.Instant now) {
        if (java.util.Objects.equals(curriculumSourcePlanId, sourceId)) return;
        previousSourcePlanId = curriculumSourcePlanId;
        curriculumSourcePlanId = sourceId;
        returnToDraft(now);
        contentRevision++;
        lastSaveRequestId = null;
    }
}
