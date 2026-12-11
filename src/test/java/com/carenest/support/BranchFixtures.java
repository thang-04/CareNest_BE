package com.carenest.support;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Dựng nhánh lớp (edu_branches, V267) cho test: mỗi tuần có tên là một nhánh một tuần trong chủ đề chứa tuần đó. */
public final class BranchFixtures {
    private BranchFixtures() {}

    /** Thay toàn bộ nhánh của lớp (V269: theo classroom_id) bằng các nhánh một tuần theo ngày Thứ Hai → tên. */
    public static void replace(JdbcTemplate jdbc, long classroomId, long planId, Map<String, String> namesByMonday) {
        jdbc.update("DELETE FROM edu_branches WHERE classroom_id = ? AND team_plan_id = ?", classroomId, planId);
        // Bộ đọc lịch nhớ nhánh theo kế hoạch trong giao dịch; ghi bằng SQL phải xóa bộ nhớ đó
        org.springframework.transaction.support.TransactionSynchronizationManager.unbindResourceIfPossible(
                "branchStore:branches:" + planId);
        int order = 0;
        for (var e : namesByMonday.entrySet()) {
            LocalDate week = LocalDate.parse(e.getKey());
            Long theme = jdbc.queryForObject(
                    "SELECT id FROM edu_themes WHERE team_plan_id = ? AND start_date <= ? AND end_date >= ?",
                    Long.class,
                    planId,
                    week,
                    week);
            jdbc.update(
                    "INSERT INTO edu_branches(classroom_id, team_plan_id, branch_key, theme_id, name, start_date,"
                            + " end_date, sort_order) VALUES (?,?,?,?,?,?,?,?)",
                    classroomId,
                    planId,
                    UUID.nameUUIDFromBytes(e.getKey().getBytes()),
                    theme,
                    e.getValue(),
                    week,
                    week.plusDays(4),
                    order++);
        }
    }

    /** Payload lịch nhánh schemaVersion 2 như FE gửi: chủ đề của kế hoạch + nhánh một tuần theo tên. */
    public static tools.jackson.databind.node.ObjectNode payload(
            JdbcTemplate jdbc, tools.jackson.databind.ObjectMapper mapper, long planId, Map<String, String> names) {
        var doc = mapper.createObjectNode();
        doc.put("schemaVersion", 2);
        var themes = jdbc.queryForList(
                "SELECT id, start_date, end_date FROM edu_themes WHERE team_plan_id = ? ORDER BY sort_order", planId);
        var schedules = doc.putArray("themeSchedules");
        for (var t : themes) {
            var s = schedules.addObject();
            s.put("themeId", ((Number) t.get("id")).longValue());
            s.put("startDate", String.valueOf(t.get("start_date")));
            s.put("endDate", String.valueOf(t.get("end_date")));
        }
        var branches = doc.putArray("branches");
        names.forEach((monday, name) -> {
            LocalDate week = LocalDate.parse(monday);
            var theme = themes.stream()
                    .filter(t -> !week.isBefore(LocalDate.parse(String.valueOf(t.get("start_date"))))
                            && !week.isAfter(LocalDate.parse(String.valueOf(t.get("end_date")))))
                    .findFirst()
                    .orElseThrow();
            var b = branches.addObject();
            b.put("key", UUID.nameUUIDFromBytes(monday.getBytes()).toString());
            b.put("themeId", ((Number) theme.get("id")).longValue());
            b.putNull("sourceTemplateId");
            b.put("name", name);
            b.put("startDate", monday);
            b.put("endDate", week.plusDays(4).toString());
            b.put("note", "");
        });
        return doc;
    }
}
