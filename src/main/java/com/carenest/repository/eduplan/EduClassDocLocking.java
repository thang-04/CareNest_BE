package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.utils.enums.EduClassDocStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * D28: hồ sơ lớp là entity trên edu_plan_documents (gói học kỳ, kế hoạch chủ đề, tuần, hồ sơ ngày). Lịch nhánh lớp và
 * giáo án tuần chưa là entity: fragment này đọc/ghi chúng riêng và ghép vào kết quả, định tuyến lưu/xóa theo loại,
 * khóa dòng (FOR UPDATE) để hai người duyệt không chồng nhau.
 */
public interface EduClassDocLocking {
    Optional<EduClassDoc> findForUpdateByDocKey(String docKey);

    /** Giáo án ngày theo id đầu tuần mà học liệu tham chiếu, đọc theo lô không khóa. */
    List<EduClassDoc> findDayPlansByIds(Collection<Long> ids);

    /** Lịch nhánh lớp + giáo án tuần (không phải entity): theo lớp, kế hoạch tổ (null = mọi kế hoạch). */
    List<EduClassDoc> nonEntityDocs(
            Collection<Long> classroomIds, Collection<Long> yearPlanIds, boolean branches, boolean days);

    Optional<EduClassDoc> nonEntityDoc(String docKey);

    Optional<EduClassDoc> findForUpdateById(Long id);

    /** Đọc lại từ DB (lịch nhánh, giáo án tuần dựng từ dòng nhánh/ngày nên bản trong bộ nhớ có thể cũ). */
    Optional<EduClassDoc> reload(String docKey);

    List<EduClassDoc> findAllByIdInForUpdateOrderByIdAsc(Collection<Long> ids);

    List<EduClassDoc> findAllByStatusInForUpdateOrderByIdAsc(Collection<EduClassDocStatus> statuses);

    List<EduClassDoc> findAllByYearPlanIdForUpdateOrderByIdAsc(Long yearPlanId);

    List<EduClassDoc> findAllByDossierForUpdateOrderByIdAsc(Long classroomId, Long yearPlanId, Long themeId);

    Optional<EduClassDoc> findById(Long id);

    <S extends EduClassDoc> S save(S doc);

    <S extends EduClassDoc> S saveAndFlush(S doc);

    <S extends EduClassDoc> List<S> saveAll(Iterable<S> docs);

    <S extends EduClassDoc> List<S> saveAllAndFlush(Iterable<S> docs);

    void delete(EduClassDoc doc);

    void deleteAll(Iterable<? extends EduClassDoc> docs);
}
