package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.utils.enums.EduClassDocStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Gửi / duyệt kế hoạch giáo dục đổi trạng thái nhiều tài liệu một lúc: khóa dòng (FOR UPDATE) để hai người duyệt
 * không chồng nhau. Tài liệu lớp nằm ở 6 bảng; PostgreSQL không khóa được UNION nên khóa từng dòng ở bảng của nó.
 */
public interface EduClassDocLocking {
    Optional<EduClassDoc> findForUpdateByDocKey(String docKey);

    Optional<EduClassDoc> findForUpdateById(Long id);

    /** Đọc lại từ DB, dùng cho lịch nhánh (view dựng từ edu_branches nên bản trong bộ nhớ bị cũ sau khi lưu). */
    Optional<EduClassDoc> reload(String docKey);

    List<EduClassDoc> findAllByIdInForUpdateOrderByIdAsc(Collection<Long> ids);

    List<EduClassDoc> findAllByStatusInForUpdateOrderByIdAsc(Collection<EduClassDocStatus> statuses);

    List<EduClassDoc> findAllByYearPlanIdForUpdateOrderByIdAsc(Long yearPlanId);

    List<EduClassDoc> findAllByDossierForUpdateOrderByIdAsc(Long classroomId, Long yearPlanId, Long themeId);
}
