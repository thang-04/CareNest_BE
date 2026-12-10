package com.carenest.support;

import org.springframework.jdbc.core.JdbcTemplate;

/** EDU-91, V267: mọi kế hoạch tổ phải có kế hoạch năm đã ban hành cùng năm học, nhóm tuổi làm nguồn. */
public final class YearPlanSource {
    private YearPlanSource() {}

    /** Kế hoạch năm đã ban hành cho (năm học, nhóm tuổi); chưa có thì tạo bản tối thiểu. */
    public static long published(JdbcTemplate jdbc, long schoolYearId, long ageGroupId, long ownerId) {
        var found = jdbc.queryForList(
                "SELECT id FROM edu_year_plan_docs WHERE school_year_id = ? AND age_group_id = ? AND status = 'APPROVED'"
                        + " AND NOT disabled ORDER BY version_no DESC LIMIT 1",
                Long.class,
                schoolYearId,
                ageGroupId);
        if (!found.isEmpty()) return found.getFirst();
        Long version = jdbc.queryForObject(
                "SELECT coalesce(max(version_no), 0) + 1 FROM edu_year_plan_docs WHERE school_year_id = ? AND age_group_id = ?",
                Long.class,
                schoolYearId,
                ageGroupId);
        Long source = jdbc
                .queryForList(
                        "SELECT id FROM edu_year_plan_docs WHERE school_year_id = ? AND age_group_id = ?"
                                + " ORDER BY version_no DESC LIMIT 1",
                        Long.class,
                        schoolYearId,
                        ageGroupId)
                .stream()
                .findFirst()
                .orElse(null);
        return jdbc.queryForObject(
                "INSERT INTO edu_year_plan_docs (code, school_year_id, age_group_id, title, status, created_by, version_no,"
                        + " source_plan_id, completed_at) VALUES (?, ?, ?, 'Kế hoạch năm nguồn (test)', 'APPROVED', ?, ?, ?, now())"
                        + " RETURNING id",
                Long.class,
                "SRC-" + schoolYearId + "-" + ageGroupId + "-" + version,
                schoolYearId,
                ageGroupId,
                ownerId,
                version,
                source);
    }
}
