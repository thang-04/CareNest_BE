package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduBranchCalendar;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.utils.enums.EduClassDocStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

class EduClassDocLockingImpl implements EduClassDocLocking {
    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Optional<EduClassDoc> findForUpdateByDocKey(String docKey) {
        return lockAll("d.docKey = :docKey", Map.of("docKey", docKey), true).stream()
                .findFirst();
    }

    @Override
    public Optional<EduClassDoc> findForUpdateById(Long id) {
        return lockAll("d.id = :id", Map.of("id", id), true).stream().findFirst();
    }

    @Override
    public Optional<EduClassDoc> reload(String docKey) {
        entityManager.flush();
        var docs = entityManager
                .createQuery("select d from EduClassDoc d where d.docKey = :docKey", EduClassDoc.class)
                .setParameter("docKey", docKey)
                .getResultList();
        docs.forEach(entityManager::refresh);
        return docs.stream().findFirst();
    }

    @Override
    public List<EduClassDoc> findAllByIdInForUpdateOrderByIdAsc(Collection<Long> ids) {
        return ids.isEmpty() ? List.of() : lockAll("d.id in :ids", Map.of("ids", ids), false);
    }

    @Override
    public List<EduClassDoc> findAllByStatusInForUpdateOrderByIdAsc(Collection<EduClassDocStatus> statuses) {
        return statuses.isEmpty() ? List.of() : lockAll("d.status in :statuses", Map.of("statuses", statuses), false);
    }

    @Override
    public List<EduClassDoc> findAllByYearPlanIdForUpdateOrderByIdAsc(Long yearPlanId) {
        return lockAll("d.yearPlanId = :yearPlanId", Map.of("yearPlanId", yearPlanId), false);
    }

    @Override
    public List<EduClassDoc> findAllByDossierForUpdateOrderByIdAsc(Long classroomId, Long yearPlanId, Long themeId) {
        String theme = themeId == null ? "d.themeId is null" : "d.themeId = :themeId";
        Map<String, Object> params = themeId == null
                ? Map.of("classroomId", classroomId, "yearPlanId", yearPlanId)
                : Map.of("classroomId", classroomId, "yearPlanId", yearPlanId, "themeId", themeId);
        return lockAll("d.classroomId = :classroomId and d.yearPlanId = :yearPlanId and " + theme, params, false);
    }

    // Đọc qua UNION (không khóa) rồi khóa + nạp lại từng dòng theo thứ tự id ở đúng bảng con: cùng thứ tự khóa như
    // trước nên không sinh deadlock mới. Truy vấn tự flush thay đổi đang chờ nên refresh không làm mất dữ liệu.
    private List<EduClassDoc> lockAll(String where, Map<String, Object> params, boolean refreshView) {
        var query = entityManager.createQuery(
                "select d from EduClassDoc d where " + where + " order by d.id asc", EduClassDoc.class);
        params.forEach(query::setParameter);
        List<EduClassDoc> docs = query.getResultList();
        // Lịch nhánh là view, không khóa được (luồng ghi đã khóa dòng kế hoạch tổ); tra một hồ sơ thì nạp lại để kiểm
        // đúng phiên bản, tra cả lô (tính lại người duyệt) thì bỏ qua
        docs.forEach(d -> {
            if (!(d instanceof EduBranchCalendar)) entityManager.refresh(d, LockModeType.PESSIMISTIC_WRITE);
            else if (refreshView) entityManager.refresh(d);
        });
        return docs;
    }
}
