package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduPlanHistoryJson;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * D28: lịch sử hồ sơ lớp là các dòng edu_plan_events. Code nghiệp vụ vẫn làm việc với mảng JSON (action, actorId, by,
 * role, tone, note, deadline, round, at); lớp này đổi qua lại và chỉ chèn sự kiện mới (thay edu_history /
 * edu_save_history).
 */
final class EduClassDocHistory {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final EntityManager em;

    EduClassDocHistory(EntityManager em) {
        this.em = em;
    }

    /** Lịch sử của các hồ sơ (một truy vấn). */
    Map<Long, String> load(Collection<Long> ids) {
        Map<Long, ArrayNode> out = new HashMap<>();
        if (ids.isEmpty()) return Map.of();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("select e.document_id, jsonb_build_object('a', e.action, 'u',"
                        + " e.actor_id, 'n', e.actor_name, 'r', e.actor_role, 't', e.note, 'd', e.deadline, 'k',"
                        + " e.review_round, 'o', e.occurred_at)::text from edu_plan_events e"
                        + " where e.document_id in (:ids) order by e.document_id, e.id")
                .setParameter("ids", ids)
                .getResultList();
        for (Object[] row : rows)
            out.computeIfAbsent(((Number) row[0]).longValue(), k -> JSON.createArrayNode())
                    .add(EduPlanHistoryJson.entry(JSON.readTree((String) row[1])));
        Map<Long, String> result = new HashMap<>();
        for (Long id : ids) result.put(id, out.containsKey(id) ? out.get(id).toString() : "[]");
        return result;
    }

    /**
     * Ghi lịch sử mới của các hồ sơ: phần đầu trùng lịch sử đang lưu ⇒ chỉ chèn sự kiện mới; khác ⇒ ghi lại cả lịch sử
     * hồ sơ đó (vd. bỏ phiên bản điều chỉnh). Một câu đọc, tối đa một câu xóa, một câu chèn.
     */
    void save(Map<Long, String> histories) {
        if (histories.isEmpty()) return;
        Instant now = Instant.now();
        Map<Long, String> stored = load(histories.keySet());
        ArrayNode inserts = JSON.createArrayNode();
        List<Long> rewrite = new ArrayList<>();
        for (Map.Entry<Long, String> h : histories.entrySet()) {
            JsonNode wanted = JSON.readTree(h.getValue() == null ? "[]" : h.getValue());
            JsonNode existing = JSON.readTree(stored.get(h.getKey()));
            List<ObjectNode> rows = new ArrayList<>();
            for (JsonNode e : wanted) rows.add(EduPlanHistoryJson.encode(e, now));
            int keep = existing.size();
            boolean prefix = keep <= rows.size();
            for (int i = 0; prefix && i < keep; i++)
                prefix = EduPlanHistoryJson.entry(rows.get(i)).equals(existing.get(i));
            if (!prefix) {
                rewrite.add(h.getKey());
                keep = 0;
            }
            for (int i = keep; i < rows.size(); i++) inserts.add(rows.get(i).put("doc", h.getKey()));
        }
        if (!rewrite.isEmpty())
            em.createNativeQuery("delete from edu_plan_events where document_id in (:ids)")
                    .setParameter("ids", rewrite)
                    .executeUpdate();
        if (inserts.isEmpty()) return;
        em.createNativeQuery("insert into edu_plan_events (document_id, action, actor_id, actor_name, actor_role, note,"
                        + " deadline, review_round, occurred_at)"
                        + " select x.doc, x.a, x.u, x.n, x.r, x.t, x.d, x.k, x.o"
                        + " from jsonb_to_recordset(cast(:rows as jsonb)) as x(doc bigint, a varchar, u bigint, n varchar,"
                        + " r varchar, t text, d date, k integer, o timestamptz)")
                .setParameter("rows", inserts.toString())
                .executeUpdate();
    }
}
