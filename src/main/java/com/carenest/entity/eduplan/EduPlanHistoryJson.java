package com.carenest.entity.eduplan;

import com.carenest.utils.enums.EduActorRole;
import com.carenest.utils.enums.EduPlanEventAction;
import java.time.Instant;
import java.time.OffsetDateTime;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** D28: đổi qua lại giữa dòng edu_plan_events (dạng thô) và mục lịch sử JSON của hồ sơ lớp. */
public final class EduPlanHistoryJson {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private EduPlanHistoryJson() {}

    /** Lịch sử thô của một hồ sơ (dùng trong @Formula của EduClassDoc): các cột của sự kiện, theo thứ tự ghi. */
    public static final String RAW_FORMULA = "(select coalesce(jsonb_agg(jsonb_build_object('a', e.action, 'u',"
            + " e.actor_id, 'n', e.actor_name, 'r', e.actor_role, 't', e.note, 'd', e.deadline, 'k', e.review_round,"
            + " 'o', e.occurred_at) order by e.id), '[]'::jsonb)::text from edu_plan_events e where e.document_id = id)";

    /** Lịch sử thô (RAW_FORMULA) → mảng JSON lịch sử hồ sơ lớp. */
    public static String decode(String raw) {
        ArrayNode out = JSON.createArrayNode();
        if (raw == null || raw.isBlank()) return out.toString();
        for (JsonNode r : JSON.readTree(raw)) out.add(entry(r));
        return out.toString();
    }

    public static ObjectNode entry(JsonNode r) {
        EduPlanEventAction action = EduPlanEventAction.valueOf(r.path("a").asString());
        ObjectNode e = JSON.createObjectNode();
        e.put("action", action.classCode());
        if (!r.path("u").isNull() && !r.path("u").isMissingNode())
            e.put("actorId", r.path("u").asLong());
        e.put("by", r.path("n").asString(""));
        String role = r.path("r").isString() ? r.path("r").asString() : null;
        if (role != null) e.put("role", EduActorRole.valueOf(role).classLabel());
        if (!action.tone().isEmpty()) e.put("tone", action.tone());
        if (r.path("t").isString()) e.put("note", r.path("t").asString());
        if (r.path("d").isString()) e.put("deadline", r.path("d").asString());
        if (r.path("k").isNumber()) e.put("round", r.path("k").asInt());
        if (r.path("o").isString())
            // DB giữ tới micro giây: cắt cho bản trong bộ nhớ và bản đọc lại so khớp được
            e.put(
                    "at",
                    OffsetDateTime.parse(r.path("o").asString())
                            .toInstant()
                            .truncatedTo(java.time.temporal.ChronoUnit.MICROS)
                            .toString());
        return e;
    }

    /** Mục lịch sử JSON → dòng sự kiện (dạng thô); bỏ các khóa không lưu. */
    public static ObjectNode encode(JsonNode e, Instant now) {
        ObjectNode r = JSON.createObjectNode();
        r.put(
                "a",
                EduPlanEventAction.fromClassCode(e.path("action").asString("")).name());
        if (e.path("actorId").canConvertToLong()) r.put("u", e.path("actorId").asLong());
        else r.putNull("u");
        r.put("n", e.path("by").asString(""));
        EduActorRole role = EduActorRole.fromLabel(e.path("role").asString(null));
        if (role == null) r.putNull("r");
        else r.put("r", role.name());
        if (e.path("note").isString()) r.put("t", e.path("note").asString());
        else r.putNull("t");
        String deadline = e.path("deadline").asString("");
        if (deadline.isBlank()) r.putNull("d");
        else r.put("d", deadline);
        if (e.path("round").canConvertToInt()) r.put("k", e.path("round").asInt());
        else r.putNull("k");
        String at = e.path("at").asString("");
        r.put("o", at.isBlank() ? now.toString() : at);
        return r;
    }
}
