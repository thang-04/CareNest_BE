package com.carenest.entity.eduplan;

import com.carenest.utils.enums.EduPlanLevel;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

@Entity
@DiscriminatorValue("SCHOOL_YEAR")
public class EduYearPlan extends EduPlan {
    @Override
    public EduPlanLevel getPlanLevel() {
        return EduPlanLevel.SCHOOL_YEAR;
    }
}
