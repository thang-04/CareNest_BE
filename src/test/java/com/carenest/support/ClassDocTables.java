package com.carenest.support;

import java.time.LocalDate;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * D28 (V278 bỏ view): hồ sơ kế hoạch giáo dục là dòng edu_plan_documents + bảng riêng. Test viết SQL tay dùng các truy
 * vấn con ở đây (cùng tên cột như các view cũ) để đọc, và các hàm insert* để dựng dữ liệu thẳng vào bảng thật.
 */
public final class ClassDocTables {
    /** Lịch sử của dòng d (alias d) dạng mảng JSON như API hồ sơ lớp (mã thao tác chữ thường). */
    public static final String HISTORY = "(SELECT coalesce(jsonb_agg(jsonb_build_object('action', CASE e.action"
            + " WHEN 'SUBMIT' THEN 'submit' WHEN 'APPROVE' THEN 'approve' WHEN 'ISSUE' THEN 'approve'"
            + " WHEN 'RETURN' THEN 'reject' WHEN 'REVISE' THEN 'revise_future' ELSE lower(e.action) END,"
            + " 'by', e.actor_name, 'actorId', e.actor_id, 'note', e.note, 'round', e.review_round,"
            + " 'deadline', e.deadline) ORDER BY e.id), '[]'::jsonb) FROM edu_plan_events e WHERE e.document_id = d.id)";

    private static final String DOC_COLS = "d.id, d.code AS doc_key, d.classroom_id, d.team_plan_id, d.status,"
            + " d.approvals, " + HISTORY + " AS history, NULL::jsonb AS sign_chain, d.lock_version AS version,"
            + " d.review_round, coalesce(d.last_author_id, d.created_by) AS updated_by, d.applied_policy_revision,"
            + " d.print_snapshot, d.completed_at, d.created_by, d.last_author_id, d.created_at, d.updated_at,"
            + " d.source_id AS source_doc_id";

    public static final String SEMESTERS = "(SELECT " + DOC_COLS + ", d.semester_no, '{}'::jsonb AS content"
            + " FROM edu_plan_documents d WHERE d.doc_type = 'SEMESTER')";
    public static final String DOSSIERS = "(SELECT " + DOC_COLS + ", d.theme_id, '{}'::jsonb AS content"
            + " FROM edu_plan_documents d WHERE d.doc_type = 'DOSSIER')";
    public static final String THEMES = "(SELECT " + DOC_COLS + ", d.theme_id, t.content, t.semester_package_id"
            + " FROM edu_plan_documents d JOIN edu_theme_plans t ON t.id = d.id)";
    public static final String WEEKS = "(SELECT " + DOC_COLS + ", d.theme_id, w.week_start, w.content"
            + " FROM edu_plan_documents d JOIN edu_week_plans w ON w.id = d.id WHERE w.day_dossier_id IS NULL)";
    /** Giáo án tuần = dòng ngày thứ Hai (mã key_0); content = phần thứ Hai + phần tuần (dòng key_w, D13) ở khóa week. */
    public static final String DAY_WEEKS = "(SELECT d.id, left(d.code, -2) AS doc_key, d.classroom_id, d.team_plan_id,"
            + " d.status, d.approvals, " + HISTORY
            + " AS history, NULL::jsonb AS sign_chain, d.lock_version AS version,"
            + " d.review_round, coalesce(d.last_author_id, d.created_by) AS updated_by, d.applied_policy_revision,"
            + " d.print_snapshot, d.completed_at, d.created_by, d.last_author_id, d.created_at, d.updated_at,"
            + " d.source_id AS source_doc_id, d.theme_id, m.week_start,"
            + " CASE WHEN dw.id IS NULL THEN m.content ELSE m.content || jsonb_build_object('week', dw.content) END"
            + " AS content, m.day_dossier_id"
            + " FROM edu_plan_documents d JOIN edu_day_plans m ON m.id = d.id"
            + " LEFT JOIN edu_week_plans dw ON dw.day_dossier_id = m.day_dossier_id AND dw.week_start = m.week_start"
            + " WHERE d.doc_type = 'DAY' AND m.day_date = m.week_start)";

    public static final String BRANCH_CALENDARS = "(SELECT -(k.classroom_id * 1000000000 + k.team_plan_id) AS id,"
            + " 'bp_' || k.classroom_id || '_' || k.team_plan_id AS doc_key, k.classroom_id, k.team_plan_id,"
            + " coalesce((SELECT max(lock_version) FROM edu_branches e WHERE e.classroom_id = k.classroom_id"
            + " AND e.team_plan_id = k.team_plan_id), 0)::bigint AS version,"
            + " CASE WHEN EXISTS (SELECT 1 FROM edu_plan_documents s WHERE s.doc_type = 'SEMESTER'"
            + " AND s.classroom_id = k.classroom_id AND s.team_plan_id = k.team_plan_id AND s.status = 'REVIEW') THEN 'REVIEW'"
            + " WHEN EXISTS (SELECT 1 FROM edu_plan_documents s WHERE s.doc_type = 'SEMESTER'"
            + " AND s.classroom_id = k.classroom_id AND s.team_plan_id = k.team_plan_id AND s.status = 'APPROVED')"
            + " THEN 'APPROVED' ELSE 'DRAFT' END AS status, '{}'::jsonb AS content"
            + " FROM (SELECT classroom_id, team_plan_id FROM edu_branches WHERE classroom_id IS NOT NULL"
            + " UNION SELECT classroom_id, team_plan_id FROM edu_plan_documents WHERE doc_type = 'SEMESTER') k)";
    public static final String RELEASES = "(SELECT d.id, CASE WHEN r.doc_type = 'SEMESTER' THEN r.id END"
            + " AS semester_package_id, CASE WHEN r.doc_type = 'DOSSIER' THEN r.id END AS day_dossier_id,"
            + " d.version_no::bigint AS dossier_version, d.print_snapshot, d.created_by AS approved_by,"
            + " d.completed_at AS released_at, d.source_id"
            + " FROM edu_plan_documents d JOIN edu_plan_documents r ON r.id = d.source_id WHERE d.doc_type = 'RELEASE')";
    public static final String ATTACHMENTS = "(SELECT a.id, m.id AS day_plan_id, a.activity_key, a.activity_label,"
            + " a.item_id, a.sort_order, a.created_by, a.created_at FROM edu_resource_attachments a"
            + " JOIN edu_day_plans x ON x.id = a.day_plan_id JOIN edu_day_plans m ON m.day_dossier_id = x.day_dossier_id"
            + " AND m.week_start = x.week_start AND m.day_date = m.week_start)";

    private static final String PLAN_COLS = "p.id, d.code, p.school_year_id, p.age_group_id, p.title, p.description,"
            + " d.status, d.created_by, d.created_at, d.updated_at, d.lock_version AS content_revision, d.version_no,"
            + " d.source_id AS source_plan_id, p.disabled, d.review_round, d.approvals, d.applied_policy_revision,"
            + " d.print_snapshot, d.completed_at, d.last_author_id, p.last_save_request_id, p.created_request_id";
    public static final String YEAR_PLANS =
            "(SELECT " + PLAN_COLS + " FROM edu_year_plans p JOIN edu_plan_documents d ON d.id = p.id)";
    public static final String TEAM_PLANS = "(SELECT " + PLAN_COLS + ", p.year_plan_id AS curriculum_source_plan_id,"
            + " p.previous_year_plan_id AS previous_source_plan_id FROM edu_team_plans p JOIN edu_plan_documents d"
            + " ON d.id = p.id)";

    private static final Map<String, String> BY_KIND = Map.of(
            "branch", BRANCH_CALENDARS,
            "semester", SEMESTERS,
            "theme", THEMES,
            "dossier", DOSSIERS,
            "week", WEEKS,
            "day", DAY_WEEKS);

    private static final Map<String, String> BY_PREFIX =
            Map.of("bp_", "branch", "sp_", "semester", "tp_", "theme", "ds_", "dossier", "wp_", "week", "dd_", "day");

    private static final String COMMON = "id, doc_key, classroom_id, team_plan_id, status, content, approvals, history,"
            + " sign_chain, version, review_round, updated_by, applied_policy_revision, print_snapshot, completed_at";

    /** Mọi hồ sơ lớp có trạng thái thật kèm cột kind: dùng như một bảng, vd. "FROM " + ALL + " d". */
    public static final String ALL = "(SELECT " + COMMON + ", 'semester' AS kind, NULL::bigint AS theme_id,"
            + " NULL::date AS week_start, semester_no FROM " + SEMESTERS + " s"
            + " UNION ALL SELECT " + COMMON + ", 'theme', theme_id, NULL, NULL FROM " + THEMES + " t"
            + " UNION ALL SELECT " + COMMON + ", 'dossier', theme_id, NULL, NULL FROM " + DOSSIERS + " o"
            + " UNION ALL SELECT " + COMMON + ", 'week', theme_id, week_start, NULL FROM " + WEEKS + " w"
            + " UNION ALL SELECT " + COMMON + ", 'day', theme_id, week_start, NULL FROM " + DAY_WEEKS + " y)";

    private ClassDocTables() {}

    public static String ofKind(String kind) {
        String table = BY_KIND.get(kind);
        if (table == null) throw new IllegalArgumentException("kind=" + kind);
        return table;
    }

    /** Truy vấn con theo tiền tố doc_key (bp_, sp_, tp_, ds_, wp_, dd_). */
    public static String of(String docKey) {
        return ofKind(BY_PREFIX.get(docKey.substring(0, 3)));
    }

    // ---- dựng dữ liệu ------------------------------------------------------------------------------------------

    private static long document(
            JdbcTemplate jdbc,
            Long id,
            String type,
            String code,
            String status,
            Long classroom,
            Long plan,
            Long theme,
            Integer semesterNo,
            int versionNo,
            Long sourceId,
            long author) {
        return jdbc.queryForObject(
                "INSERT INTO edu_plan_documents (id, doc_type, code, status, classroom_id, team_plan_id, theme_id,"
                        + " semester_no, version_no, source_id, created_by, last_author_id)"
                        + " VALUES (coalesce(?, nextval('edu_class_doc_id_seq')), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                        + " RETURNING id",
                Long.class,
                id,
                type,
                code,
                status,
                classroom,
                plan,
                theme,
                semesterNo,
                versionNo,
                sourceId,
                author,
                author);
    }

    public static long insertThemePlan(JdbcTemplate jdbc, long classroom, long plan, long theme, long author) {
        return insertThemePlan(jdbc, classroom, plan, theme, "DRAFT", author);
    }

    public static long insertThemePlan(
            JdbcTemplate jdbc, long classroom, long plan, long theme, String status, long author) {
        long id = document(
                jdbc,
                null,
                "THEME",
                "tp_" + classroom + "_" + theme,
                status,
                classroom,
                plan,
                theme,
                null,
                1,
                null,
                author);
        jdbc.update("INSERT INTO edu_theme_plans (id, content) VALUES (?, '{}'::jsonb)", id);
        return id;
    }

    public static long insertDayDossier(JdbcTemplate jdbc, long classroom, long plan, long theme, long author) {
        return insertDayDossier(jdbc, classroom, plan, theme, "DRAFT", author);
    }

    public static long insertDayDossier(
            JdbcTemplate jdbc, long classroom, long plan, long theme, String status, long author) {
        return document(
                jdbc,
                null,
                "DOSSIER",
                "ds_" + classroom + "_" + theme,
                status,
                classroom,
                plan,
                theme,
                null,
                1,
                null,
                author);
    }

    public static long insertSemester(
            JdbcTemplate jdbc, long classroom, long plan, int semesterNo, String status, long author) {
        return insertSemester(
                jdbc, "sp_" + classroom + "_" + plan + "_" + semesterNo, classroom, plan, semesterNo, status, author);
    }

    public static long insertSemester(
            JdbcTemplate jdbc, String code, long classroom, long plan, int semesterNo, String status, long author) {
        return document(jdbc, null, "SEMESTER", code, status, classroom, plan, null, semesterNo, 1, null, author);
    }

    /** Kế hoạch tuần (theme_plan_id do trigger V277 nối kế hoạch chủ đề cùng lớp, tổ, chủ đề). */
    public static long insertWeekPlan(
            JdbcTemplate jdbc, long classroom, long plan, long theme, LocalDate weekStart, String status, long author) {
        long id = document(
                jdbc,
                null,
                "WEEK",
                "wp_" + classroom + "_" + weekStart,
                status,
                classroom,
                plan,
                theme,
                null,
                1,
                null,
                author);
        jdbc.update("INSERT INTO edu_week_plans (id, week_start, content) VALUES (?, ?, '{}'::jsonb)", id, weekStart);
        return id;
    }

    /** Kế hoạch tuần có nội dung (JSON). */
    public static long insertWeekPlan(
            JdbcTemplate jdbc,
            String code,
            long classroom,
            long plan,
            long theme,
            LocalDate weekStart,
            String status,
            String content,
            long author) {
        long id = document(jdbc, null, "WEEK", code, status, classroom, plan, theme, null, 1, null, author);
        jdbc.update(
                "INSERT INTO edu_week_plans (id, week_start, content) VALUES (?, ?, ?::jsonb)", id, weekStart, content);
        return id;
    }

    /**
     * Giáo án tuần = dòng ngày thứ Hai (mã code_0) nối kế hoạch tuần thường và hồ sơ ngày cùng lớp, tổ, chủ đề (hồ sơ
     * ngày phải có trước).
     */
    public static long insertDayWeek(
            JdbcTemplate jdbc,
            String code,
            long classroom,
            long plan,
            long theme,
            LocalDate weekStart,
            String status,
            long author) {
        long id = document(jdbc, null, "DAY", code + "_0", status, classroom, plan, theme, null, 1, null, author);
        jdbc.update(
                "INSERT INTO edu_day_plans (id, week_start, day_date, week_plan_id, day_dossier_id, content)"
                        + " SELECT ?, ?, ?, (SELECT w.id FROM edu_week_plans w JOIN edu_plan_documents p ON p.id = w.id"
                        + " WHERE p.classroom_id = ? AND p.team_plan_id = ? AND p.theme_id = ? AND w.week_start = ?"
                        + " AND w.day_dossier_id IS NULL), (SELECT id FROM edu_plan_documents WHERE doc_type = 'DOSSIER'"
                        + " AND classroom_id = ? AND team_plan_id = ? AND theme_id = ?), '{}'::jsonb",
                id,
                weekStart,
                weekStart,
                classroom,
                plan,
                theme,
                weekStart,
                classroom,
                plan,
                theme);
        return id;
    }

    /** Kế hoạch năm học (id null = lấy dãy số chung). */
    public static long insertYearPlan(
            JdbcTemplate jdbc,
            Long id,
            String code,
            long schoolYear,
            long ageGroup,
            String title,
            String status,
            long createdBy,
            int versionNo,
            Long sourcePlanId) {
        long planId =
                document(jdbc, id, "YEAR", code, status, null, null, null, null, versionNo, sourcePlanId, createdBy);
        jdbc.update(
                "INSERT INTO edu_year_plans (id, school_year_id, age_group_id, title) VALUES (?, ?, ?, ?)",
                planId,
                schoolYear,
                ageGroup,
                title);
        return planId;
    }

    /** Kế hoạch tổ; nguồn là kế hoạch năm học đã ban hành cùng năm học, nhóm tuổi (EDU-91, trigger kiểm). */
    public static long insertTeamPlan(
            JdbcTemplate jdbc,
            Long id,
            String code,
            long schoolYear,
            long ageGroup,
            String title,
            String status,
            long createdBy,
            int versionNo,
            Long sourcePlanId,
            long yearPlanId) {
        long planId =
                document(jdbc, id, "TEAM", code, status, null, null, null, null, versionNo, sourcePlanId, createdBy);
        jdbc.update(
                "INSERT INTO edu_team_plans (id, school_year_id, age_group_id, title, year_plan_id) VALUES (?, ?, ?, ?, ?)",
                planId,
                schoolYear,
                ageGroup,
                title,
                yearPlanId);
        return planId;
    }

    /** Phiên bản 2 (đã ban hành) của kế hoạch tổ: mã thêm -V2, cùng năm học, nhóm tuổi, nguồn năm học. */
    public static long teamVersion2(JdbcTemplate jdbc, long teamId) {
        var t = jdbc.queryForMap(
                "SELECT d.code, p.school_year_id, p.age_group_id, p.title, p.year_plan_id, d.created_by"
                        + " FROM edu_team_plans p JOIN edu_plan_documents d ON d.id = p.id WHERE p.id = ?",
                teamId);
        return insertTeamPlan(
                jdbc,
                null,
                t.get("code") + "-V2",
                ((Number) t.get("school_year_id")).longValue(),
                ((Number) t.get("age_group_id")).longValue(),
                (String) t.get("title"),
                "APPROVED",
                ((Number) t.get("created_by")).longValue(),
                2,
                teamId,
                ((Number) t.get("year_plan_id")).longValue());
    }

    /** Bản ban hành (dòng RELEASE) của gói học kỳ / hồ sơ ngày: chép lớp, tổ, chủ đề, học kỳ của hồ sơ gốc. */
    public static long insertRelease(
            JdbcTemplate jdbc, long rootId, long versionNo, String printSnapshot, long approvedBy) {
        return jdbc.queryForObject(
                "INSERT INTO edu_plan_documents (doc_type, code, status, classroom_id, team_plan_id, theme_id, semester_no,"
                        + " source_id, version_no, print_snapshot, completed_at, created_by)"
                        + " SELECT 'RELEASE', code || '_v' || ?, 'APPROVED', classroom_id, team_plan_id, theme_id,"
                        + " semester_no, id, ?, ?::jsonb, now(), ? FROM edu_plan_documents WHERE id = ? RETURNING id",
                Long.class,
                versionNo,
                versionNo,
                printSnapshot,
                approvedBy,
                rootId);
    }

    /** Đổi trạng thái hồ sơ / kế hoạch (dòng chung). */
    public static void setStatus(JdbcTemplate jdbc, long id, String status) {
        jdbc.update("UPDATE edu_plan_documents SET status = ? WHERE id = ?", status, id);
    }

    /** Xóa kế hoạch năm/tổ hoặc hồ sơ (bảng riêng, sự kiện xóa theo). */
    public static void delete(JdbcTemplate jdbc, long id) {
        jdbc.update("DELETE FROM edu_plan_documents WHERE id = ?", id);
    }
}
