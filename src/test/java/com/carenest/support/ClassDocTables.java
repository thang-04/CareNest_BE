package com.carenest.support;

import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/** V256: tài liệu lớp nằm ở 6 bảng; test viết SQL tay dùng lớp này để chọn đúng bảng. */
public final class ClassDocTables {
    private static final Map<String, String> BY_KIND = Map.of(
            "branch", "edu_branch_calendars",
            "semester", "edu_semester_packages",
            "theme", "edu_theme_plan_docs",
            "dossier", "edu_day_dossiers",
            "week", "edu_week_plan_docs",
            "day", "edu_day_plan_weeks");

    private static final Map<String, String> BY_PREFIX =
            Map.of("bp_", "branch", "sp_", "semester", "tp_", "theme", "ds_", "dossier", "wp_", "week", "dd_", "day");

    private static final String COMMON = "id, doc_key, classroom_id, team_plan_id, status, content, approvals, history,"
            + " sign_chain, version, review_round, updated_by, applied_policy_revision, print_snapshot, completed_at";

    /** Mọi tài liệu lớp (UNION 6 bảng) kèm cột kind, để đếm/đọc: dùng như một bảng, vd. "FROM " + ALL + " d". */
    public static final String ALL = "(SELECT " + COMMON + ", 'branch' AS kind, NULL::bigint AS theme_id,"
            + " NULL::date AS week_start, NULL::smallint AS semester_no FROM edu_branch_calendars"
            + " UNION ALL SELECT " + COMMON + ", 'semester', NULL, NULL, semester_no FROM edu_semester_packages"
            + " UNION ALL SELECT " + COMMON + ", 'theme', theme_id, NULL, NULL FROM edu_theme_plan_docs"
            + " UNION ALL SELECT " + COMMON + ", 'dossier', theme_id, NULL, NULL FROM edu_day_dossiers"
            + " UNION ALL SELECT " + COMMON + ", 'week', theme_id, week_start, NULL FROM edu_week_plan_docs"
            + " UNION ALL SELECT " + COMMON + ", 'day', theme_id, week_start, NULL FROM edu_day_plan_weeks)";

    private ClassDocTables() {}

    public static String ofKind(String kind) {
        String table = BY_KIND.get(kind);
        if (table == null) throw new IllegalArgumentException("kind=" + kind);
        return table;
    }

    public static void insertThemePlan(JdbcTemplate jdbc, long classroom, long plan, long theme, long author) {
        jdbc.update(
                "INSERT INTO edu_theme_plan_docs (doc_key, classroom_id, team_plan_id, theme_id, created_by, updated_by)"
                        + " VALUES (?, ?, ?, ?, ?, ?)",
                "tp_" + classroom + "_" + theme,
                classroom,
                plan,
                theme,
                author,
                author);
    }

    public static void insertDayDossier(JdbcTemplate jdbc, long classroom, long plan, long theme, long author) {
        jdbc.update(
                "INSERT INTO edu_day_dossiers (doc_key, classroom_id, team_plan_id, theme_id, created_by, updated_by)"
                        + " VALUES (?, ?, ?, ?, ?, ?)",
                "ds_" + classroom + "_" + theme,
                classroom,
                plan,
                theme,
                author,
                author);
    }

    /** Bảng theo tiền tố doc_key (bp_, sp_, tp_, ds_, wp_, dd_). */
    public static String of(String docKey) {
        return ofKind(BY_PREFIX.get(docKey.substring(0, 3)));
    }
}
