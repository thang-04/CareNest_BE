package com.carenest.repository.eduplan;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * EDU-98, V258 (D28 chuyển từ hàm SQL sang Java): giáo án tuần lưu mỗi ngày một dòng. Tách bản tuần thành phần chung
 * (weekPart), khung mảng của dòng thứ Hai (weekShape) và phần từng ngày; ghép ngược lại khi đọc. Giữ đúng hành vi của
 * edu_day_fields, edu_day_has_input, edu_split_day_week, edu_merge_day_week.
 */
public final class EduDayWeekCodec {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final Pattern DAY_KEY = Pattern.compile(".*[.][0-4]$");

    private EduDayWeekCodec() {}

    record Field(int idx, List<String> weekPath, List<String> dayPath, JsonNode val) {}

    /** Các ô theo ngày trong bản tuần: days, dayGoals, grid.*.days, picks/unlinked có hậu tố .0–.4. */
    static List<Field> dayFields(JsonNode w) {
        List<Field> out = new ArrayList<>();
        for (String[] kd : new String[][] {{"days", "day"}, {"dayGoals", "goals"}}) {
            JsonNode arr = w.path(kd[0]);
            if (!arr.isArray()) continue;
            for (int i = 0; i < Math.min(5, arr.size()); i++)
                out.add(new Field(i, List.of(kd[0], String.valueOf(i)), List.of(kd[1]), arr.get(i)));
        }
        if (w.path("grid").isObject())
            for (Map.Entry<String, JsonNode> r : w.path("grid").properties()) {
                JsonNode days = r.getValue().path("days");
                if (!days.isArray()) continue;
                for (int i = 0; i < Math.min(5, days.size()); i++)
                    out.add(new Field(
                            i,
                            List.of("grid", r.getKey(), "days", String.valueOf(i)),
                            List.of("grid", r.getKey()),
                            days.get(i)));
            }
        for (String k : List.of("picks", "unlinked")) {
            if (!w.path(k).isObject()) continue;
            for (Map.Entry<String, JsonNode> r : w.path(k).properties())
                if (DAY_KEY.matcher(r.getKey()).matches())
                    out.add(new Field(
                            r.getKey().charAt(r.getKey().length() - 1) - '0',
                            List.of(k, r.getKey()),
                            List.of(k, r.getKey()),
                            r.getValue()));
        }
        return out;
    }

    /** Ô có nhập gì chưa: bỏ qua date, id; tiêu đề mẫu (có teacher/child/note đi kèm) không tính. */
    static boolean hasInput(JsonNode v) {
        if (v == null || v.isNull() || v.isMissingNode()) return false;
        if (v.isObject()) {
            for (Map.Entry<String, JsonNode> e : v.properties()) {
                String key = e.getKey();
                if (key.equals("date") || key.equals("id")) continue;
                if (key.equals("title") && (v.has("teacher") || v.has("child") || v.has("note"))) continue;
                if (hasInput(e.getValue())) return true;
            }
            return false;
        }
        if (v.isArray()) {
            for (JsonNode e : v) if (hasInput(e)) return true;
            return false;
        }
        if (v.isString()) return !v.asString().strip().isEmpty();
        return true;
    }

    /** Tách bản tuần: {weekPart, weekShape, days: {"0".."4": phần ngày}}. */
    public static ObjectNode split(JsonNode week) {
        ObjectNode shared = week != null && week.isObject() ? ((ObjectNode) week).deepCopy() : JSON.objectNode();
        ObjectNode layout = JSON.objectNode();
        ObjectNode parts = JSON.objectNode();
        for (Field f : dayFields(week == null ? JSON.objectNode() : week)) {
            if (!hasInput(f.val())) continue;
            set(shared, f.weekPath(), JSON.nullNode(), false);
            String k = String.valueOf(f.idx());
            ObjectNode part = parts.path(k).isObject() ? (ObjectNode) parts.get(k) : JSON.objectNode();
            if (f.dayPath().size() == 2 && !part.has(f.dayPath().get(0)))
                part.set(f.dayPath().get(0), JSON.objectNode());
            set(part, f.dayPath(), f.val().deepCopy(), true);
            parts.set(k, part);
        }
        // Dòng thứ Hai giữ hình dạng các mảng cũ, cả trường thiếu, null và ô trống
        for (String k : List.of("days", "dayGoals"))
            if (shared.has(k)) {
                layout.set(k, shared.get(k));
                shared.remove(k);
            }
        if (shared.path("grid").isObject())
            for (Map.Entry<String, JsonNode> e : ((ObjectNode) shared.get("grid")).properties()) {
                if (e.getValue().isObject() && e.getValue().has("days")) {
                    ObjectNode grid =
                            layout.path("grid").isObject() ? (ObjectNode) layout.get("grid") : JSON.objectNode();
                    grid.set(e.getKey(), e.getValue().get("days"));
                    layout.set("grid", grid);
                }
            }
        if (shared.path("grid").isObject())
            for (JsonNode cell : shared.get("grid")) if (cell instanceof ObjectNode o) o.remove("days");
        for (String k : List.of("picks", "unlinked")) {
            if (!shared.path(k).isObject()) continue;
            ObjectNode src = (ObjectNode) shared.get(k);
            List<String> moved = new ArrayList<>();
            for (Map.Entry<String, JsonNode> e : src.properties())
                if (DAY_KEY.matcher(e.getKey()).matches()) {
                    ObjectNode dst = layout.path(k).isObject() ? (ObjectNode) layout.get(k) : JSON.objectNode();
                    dst.set(e.getKey(), e.getValue());
                    layout.set(k, dst);
                    moved.add(e.getKey());
                }
            moved.forEach(src::remove);
        }
        ObjectNode out = JSON.objectNode();
        out.set("weekPart", shared);
        out.set("weekShape", layout);
        out.set("days", parts);
        return out;
    }

    /** Ghép các phần ngày ("0".."4", phần "0" mang weekPart, weekShape) thành bản tuần. */
    public static ObjectNode merge(JsonNode parts) {
        JsonNode first = parts.path("0");
        ObjectNode w =
                first.path("weekPart").isObject() ? ((ObjectNode) first.get("weekPart")).deepCopy() : JSON.objectNode();
        JsonNode layout = first.path("weekShape").isObject() ? first.get("weekShape") : JSON.objectNode();
        for (Map.Entry<String, JsonNode> e : layout.properties())
            if (!List.of("grid", "picks", "unlinked").contains(e.getKey()))
                w.set(e.getKey(), e.getValue().deepCopy());
        if (layout.path("grid").isObject())
            for (Map.Entry<String, JsonNode> e : layout.get("grid").properties())
                set(w, List.of("grid", e.getKey(), "days"), e.getValue().deepCopy(), true);
        for (String k : List.of("picks", "unlinked")) {
            if (!layout.has(k)) continue;
            ObjectNode merged = w.path(k).isObject() ? (ObjectNode) w.get(k) : JSON.objectNode();
            layout.get(k)
                    .properties()
                    .forEach(e -> merged.set(e.getKey(), e.getValue().deepCopy()));
            w.set(k, merged);
        }
        for (Field f : dayFields(w)) {
            JsonNode v = at(parts.path(String.valueOf(f.idx())), f.dayPath());
            if (v != null) set(w, f.weekPath(), v.deepCopy(), true);
        }
        return w;
    }

    private static JsonNode at(JsonNode node, List<String> path) {
        JsonNode cur = node;
        for (String p : path) {
            if (cur == null || !cur.isObject() || !cur.has(p)) return null;
            cur = cur.get(p);
        }
        return cur;
    }

    /** Như jsonb_set: chỉ đặt khi các nút cha đã có; phần tử mảng ngoài cỡ thì nối thêm (create). */
    private static void set(JsonNode root, List<String> path, JsonNode value, boolean create) {
        JsonNode cur = root;
        for (int i = 0; i < path.size() - 1; i++) {
            String p = path.get(i);
            JsonNode next;
            if (cur instanceof ObjectNode o) next = o.get(p);
            else if (cur instanceof ArrayNode a && isIndex(p) && Integer.parseInt(p) < a.size())
                next = a.get(Integer.parseInt(p));
            else return;
            if (next == null || !(next.isObject() || next.isArray())) return;
            cur = next;
        }
        String last = path.getLast();
        if (cur instanceof ObjectNode o) {
            if (create || o.has(last)) o.set(last, value);
        } else if (cur instanceof ArrayNode a && isIndex(last)) {
            int i = Integer.parseInt(last);
            if (i < a.size()) a.set(i, value);
            else if (create) a.add(value);
        }
    }

    private static boolean isIndex(String s) {
        return !s.isEmpty() && s.chars().allMatch(Character::isDigit);
    }
}
