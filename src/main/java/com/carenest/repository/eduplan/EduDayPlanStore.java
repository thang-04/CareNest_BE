package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduDayPlan;
import com.carenest.utils.enums.EduClassDocStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * D28 bước 2c: giáo án tuần trên bảng thật. Mỗi ngày một dòng (edu_plan_documents + edu_day_plans, mã key_0..key_4),
 * dòng thứ Hai giữ id/phiên bản/lịch sử của cả tuần; phần chung của tuần là dòng edu_week_plans của hồ sơ ngày (D13,
 * mã key_w). Ghép/tách bằng {@link EduDayWeekCodec} (thay edu_write_day_rows và view edu_day_plan_weeks).
 */
final class EduDayPlanStore {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    // Dòng thứ Hai của mỗi tuần, cùng tên cột như view cũ để điều kiện lọc giữ nguyên
    private static final String MONDAYS = "(select d.id, left(d.code, -2) as doc_key, d.classroom_id, d.team_plan_id,"
            + " d.theme_id, m.week_start, d.status, m.content::text as monday, d.approvals::text as approvals,"
            + " d.source_id as source_doc_id, d.review_round, d.applied_policy_revision,"
            + " d.print_snapshot::text as print_snapshot, d.completed_at, d.created_by,"
            + " (select wd.last_author_id from edu_week_plans wr join edu_plan_documents wd on wd.id = wr.id"
            + "   where wr.day_dossier_id = m.day_dossier_id and wr.week_start = m.week_start) as last_author_id,"
            + " d.created_at, d.updated_at, d.lock_version as version, m.day_dossier_id"
            + " from edu_plan_documents d join edu_day_plans m on m.id = d.id"
            + " where d.doc_type = 'DAY' and m.day_date = m.week_start) v";

    private final EntityManager em;
    private final EduClassDocHistory history;

    EduDayPlanStore(EntityManager em, EduClassDocHistory history) {
        this.em = em;
        this.history = history;
    }

    // ---- đọc ----------------------------------------------------------------------------------------------------

    List<EduClassDoc> where(String condition, Map<String, Object> params) {
        Query q = em.createNativeQuery("select * from " + MONDAYS + " where " + condition + " order by id");
        params.forEach(q::setParameter);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = q.getResultList();
        if (rows.isEmpty()) return List.of();
        List<Long> dossiers = rows.stream()
                .map(r -> num(r[19]))
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<String, ObjectNode> parts = loadParts(dossiers);
        Map<Long, String> histories =
                history.load(rows.stream().map(r -> num(r[0])).toList());
        List<EduClassDoc> out = new ArrayList<>();
        for (Object[] r : rows) {
            LocalDate week = date(r[5]);
            ObjectNode weekParts = parts.getOrDefault(num(r[19]) + ":" + week, JSON.createObjectNode());
            ObjectNode monday = obj((String) r[7]);
            ObjectNode first = weekParts.path("0").isObject() ? (ObjectNode) weekParts.get("0") : monday;
            first.set(
                    "weekPart", weekParts.path("_week").isObject() ? weekParts.get("_week") : JSON.createObjectNode());
            weekParts.set("0", first);
            weekParts.remove("_week");
            out.add(EduClassDoc.dayPlan(
                    num(r[0]),
                    (String) r[1],
                    num(r[2]),
                    num(r[3]),
                    num(r[4]),
                    week,
                    EduClassDocStatus.valueOf((String) r[6]),
                    EduDayWeekCodec.merge(weekParts).toString(),
                    (String) r[8],
                    histories.getOrDefault(num(r[0]), "[]"),
                    num(r[9]),
                    ((Number) r[10]).intValue(),
                    num(r[11]),
                    (String) r[12],
                    instant(r[13]),
                    num(r[14]),
                    num(r[15]),
                    instant(r[16]),
                    instant(r[17]),
                    num(r[18])));
        }
        return out;
    }

    /** Phần từng ngày ("0".."4") + phần chung của tuần ("_week") theo (hồ sơ ngày, tuần). */
    private Map<String, ObjectNode> loadParts(List<Long> dossiers) {
        Map<String, ObjectNode> out = new HashMap<>();
        if (dossiers.isEmpty()) return out;
        @SuppressWarnings("unchecked")
        List<Object[]> days = em.createNativeQuery("select m.day_dossier_id, m.week_start, m.day_date - m.week_start,"
                        + " m.content::text from edu_day_plans m where m.day_dossier_id in (:ids)")
                .setParameter("ids", dossiers)
                .getResultList();
        for (Object[] r : days)
            out.computeIfAbsent(num(r[0]) + ":" + date(r[1]), k -> JSON.createObjectNode())
                    .set(String.valueOf(((Number) r[2]).intValue()), obj((String) r[3]));
        @SuppressWarnings("unchecked")
        List<Object[]> weeks = em.createNativeQuery("select w.day_dossier_id, w.week_start, w.content::text"
                        + " from edu_week_plans w where w.day_dossier_id in (:ids)")
                .setParameter("ids", dossiers)
                .getResultList();
        for (Object[] r : weeks)
            out.computeIfAbsent(num(r[0]) + ":" + date(r[1]), k -> JSON.createObjectNode())
                    .set("_week", obj((String) r[2]));
        return out;
    }

    // ---- ghi ----------------------------------------------------------------------------------------------------

    void store(EduClassDoc d) {
        em.flush();
        Instant now = Instant.now();
        boolean created = d.getId() == null;
        if (created) {
            boolean exists = !em.createNativeQuery("select 1 from edu_plan_documents where code = :code")
                    .setParameter("code", d.getDocKey() + "_0")
                    .getResultList()
                    .isEmpty();
            if (exists) throw new org.springframework.dao.DuplicateKeyException("Giáo án của tuần này đã tồn tại");
        } else if (!d.storedStateChanged()) return;
        else {
            // Khóa lạc quan: sai phiên bản thì không ghi dòng nào
            int n = em.createNativeQuery("update edu_plan_documents set lock_version = :next"
                            + " where id = :id and lock_version = :version")
                    .setParameter("next", d.getVersion() + 1)
                    .setParameter("id", d.getId())
                    .setParameter("version", d.getVersion())
                    .executeUpdate();
            if (n == 0) throw new ObjectOptimisticLockingFailureException(EduDayPlan.class, d.getId());
        }
        long id = created ? nextId() : d.getId();
        long version = created ? 0 : d.getVersion() + 1;
        ObjectNode split = EduDayWeekCodec.split(obj(d.getContent()));
        Long weekId = single(
                "select w.id from edu_week_plans w join edu_plan_documents p on p.id = w.id"
                        + " where p.classroom_id = :classId and p.team_plan_id = :planId and p.theme_id = :themeId"
                        + " and w.week_start = :week and w.day_dossier_id is null",
                d);
        Long dossierId = single(
                "select id from edu_plan_documents where doc_type = 'DOSSIER' and classroom_id = :classId"
                        + " and team_plan_id = :planId and theme_id = :themeId",
                d);
        Map<LocalDate, Long> existingDays = dayIdsForWeek(dossierId, d.getWeekStart());
        for (int i = 0; i <= 4; i++) {
            LocalDate day = d.getWeekStart().plusDays(i);
            Long previous = existingDays.get(day);
            JsonNode dayPart = split.path("days").path(String.valueOf(i));
            boolean empty = dayPart.isMissingNode() || dayPart.isNull();
            if (i > 0 && empty && !hasAttachments(id, previous, day)) {
                if (previous != null) deleteDocument(previous);
                continue;
            }
            long rowId = i == 0 ? id : previous != null ? previous : nextId();
            ObjectNode content = empty ? JSON.createObjectNode() : ((ObjectNode) dayPart).deepCopy();
            if (i == 0) content.set("weekShape", split.get("weekShape"));
            upsertDocument(rowId, "DAY", d.getDocKey() + "_" + i, d, version, now, content, true);
            em.createNativeQuery(
                            "insert into edu_day_plans (id, week_start, day_date, week_plan_id, day_dossier_id,"
                                    + " content) values (:id, :week, :day, :weekId, :dossier, cast(:content as jsonb))"
                                    + " on conflict (id) do update set content = excluded.content, week_plan_id = excluded.week_plan_id")
                    .setParameter("id", rowId)
                    .setParameter("week", d.getWeekStart())
                    .setParameter("day", day)
                    .setParameter("weekId", weekId)
                    .setParameter("dossier", dossierId)
                    .setParameter("content", content.toString())
                    .executeUpdate();
        }
        storeWeekPart(d, dossierId, split.path("weekPart"), now);
        d.acceptStored(id, version, now);
        history.save(Map.of(id, d.getHistory()));
        d.markHistorySaved();
    }

    private Map<LocalDate, Long> dayIdsForWeek(Long dossierId, LocalDate monday) {
        if (dossierId == null) return Map.of();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("select day_date, id from edu_day_plans"
                        + " where day_dossier_id = :dossier and day_date between :monday and :friday")
                .setParameter("dossier", dossierId)
                .setParameter("monday", monday)
                .setParameter("friday", monday.plusDays(4))
                .getResultList();
        Map<LocalDate, Long> ids = new HashMap<>();
        for (Object[] row : rows) ids.put(date(row[0]), num(row[1]));
        return ids;
    }

    // D13: phần tuần của hồ sơ ngày là một dòng kế hoạch tuần riêng; người sửa chỉ đổi khi phần tuần đổi
    private void storeWeekPart(EduClassDoc d, Long dossierId, JsonNode part, Instant now) {
        if (dossierId == null) return;
        Long rowId = (Long) first(em.createNativeQuery(
                        "select id from edu_week_plans where day_dossier_id = :dossier" + " and week_start = :week")
                .setParameter("dossier", dossierId)
                .setParameter("week", d.getWeekStart()));
        if (!part.isObject() || part.isEmpty()) {
            if (rowId != null) deleteDocument(rowId);
            return;
        }
        if (rowId == null) {
            Long themePlan = single(
                    "select id from edu_plan_documents where doc_type = 'THEME' and classroom_id = :classId"
                            + " and team_plan_id = :planId and theme_id = :themeId",
                    d);
            if (themePlan == null)
                throw new org.springframework.dao.DataIntegrityViolationException(
                        "Chưa có kế hoạch chủ đề của lớp cho phần tuần");
            long id = nextId();
            upsertDocument(id, "WEEK", d.getDocKey() + "_w", d, 0, now, null, false);
            em.createNativeQuery("insert into edu_week_plans (id, theme_plan_id, day_dossier_id, week_start, content)"
                            + " values (:id, :themePlan, :dossier, :week, cast(:content as jsonb))")
                    .setParameter("id", id)
                    .setParameter("themePlan", themePlan)
                    .setParameter("dossier", dossierId)
                    .setParameter("week", d.getWeekStart())
                    .setParameter("content", part.toString())
                    .executeUpdate();
            return;
        }
        int changed = em.createNativeQuery("update edu_week_plans set content = cast(:content as jsonb)"
                        + " where id = :id and content is distinct from cast(:content as jsonb)")
                .setParameter("content", part.toString())
                .setParameter("id", rowId)
                .executeUpdate();
        if (changed > 0)
            em.createNativeQuery("update edu_plan_documents set last_author_id = :author,"
                            + " updated_at = :now, status = :status where id = :id")
                    .setParameter("author", d.getLastAuthorId())
                    .setParameter("now", now)
                    .setParameter("status", d.getStatus().name())
                    .setParameter("id", rowId)
                    .executeUpdate();
    }

    /** Dòng chung của dòng ngày / dòng tuần: chép trạng thái của cả tuần; người soạn cuối chỉ đổi khi nội dung ngày đổi. */
    private void upsertDocument(
            long id,
            String type,
            String code,
            EduClassDoc d,
            long version,
            Instant now,
            ObjectNode content,
            boolean day) {
        em.createNativeQuery(
                        "insert into edu_plan_documents as p (id, doc_type, code, status, classroom_id, team_plan_id,"
                                + " theme_id, source_id, review_round, approvals, applied_policy_revision, print_snapshot,"
                                + " completed_at, created_by, last_author_id, created_at, updated_at, lock_version)"
                                + " values (:id, :type, :code, :status, :classId, :planId, :themeId, :source, :round,"
                                + " cast(:approvals as jsonb), :policy, cast(:print as jsonb), :completed, :createdBy, :author,"
                                + " :now, :now, :version)"
                                + " on conflict (id) do update set code = excluded.code, status = excluded.status,"
                                + " approvals = excluded.approvals, source_id = excluded.source_id,"
                                + " review_round = excluded.review_round, applied_policy_revision = excluded.applied_policy_revision,"
                                + " print_snapshot = excluded.print_snapshot, completed_at = excluded.completed_at,"
                                + " updated_at = excluded.updated_at,"
                                + " lock_version = excluded.lock_version,"
                                + " last_author_id = case when :day and (select x.content - 'weekShape' from edu_day_plans x"
                                + "   where x.id = p.id) is distinct from (cast(:content as jsonb) - 'weekShape')"
                                + " then excluded.last_author_id else p.last_author_id end")
                .setParameter("id", id)
                .setParameter("type", type)
                .setParameter("code", code)
                .setParameter("status", d.getStatus().name())
                .setParameter("classId", d.getClassroomId())
                .setParameter("planId", d.getYearPlanId())
                .setParameter("themeId", d.getThemeId())
                .setParameter("source", d.getSourceDocId())
                .setParameter("round", d.getReviewRound())
                .setParameter("approvals", d.getApprovals())
                .setParameter("policy", d.getAppliedPolicyRevision())
                .setParameter("print", d.getPrintSnapshot())
                .setParameter("completed", d.getCompletedAt())
                .setParameter("createdBy", d.getCreatedBy())
                .setParameter("author", d.getLastAuthorId())
                .setParameter("now", now)
                .setParameter("version", version)
                .setParameter("day", day)
                .setParameter("content", content == null ? "{}" : content.toString())
                .executeUpdate();
    }

    void delete(EduClassDoc d) {
        em.flush();
        int n = em.createNativeQuery(
                        "select 1 from edu_plan_documents where id = :id and lock_version = :version for update")
                .setParameter("id", d.getId())
                .setParameter("version", d.getVersion())
                .getResultList()
                .size();
        if (n == 0) throw new ObjectOptimisticLockingFailureException(EduDayPlan.class, d.getId());
        em.createNativeQuery("delete from edu_plan_documents where id in (select m.id from edu_day_plans m"
                        + " join edu_day_plans base on base.id = :id where m.day_dossier_id = base.day_dossier_id"
                        + " and m.week_start = base.week_start) or id in (select w.id from edu_week_plans w"
                        + " join edu_day_plans base on base.id = :id where w.day_dossier_id = base.day_dossier_id"
                        + " and w.week_start = base.week_start)")
                .setParameter("id", d.getId())
                .executeUpdate();
    }

    private void deleteDocument(long id) {
        em.createNativeQuery("delete from edu_plan_documents where id = :id")
                .setParameter("id", id)
                .executeUpdate();
    }

    private boolean hasAttachments(long weekId, Long dayId, LocalDate day) {
        return !em.createNativeQuery("select 1 from edu_resource_attachments a where a.day_plan_id in (:ids)"
                        + " and left(a.activity_key, 10) = :day limit 1")
                .setParameter("ids", dayId == null ? List.of(weekId) : List.of(weekId, dayId))
                .setParameter("day", day.toString())
                .getResultList()
                .isEmpty();
    }

    private Long single(String sql, EduClassDoc d) {
        Query q = em.createNativeQuery(sql)
                .setParameter("classId", d.getClassroomId())
                .setParameter("planId", d.getYearPlanId())
                .setParameter("themeId", d.getThemeId());
        if (sql.contains(":week")) q.setParameter("week", d.getWeekStart());
        return (Long) first(q);
    }

    private static Object first(Query q) {
        List<?> r = q.getResultList();
        return r.isEmpty() ? null : ((Number) r.getFirst()).longValue();
    }

    private long nextId() {
        return ((Number) em.createNativeQuery("select nextval('edu_class_doc_id_seq')")
                        .getSingleResult())
                .longValue();
    }

    private static ObjectNode obj(String json) {
        if (json == null || json.isBlank()) return JSON.createObjectNode();
        JsonNode n = JSON.readTree(json);
        return n.isObject() ? (ObjectNode) n : JSON.createObjectNode();
    }

    static Long num(Object v) {
        return v == null ? null : ((Number) v).longValue();
    }

    static LocalDate date(Object v) {
        if (v == null) return null;
        if (v instanceof LocalDate d) return d;
        if (v instanceof java.sql.Date d) return d.toLocalDate();
        throw new IllegalStateException("date " + v.getClass());
    }

    static Instant instant(Object v) {
        if (v == null) return null;
        if (v instanceof Instant i) return i;
        if (v instanceof java.time.OffsetDateTime o) return o.toInstant();
        if (v instanceof java.sql.Timestamp t) return t.toInstant();
        throw new IllegalStateException("timestamp " + v.getClass());
    }
}
