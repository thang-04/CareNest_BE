package com.carenest.support;

import org.springframework.jdbc.core.JdbcTemplate;

/** EDU-91: mọi kế hoạch tổ phải có kế hoạch năm học đã ban hành cùng năm học, nhóm tuổi làm nguồn. */
public final class YearPlanSource {
    private YearPlanSource() {}

    /** Kế hoạch năm học đã ban hành cho (năm học, nhóm tuổi); chưa có thì tạo bản tối thiểu. */
    public static long published(JdbcTemplate jdbc, long schoolYearId, long ageGroupId, long ownerId) {
        var found = jdbc.queryForList(
                "SELECT p.id FROM edu_year_plans p JOIN edu_plan_documents d ON d.id = p.id"
                        + " WHERE p.school_year_id = ? AND p.age_group_id = ? AND d.status = 'APPROVED' AND NOT p.disabled"
                        + " ORDER BY d.version_no DESC LIMIT 1",
                Long.class,
                schoolYearId,
                ageGroupId);
        if (!found.isEmpty()) return found.getFirst();
        var last = jdbc.queryForList(
                "SELECT p.id, d.version_no FROM edu_year_plans p JOIN edu_plan_documents d ON d.id = p.id"
                        + " WHERE p.school_year_id = ? AND p.age_group_id = ? ORDER BY d.version_no DESC LIMIT 1",
                schoolYearId,
                ageGroupId);
        int version = last.isEmpty() ? 1 : ((Number) last.getFirst().get("version_no")).intValue() + 1;
        Long source = last.isEmpty() ? null : ((Number) last.getFirst().get("id")).longValue();
        long id = ClassDocTables.insertYearPlan(
                jdbc,
                null,
                "SRC-" + schoolYearId + "-" + ageGroupId + "-" + version,
                schoolYearId,
                ageGroupId,
                "Kế hoạch năm nguồn (test)",
                "APPROVED",
                ownerId,
                version,
                source);
        jdbc.update("UPDATE edu_plan_documents SET completed_at = now() WHERE id = ?", id);
        return id;
    }
}
