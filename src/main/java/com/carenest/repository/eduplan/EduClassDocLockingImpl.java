package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduBranchCalendar;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduDayPlan;
import com.carenest.utils.enums.EduClassDocStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

class EduClassDocLockingImpl implements EduClassDocLocking {
    private static final String BRANCH_COLS = "id, doc_key, classroom_id, team_plan_id, status, created_by,"
            + " last_author_id, updated_by, created_at, updated_at, version";
    private static final String DAY_COLS = "id, doc_key, classroom_id, team_plan_id, theme_id, week_start, status,"
            + " content::text, approvals::text, history::text, source_doc_id, review_round, applied_policy_revision,"
            + " print_snapshot::text, completed_at, created_by, last_author_id, updated_by, created_at, updated_at, version";

    @PersistenceContext
    private EntityManager entityManager;

    // ---- đọc lịch nhánh, giáo án tuần -------------------------------------------------------------------------

    @Override
    public List<EduClassDoc> nonEntityDocs(
            Collection<Long> classroomIds, Collection<Long> yearPlanIds, boolean branches, boolean days) {
        if (classroomIds.isEmpty() || (yearPlanIds != null && yearPlanIds.isEmpty())) return List.of();
        String where =
                " where classroom_id in (:classIds)" + (yearPlanIds == null ? "" : " and team_plan_id in (:planIds)");
        List<EduClassDoc> out = new ArrayList<>();
        if (branches)
            out.addAll(branchRows(bind(
                    native_("select " + BRANCH_COLS + " from edu_branch_calendars" + where + " order by id"),
                    classroomIds,
                    yearPlanIds)));
        if (days)
            out.addAll(dayRows(bind(
                    native_("select " + DAY_COLS + " from edu_day_plan_weeks" + where + " order by id"),
                    classroomIds,
                    yearPlanIds)));
        return out;
    }

    @Override
    public Optional<EduClassDoc> nonEntityDoc(String docKey) {
        if (docKey == null) return Optional.empty();
        if (docKey.startsWith("bp_"))
            return branchRows(native_("select " + BRANCH_COLS + " from edu_branch_calendars where doc_key = :key")
                            .setParameter("key", docKey))
                    .stream()
                    .findFirst();
        if (docKey.startsWith("dd_"))
            return dayRows(native_("select " + DAY_COLS + " from edu_day_plan_weeks where doc_key = :key")
                            .setParameter("key", docKey))
                    .stream()
                    .findFirst();
        return Optional.empty();
    }

    private List<EduClassDoc> daysWhere(String where, Map<String, Object> params) {
        Query q = native_("select " + DAY_COLS + " from edu_day_plan_weeks where " + where + " order by id");
        params.forEach(q::setParameter);
        return dayRows(q);
    }

    private Query native_(String sql) {
        return entityManager.createNativeQuery(sql);
    }

    private static Query bind(Query q, Collection<Long> classIds, Collection<Long> planIds) {
        q.setParameter("classIds", classIds);
        if (planIds != null) q.setParameter("planIds", planIds);
        return q;
    }

    private static List<EduClassDoc> branchRows(Query q) {
        return rows(q).stream()
                .map(r -> EduClassDoc.branchCalendar(
                        num(r[0]),
                        (String) r[1],
                        num(r[2]),
                        num(r[3]),
                        EduClassDocStatus.valueOf((String) r[4]),
                        num(r[5]),
                        num(r[6]),
                        num(r[7]),
                        instant(r[8]),
                        instant(r[9]),
                        num(r[10])))
                .toList();
    }

    private static List<EduClassDoc> dayRows(Query q) {
        return rows(q).stream()
                .map(r -> EduClassDoc.dayPlan(
                        num(r[0]),
                        (String) r[1],
                        num(r[2]),
                        num(r[3]),
                        num(r[4]),
                        date(r[5]),
                        EduClassDocStatus.valueOf((String) r[6]),
                        (String) r[7],
                        (String) r[8],
                        (String) r[9],
                        num(r[10]),
                        ((Number) r[11]).intValue(),
                        num(r[12]),
                        (String) r[13],
                        instant(r[14]),
                        num(r[15]),
                        num(r[16]),
                        num(r[17]),
                        instant(r[18]),
                        instant(r[19]),
                        num(r[20])))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private static List<Object[]> rows(Query q) {
        return (List<Object[]>) q.getResultList();
    }

    private static Long num(Object v) {
        return v == null ? null : ((Number) v).longValue();
    }

    private static java.time.LocalDate date(Object v) {
        if (v == null) return null;
        if (v instanceof java.time.LocalDate d) return d;
        if (v instanceof java.sql.Date d) return d.toLocalDate();
        throw new IllegalStateException("date " + v.getClass());
    }

    private static Instant instant(Object v) {
        if (v == null) return null;
        if (v instanceof Instant i) return i;
        if (v instanceof java.time.OffsetDateTime o) return o.toInstant();
        if (v instanceof java.sql.Timestamp t) return t.toInstant();
        throw new IllegalStateException("timestamp " + v.getClass());
    }

    // ---- khóa ---------------------------------------------------------------------------------------------------

    @Override
    public Optional<EduClassDoc> findForUpdateByDocKey(String docKey) {
        if (docKey != null && (docKey.startsWith("bp_") || docKey.startsWith("dd_"))) {
            Optional<EduClassDoc> doc = nonEntityDoc(docKey);
            doc.filter(d -> d instanceof EduDayPlan).ifPresent(d -> lockRows(List.of(d.getId())));
            return doc.isPresent() && doc.get() instanceof EduDayPlan ? nonEntityDoc(docKey) : doc;
        }
        return lockAll("d.docKey = :docKey", Map.of("docKey", docKey)).stream().findFirst();
    }

    @Override
    public Optional<EduClassDoc> findForUpdateById(Long id) {
        Optional<EduClassDoc> doc =
                lockAll("d.id = :id", Map.of("id", id)).stream().findFirst();
        if (doc.isPresent()) return doc;
        lockRows(List.of(id));
        return daysWhere("id = :id", Map.of("id", id)).stream().findFirst();
    }

    @Override
    public Optional<EduClassDoc> reload(String docKey) {
        flushHistory();
        entityManager.flush();
        if (docKey != null && (docKey.startsWith("bp_") || docKey.startsWith("dd_"))) return nonEntityDoc(docKey);
        var docs = entityManager
                .createQuery("select d from EduClassDoc d where d.docKey = :docKey", EduClassDoc.class)
                .setParameter("docKey", docKey)
                .getResultList();
        docs.forEach(entityManager::refresh);
        return docs.stream().findFirst();
    }

    @Override
    public List<EduClassDoc> findAllByIdInForUpdateOrderByIdAsc(Collection<Long> ids) {
        if (ids.isEmpty()) return List.of();
        return withDays(lockAll("d.id in :ids", Map.of("ids", ids)), "id in (:ids)", Map.of("ids", ids));
    }

    @Override
    public List<EduClassDoc> findAllByStatusInForUpdateOrderByIdAsc(Collection<EduClassDocStatus> statuses) {
        if (statuses.isEmpty()) return List.of();
        return withDays(
                lockAll("d.status in :statuses", Map.of("statuses", statuses)),
                "status in (:statuses)",
                Map.of("statuses", statuses.stream().map(Enum::name).toList()));
    }

    @Override
    public List<EduClassDoc> findAllByYearPlanIdForUpdateOrderByIdAsc(Long yearPlanId) {
        return withDays(
                lockAll("d.yearPlanId = :yearPlanId", Map.of("yearPlanId", yearPlanId)),
                "team_plan_id = :planId",
                Map.of("planId", yearPlanId));
    }

    @Override
    public List<EduClassDoc> findAllByDossierForUpdateOrderByIdAsc(Long classroomId, Long yearPlanId, Long themeId) {
        String theme = themeId == null ? "d.themeId is null" : "d.themeId = :themeId";
        Map<String, Object> params = themeId == null
                ? Map.of("classroomId", classroomId, "yearPlanId", yearPlanId)
                : Map.of("classroomId", classroomId, "yearPlanId", yearPlanId, "themeId", themeId);
        List<EduClassDoc> docs =
                lockAll("d.classroomId = :classroomId and d.yearPlanId = :yearPlanId and " + theme, params);
        if (themeId == null) return docs;
        return withDays(
                docs,
                "classroom_id = :classId and team_plan_id = :planId and theme_id = :themeId",
                Map.of("classId", classroomId, "planId", yearPlanId, "themeId", themeId));
    }

    /** Khóa dòng chung của giáo án tuần rồi đọc lại, ghép theo thứ tự id với hồ sơ entity. */
    private List<EduClassDoc> withDays(List<EduClassDoc> docs, String where, Map<String, Object> params) {
        List<EduClassDoc> days = daysWhere(where, params);
        if (days.isEmpty()) return docs;
        lockRows(days.stream().map(EduClassDoc::getId).toList());
        List<EduClassDoc> all = new ArrayList<>(docs);
        all.addAll(daysWhere(where, params));
        all.sort(Comparator.comparing(EduClassDoc::getId));
        return all;
    }

    private void lockRows(Collection<Long> ids) {
        native_("select id from edu_plan_documents where id in (:ids) order by id for update")
                .setParameter("ids", ids)
                .getResultList();
    }

    // Đọc rồi khóa + nạp lại từng dòng theo thứ tự id: cùng thứ tự khóa như trước nên không sinh deadlock mới.
    private List<EduClassDoc> lockAll(String where, Map<String, Object> params) {
        flushHistory(); // refresh đọc lại lịch sử từ DB: ghi phần đang chờ trước
        var query = entityManager.createQuery(
                "select d from EduClassDoc d where " + where + " order by d.id asc", EduClassDoc.class);
        params.forEach(query::setParameter);
        List<EduClassDoc> docs = query.getResultList();
        docs.forEach(d -> entityManager.refresh(d, LockModeType.PESSIMISTIC_WRITE));
        return docs;
    }

    // ---- tìm theo id, lưu, xóa ---------------------------------------------------------------------------------

    @Override
    public Optional<EduClassDoc> findById(Long id) {
        if (id == null) return Optional.empty();
        EduClassDoc doc = entityManager.find(EduClassDoc.class, id);
        if (doc != null) return Optional.of(doc);
        return daysWhere("id = :id", Map.of("id", id)).stream().findFirst();
    }

    @Override
    public <S extends EduClassDoc> S save(S doc) {
        store(doc);
        deferHistory(List.of(doc));
        return doc;
    }

    @Override
    public <S extends EduClassDoc> S saveAndFlush(S doc) {
        S saved = save(doc);
        flushHistory();
        entityManager.flush();
        return saved;
    }

    @Override
    public <S extends EduClassDoc> List<S> saveAll(Iterable<S> docs) {
        List<S> list = new ArrayList<>();
        docs.forEach(d -> {
            store(d);
            list.add(d);
        });
        deferHistory(list);
        return list;
    }

    @Override
    public <S extends EduClassDoc> List<S> saveAllAndFlush(Iterable<S> docs) {
        List<S> saved = saveAll(docs);
        flushHistory();
        entityManager.flush();
        return saved;
    }

    @Override
    public void delete(EduClassDoc doc) {
        if (doc instanceof EduBranchCalendar) return;
        if (doc instanceof EduDayPlan) {
            entityManager.flush();
            int n = native_("delete from edu_day_plan_weeks where id = :id")
                    .setParameter("id", doc.getId())
                    .executeUpdate();
            if (n == 0) throw new ObjectOptimisticLockingFailureException(EduDayPlan.class, doc.getId());
            return;
        }
        entityManager.remove(entityManager.contains(doc) ? doc : entityManager.merge(doc));
    }

    @Override
    public void deleteAll(Iterable<? extends EduClassDoc> docs) {
        docs.forEach(this::delete);
    }

    private void store(EduClassDoc doc) {
        if (doc instanceof EduBranchCalendar) return; // lịch nhánh lưu qua EduBranchCalendarStore
        if (doc instanceof EduDayPlan) {
            storeDay(doc);
            return;
        }
        if (doc.getId() == null) entityManager.persist(doc);
        else if (!entityManager.contains(doc)) entityManager.merge(doc);
    }

    private static final String PENDING = "eduClassDoc:pendingHistory";

    /**
     * Lịch sử đổi ⇒ gom lại, ghi một câu cho cả lô trước khi đọc lại từ DB hoặc trước khi commit (luồng tính lại người
     * duyệt lưu từng hồ sơ một).
     */
    @SuppressWarnings("unchecked")
    private void deferHistory(List<? extends EduClassDoc> docs) {
        List<EduClassDoc> changed = docs.stream()
                .filter(d -> !(d instanceof EduBranchCalendar) && !(d instanceof EduDayPlan))
                .filter(EduClassDoc::historyChanged)
                .map(d -> (EduClassDoc) d)
                .toList();
        if (changed.isEmpty()) return;
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            writeHistory(changed);
            return;
        }
        var pending = (java.util.Set<EduClassDoc>)
                org.springframework.transaction.support.TransactionSynchronizationManager.getResource(PENDING);
        if (pending == null) {
            pending = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            org.springframework.transaction.support.TransactionSynchronizationManager.bindResource(PENDING, pending);
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void beforeCommit(boolean readOnly) {
                            flushHistory();
                        }

                        @Override
                        public void afterCompletion(int status) {
                            org.springframework.transaction.support.TransactionSynchronizationManager
                                    .unbindResourceIfPossible(PENDING);
                        }
                    });
        }
        pending.addAll(changed);
    }

    @SuppressWarnings("unchecked")
    private void flushHistory() {
        if (!org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive())
            return;
        var pending = (java.util.Set<EduClassDoc>)
                org.springframework.transaction.support.TransactionSynchronizationManager.getResource(PENDING);
        if (pending == null || pending.isEmpty()) return;
        List<EduClassDoc> changed =
                pending.stream().filter(EduClassDoc::historyChanged).toList();
        pending.clear();
        if (!changed.isEmpty()) writeHistory(changed);
    }

    private void writeHistory(List<EduClassDoc> changed) {
        entityManager.flush();
        // Một câu cho cả lô (tính lại người duyệt chạm nhiều hồ sơ một lúc)
        var payload = new StringBuilder("[");
        for (EduClassDoc d : changed) {
            if (payload.length() > 1) payload.append(',');
            payload.append("{\"id\":")
                    .append(d.getId())
                    .append(",\"h\":")
                    .append(d.getHistory())
                    .append('}');
        }
        native_("select count(edu_save_history((e->>'id')::bigint, e->'h'))"
                        + " from jsonb_array_elements(cast(:payload as jsonb)) e")
                .setParameter("payload", payload.append(']').toString())
                .getSingleResult();
        changed.forEach(EduClassDoc::markHistorySaved);
    }

    // Giáo án tuần ghi qua view edu_day_plan_weeks (trigger tách thành dòng ngày); sai phiên bản ⇒ không dòng nào đổi
    private void storeDay(EduClassDoc d) {
        entityManager.flush();
        Instant now = Instant.now();
        if (d.getId() == null) {
            Long id =
                    ((Number) native_("select nextval('edu_class_doc_id_seq')").getSingleResult()).longValue();
            native_("insert into edu_day_plan_weeks (id, doc_key, classroom_id, team_plan_id, theme_id, week_start,"
                            + " status, content, approvals, history, source_doc_id, review_round, applied_policy_revision,"
                            + " print_snapshot, completed_at, created_by, last_author_id, updated_by, created_at,"
                            + " updated_at, version) values (:id, :key, :classId, :planId, :themeId, :week, :status,"
                            + " cast(:content as jsonb), cast(:approvals as jsonb), cast(:history as jsonb), :source,"
                            + " :round, :policy, cast(:print as jsonb), :completed, :createdBy, :author, :updatedBy, :now,"
                            + " :now, 0)")
                    .setParameter("id", id)
                    .setParameter("key", d.getDocKey())
                    .setParameter("classId", d.getClassroomId())
                    .setParameter("planId", d.getYearPlanId())
                    .setParameter("themeId", d.getThemeId())
                    .setParameter("week", d.getWeekStart())
                    .setParameter("status", d.getStatus().name())
                    .setParameter("content", d.getContent())
                    .setParameter("approvals", d.getApprovals())
                    .setParameter("history", d.getHistory())
                    .setParameter("source", d.getSourceDocId())
                    .setParameter("round", d.getReviewRound())
                    .setParameter("policy", d.getAppliedPolicyRevision())
                    .setParameter("print", d.getPrintSnapshot())
                    .setParameter("completed", d.getCompletedAt())
                    .setParameter("createdBy", d.getCreatedBy())
                    .setParameter("author", d.getLastAuthorId())
                    .setParameter("updatedBy", d.getUpdatedBy())
                    .setParameter("now", now)
                    .executeUpdate();
            d.acceptStored(id, 0L, now);
            return;
        }
        if (!d.storedStateChanged()) return;
        int n = native_("update edu_day_plan_weeks set status = :status, content = cast(:content as jsonb),"
                        + " approvals = cast(:approvals as jsonb), history = cast(:history as jsonb), source_doc_id = :source,"
                        + " review_round = :round, applied_policy_revision = :policy, print_snapshot = cast(:print as jsonb),"
                        + " completed_at = :completed, last_author_id = :author, updated_by = :updatedBy, updated_at = :now,"
                        + " version = :next where id = :id and version = :version")
                .setParameter("status", d.getStatus().name())
                .setParameter("content", d.getContent())
                .setParameter("approvals", d.getApprovals())
                .setParameter("history", d.getHistory())
                .setParameter("source", d.getSourceDocId())
                .setParameter("round", d.getReviewRound())
                .setParameter("policy", d.getAppliedPolicyRevision())
                .setParameter("print", d.getPrintSnapshot())
                .setParameter("completed", d.getCompletedAt())
                .setParameter("author", d.getLastAuthorId())
                .setParameter("updatedBy", d.getUpdatedBy())
                .setParameter("now", now)
                .setParameter("next", d.getVersion() + 1)
                .setParameter("id", d.getId())
                .setParameter("version", d.getVersion())
                .executeUpdate();
        if (n == 0) throw new ObjectOptimisticLockingFailureException(EduDayPlan.class, d.getId());
        d.acceptStored(d.getId(), d.getVersion() + 1, now);
    }
}
