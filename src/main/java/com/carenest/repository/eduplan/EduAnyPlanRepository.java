package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduPlan;

/** Truy vấn chung cả kế hoạch năm học và tổ trên bảng edu_plans (theo id, không lọc cấp). */
public interface EduAnyPlanRepository extends EduHeaderRepository<EduPlan> {}
