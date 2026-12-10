package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DiscriminatorFormula;

/**
 * Chủ đề nhánh: một bảng cho mẫu của kế hoạch ({@link EduPlanBranchTemplate}, classroom_id rỗng) và nhánh của lớp
 * ({@link EduClassBranch}, có classroom_id, V263). Truy vấn theo lớp con tự lọc đúng loại.
 */
@Getter
@Entity
@Table(name = "edu_branches")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorFormula("case when classroom_id is null then 'T' else 'C' end")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class EduBranch {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @org.hibernate.annotations.Formula("coalesce(school_year_plan_id, team_plan_id)")
    private Long yearPlanId;

    @Column(name = "school_year_plan_id", updatable = false)
    private Long schoolYearPlanId;

    @Column(name = "team_plan_id", updatable = false)
    private Long teamPlanId;

    @Column(name = "theme_id", nullable = false)
    private Long themeId;

    // Mẫu: bản mẫu của phiên bản trước; nhánh lớp: mẫu đã lấy
    @Column(name = "source_branch_id")
    private Long sourceTemplateId;

    @Column(name = "lineage_id")
    private Long lineageId;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    public void initializeOwner(EduPlan plan) {
        if (yearPlanId != null && !yearPlanId.equals(plan.getId()))
            throw new IllegalArgumentException("Plan owner differs");
        yearPlanId = plan.getId();
        schoolYearPlanId =
                plan.getPlanLevel() == com.carenest.utils.enums.EduPlanLevel.SCHOOL_YEAR ? plan.getId() : null;
        teamPlanId = plan.getPlanLevel() == com.carenest.utils.enums.EduPlanLevel.TEAM ? plan.getId() : null;
    }

    protected void fill(
            Long themeId, Long source, Long lineageId, String name, LocalDate start, LocalDate end, int order) {
        this.themeId = themeId;
        this.sourceTemplateId = source;
        this.lineageId = lineageId;
        this.name = name;
        this.startDate = start;
        this.endDate = end;
        this.sortOrder = order;
    }

    protected void setYearPlanId(Long planId) {
        this.yearPlanId = planId;
    }

    public long lineage() {
        return lineageId == null ? id : lineageId;
    }
}
