package com.carenest.support;

import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * V233: khóa riêng của tài liệu lớp (chủ đề, tuần, học kỳ) nằm ở bảng con. Fixture chèn dòng vào {@code edu_class_docs}
 * như cũ (không có các cột đó) rồi gọi {@link #keys} để thêm dòng con cùng ID.
 */
public final class EduClassDocRows {
    private EduClassDocRows() {}

    public static void keys(JdbcTemplate jdbc, String docKey, Long themeId, String weekStart, Integer semesterNo) {
        keys(
                jdbc,
                jdbc.queryForObject("SELECT id FROM edu_class_docs WHERE doc_key = ?", Long.class, docKey),
                themeId,
                weekStart,
                semesterNo);
    }

    public static void keys(JdbcTemplate jdbc, long id, Long themeId, String weekStart, Integer semesterNo) {
        Map<String, Object> doc =
                jdbc.queryForMap("SELECT kind, classroom_id, team_plan_id FROM edu_class_docs WHERE id = ?", id);
        Object classroom = doc.get("classroom_id");
        Object plan = doc.get("team_plan_id");
        switch ((String) doc.get("kind")) {
            case "semester" ->
                jdbc.update(
                        "INSERT INTO edu_class_semester_plans (id, classroom_id, team_plan_id, semester_no) VALUES (?,?,?,?)",
                        id,
                        classroom,
                        plan,
                        semesterNo);
            case "branch" ->
                jdbc.update(
                        "INSERT INTO edu_class_branch_calendars (id, classroom_id, team_plan_id) VALUES (?,?,?)",
                        id,
                        classroom,
                        plan);
            case "theme" ->
                jdbc.update(
                        "INSERT INTO edu_class_theme_plans (id, classroom_id, team_plan_id, theme_id) VALUES (?,?,?,?)",
                        id,
                        classroom,
                        plan,
                        themeId);
            case "dossier" ->
                jdbc.update(
                        "INSERT INTO edu_class_day_dossiers (id, classroom_id, team_plan_id, theme_id) VALUES (?,?,?,?)",
                        id,
                        classroom,
                        plan,
                        themeId);
            case "week" ->
                jdbc.update(
                        "INSERT INTO edu_class_week_plans (id, classroom_id, team_plan_id, theme_id, week_start)"
                                + " VALUES (?,?,?,?,?::date)",
                        id,
                        classroom,
                        plan,
                        themeId,
                        weekStart);
            case "day" ->
                jdbc.update(
                        "INSERT INTO edu_class_day_plans (id, classroom_id, team_plan_id, theme_id, week_start)"
                                + " VALUES (?,?,?,?,?::date)",
                        id,
                        classroom,
                        plan,
                        themeId,
                        weekStart);
            default -> throw new IllegalArgumentException("kind " + doc.get("kind"));
        }
    }

    /**
     * Kế hoạch tuần cần kế hoạch chủ đề, giáo án ngày cần kế hoạch giáo dục ngày (FK cây V233). Fixture chỉ dựng tuần/ngày
     * thì gọi hàm này trước để có dòng cha theo khóa thật ({@code tp_}/{@code ds_}).
     */
    public static void ensureParent(
            JdbcTemplate jdbc,
            String childKind,
            long classroomId,
            long planId,
            long themeId,
            String status,
            long userId) {
        boolean week = "week".equals(childKind);
        String key = (week ? "tp_" : "ds_") + classroomId + "_" + themeId;
        Long exists = jdbc.queryForObject("SELECT count(*) FROM edu_class_docs WHERE doc_key = ?", Long.class, key);
        if (exists != null && exists > 0) return;
        jdbc.update(
                "INSERT INTO edu_class_docs (doc_key, kind, classroom_id, team_plan_id, status, created_by, updated_by)"
                        + " VALUES (?,?,?,?,?,?,?)",
                key,
                week ? "theme" : "dossier",
                classroomId,
                planId,
                status,
                userId,
                userId);
        keys(jdbc, key, themeId, null, null);
    }
}
