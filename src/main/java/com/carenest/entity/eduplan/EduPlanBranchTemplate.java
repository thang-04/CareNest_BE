package com.carenest.entity.eduplan;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** Mẫu chủ đề nhánh của kế hoạch năm/tổ (EDU-14): dòng của edu_branches không có classroom_id. */
@Entity
@DiscriminatorValue("T")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduPlanBranchTemplate extends EduBranch {
    public static EduPlanBranchTemplate create(
            Long planId,
            Long themeId,
            Long source,
            Long lineageId,
            String name,
            LocalDate start,
            LocalDate end,
            int order) {
        EduPlanBranchTemplate t = new EduPlanBranchTemplate();
        t.setYearPlanId(planId);
        t.fill(themeId, source, lineageId, name, start, end, order);
        return t;
    }

    public void update(Long themeId, String name, LocalDate start, LocalDate end, int order) {
        fill(themeId, getSourceTemplateId(), getLineageId(), name, start, end, order);
    }
}
