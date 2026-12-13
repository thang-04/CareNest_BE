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

class EduClassDocLockingImpl implements EduClassDocLocking {
    private static final String BRANCH_COLS = "id, doc_key, classroom_id, team_plan_id, status, created_by,"
            + " last_author_id, created_at, updated_at, version";

    // D21/D28: lịch nhánh lớp suy ra từ nhánh của lớp và gói học kỳ (không phải hồ sơ): trạng thái theo gói học kỳ,
    // phiên bản = lock_version lớn nhất của các nhánh, người sửa cuối theo nhánh sửa gần nhất
    private static final String BRANCH_SOURCE = "(with keys as (select classroom_id, team_plan_id from edu_branches"
            + " where classroom_id is not null union select classroom_id, team_plan_id from edu_plan_documents"
            + " where doc_type = 'SEMESTER')"
            + " select -(k.classroom_id * 1000000000 + k.team_plan_id) as id,"
            + " 'bp_' || k.classroom_id || '_' || k.team_plan_id as doc_key, k.classroom_id, k.team_plan_id,"
            + " case when s.in_review then 'REVIEW' when s.approved then 'APPROVED' else 'DRAFT' end as status,"
            + " coalesce(b.author, s.created_by) as created_by, coalesce(b.author, s.created_by) as last_author_id,"
            + " coalesce(b.created_at, s.created_at) as created_at, coalesce(b.updated_at, s.updated_at) as updated_at,"
            + " coalesce(b.version, 0)::bigint as version"
            + " from keys k"
            + " cross join lateral (select max(lock_version) as version, min(created_at) as created_at,"
            + "   max(updated_at) as updated_at, (array_agg(updated_by order by updated_at desc)"
            + "   filter (where updated_by is not null))[1] as author from edu_branches e"
            + "   where e.classroom_id = k.classroom_id and e.team_plan_id = k.team_plan_id) b"
            + " cross join lateral (select bool_or(status = 'REVIEW') as in_review, bool_or(status = 'APPROVED') as approved,"
            + "   min(created_by) as created_by, min(created_at) as created_at, max(updated_at) as updated_at"
            + "   from edu_plan_documents p where p.doc_type = 'SEMESTER' and p.classroom_id = k.classroom_id"
            + "   and p.team_plan_id = k.team_plan_id) s) bc";

    @PersistenceContext
    private EntityManager entityManager;

    private EduDayPlanStore days() {
        return new EduDayPlanStore(entityManager, new EduClassDocHistory(entityManager));
    }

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
                    native_("select " + BRANCH_COLS + " from " + BRANCH_SOURCE + "" + where + " order by id"),
                    classroomIds,
                    yearPlanIds)));
        if (days) {
            Map<String, Object> params = new java.util.HashMap<>(Map.of("classIds", classroomIds));
            if (yearPlanIds != null) params.put("planIds", yearPlanIds);
            out.addAll(days().where(where.replace(" where ", ""), params));
        }
        return out;
    }

    @Override
    public Optional<EduClassDoc> nonEntityDoc(String docKey) {
        if (docKey == null) return Optional.empty();
        if (docKey.startsWith("bp_"))
            return branchRows(native_("select " + BRANCH_COLS + " from " + BRANCH_SOURCE + " where doc_key = :key")
                            .setParameter("key", docKey))
                    .stream()
                    .findFirst();
        if (docKey.startsWith("dd_"))
            return days().where("doc_key = :key", Map.of("key", docKey)).stream()
                    .findFirst();
        return Optional.empty();
    }

    @Override
    public List<EduClassDoc> findDayPlansByIds(Collection<Long> ids) {
        return ids.isEmpty() ? List.of() : daysWhere("id in (:ids)", Map.of("ids", ids));
    }

    private List<EduClassDoc> daysWhere(String where, Map<String, Object> params) {
        return days().where(where, params);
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
                        instant(r[7]),
                        instant(r[8]),
                        num(r[9])))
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
            days().delete(doc);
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
            days().store(doc);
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
        entityManager.flush(); // dòng chung phải có trước khi chèn sự kiện
        Map<Long, String> map = new java.util.LinkedHashMap<>();
        changed.forEach(d -> map.put(d.getId(), d.getHistory()));
        new EduClassDocHistory(entityManager).save(map);
        changed.forEach(EduClassDoc::markHistorySaved);
    }
}
