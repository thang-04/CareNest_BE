package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduClassDoc;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EduClassDocRepository extends JpaRepository<EduClassDoc, Long>, EduClassDocLocking {

    /** Loại tài liệu (kind) → bảng con; loại lạ ánh xạ thành rỗng (không khớp dòng nào). */
    static List<Class<? extends EduClassDoc>> typesOf(Collection<String> kinds) {
        List<Class<? extends EduClassDoc>> types = kinds.stream()
                .map(EduClassDoc.TYPES::get)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toList());
        // Tham số IN không được rỗng; lớp trừu tượng không có dòng nào nên không khớp
        if (types.isEmpty()) types.add(com.carenest.entity.eduplan.EduThemeScopedClassDoc.class);
        return types;
    }

    List<EduClassDoc> findAllByClassroomIdInOrderByIdAsc(Collection<Long> classroomIds);

    List<EduClassDoc> findAllByClassroomIdAndYearPlanId(Long classroomId, Long yearPlanId);

    /** Thành phần của các hồ sơ trong một trang danh sách (cùng lớp, cùng kế hoạch tổ). */
    List<EduClassDoc> findAllByClassroomIdInAndYearPlanIdIn(
            Collection<Long> classroomIds, Collection<Long> yearPlanIds);

    @Query("select d from EduClassDoc d where d.classroomId in :classIds and d.yearPlanId in :planIds"
            + " and type(d) in :types")
    List<EduClassDoc> findAllByClassroomIdInAndYearPlanIdInAndTypeIn(
            @Param("classIds") Collection<Long> classroomIds,
            @Param("planIds") Collection<Long> yearPlanIds,
            @Param("types") Collection<Class<? extends EduClassDoc>> types);

    default List<EduClassDoc> findAllByClassroomIdInAndYearPlanIdInAndKindIn(
            Collection<Long> classroomIds, Collection<Long> yearPlanIds, Collection<String> kinds) {
        return findAllByClassroomIdInAndYearPlanIdInAndTypeIn(classroomIds, yearPlanIds, typesOf(kinds));
    }

    // Danh sách gọn (edu-list-paging, Tiền 25/11/2026): lọc + phân trang ngay ở truy vấn; cờ all* = không lọc trường đó
    String SUMMARY_WHERE = "d.classroomId in :classIds and (:allKinds = true or type(d) in :types)"
            + " and (:allStatuses = true or d.status in :statuses)"
            + " and (:semesterNo is null or d.semesterNo = :semesterNo) and (:themeId is null or d.themeId = :themeId)";

    // EDU-112 (4): "chỉ bản đang hiệu lực" loại hồ sơ thuộc kế hoạch tổ đã bị phiên bản mới thay thế
    String SUMMARY_PAGE_WHERE = SUMMARY_WHERE + " and (:allPlans = true or d.yearPlanId not in :excludedPlanIds)"
            // Người không soạn lớp chỉ thấy hồ sơ đã ban hành hoặc đã từng ban hành (không thấy khung chưa ban hành)
            + " and (:allDocs = true or d.classroomId in :authorClassIds"
            + " or d.status = com.carenest.utils.enums.EduClassDocStatus.APPROVED"
            + " or exists (select r.id from EduClassDocRelease r where r.semesterPackageId = d.id or r.dayDossierId = d.id))";

    @Query(
            value = "select d from EduClassDoc d where " + SUMMARY_PAGE_WHERE,
            countQuery = "select count(d) from EduClassDoc d where " + SUMMARY_PAGE_WHERE)
    org.springframework.data.domain.Page<EduClassDoc> findSummaryPageByTypes(
            @Param("classIds") Collection<Long> classIds,
            @Param("allKinds") boolean allKinds,
            @Param("types") Collection<Class<? extends EduClassDoc>> types,
            @Param("allStatuses") boolean allStatuses,
            @Param("statuses") Collection<com.carenest.utils.enums.EduClassDocStatus> statuses,
            @Param("semesterNo") Integer semesterNo,
            @Param("themeId") Long themeId,
            @Param("allPlans") boolean allPlans,
            @Param("excludedPlanIds") Collection<Long> excludedPlanIds,
            @Param("allDocs") boolean allDocs,
            @Param("authorClassIds") Collection<Long> authorClassIds,
            org.springframework.data.domain.Pageable pageable);

    default org.springframework.data.domain.Page<EduClassDoc> findSummaryPage(
            Collection<Long> classIds,
            boolean allKinds,
            Collection<String> kinds,
            boolean allStatuses,
            Collection<com.carenest.utils.enums.EduClassDocStatus> statuses,
            Integer semesterNo,
            Long themeId,
            boolean allPlans,
            Collection<Long> excludedPlanIds,
            boolean allDocs,
            Collection<Long> authorClassIds,
            org.springframework.data.domain.Pageable pageable) {
        return findSummaryPageByTypes(
                classIds,
                allKinds,
                typesOf(kinds),
                allStatuses,
                statuses,
                semesterNo,
                themeId,
                allPlans,
                excludedPlanIds,
                allDocs,
                authorClassIds,
                pageable);
    }

    @Query("select d from EduClassDoc d where " + SUMMARY_WHERE + " order by d.id asc")
    List<EduClassDoc> findSummaryCandidatesByTypes(
            @Param("classIds") Collection<Long> classIds,
            @Param("allKinds") boolean allKinds,
            @Param("types") Collection<Class<? extends EduClassDoc>> types,
            @Param("allStatuses") boolean allStatuses,
            @Param("statuses") Collection<com.carenest.utils.enums.EduClassDocStatus> statuses,
            @Param("semesterNo") Integer semesterNo,
            @Param("themeId") Long themeId);

    default List<EduClassDoc> findSummaryCandidates(
            Collection<Long> classIds,
            boolean allKinds,
            Collection<String> kinds,
            boolean allStatuses,
            Collection<com.carenest.utils.enums.EduClassDocStatus> statuses,
            Integer semesterNo,
            Long themeId) {
        return findSummaryCandidatesByTypes(
                classIds, allKinds, typesOf(kinds), allStatuses, statuses, semesterNo, themeId);
    }

    @Query(
            "select distinct d.yearPlanId from EduClassDoc d where d.classroomId in :classIds and d.yearPlanId is not null")
    List<Long> findDistinctYearPlanIds(@Param("classIds") Collection<Long> classIds);

    Optional<EduClassDoc> findByDocKey(String docKey);

    @Query("select d from EduClassDoc d where type(d) in :types and d.status in :statuses")
    List<EduClassDoc> findAllByTypeInAndStatusIn(
            @Param("types") Collection<Class<? extends EduClassDoc>> types,
            @Param("statuses") Collection<com.carenest.utils.enums.EduClassDocStatus> statuses);

    default List<EduClassDoc> findAllByKindInAndStatusIn(
            Collection<String> kinds, Collection<com.carenest.utils.enums.EduClassDocStatus> statuses) {
        return findAllByTypeInAndStatusIn(typesOf(kinds), statuses);
    }

    // EDU-100: giáo án đã ghi kết quả hoạt động (đánh giá sau dạy) thì không xóa theo nhánh
    @Query(
            value = "select exists(select 1 from daily_activity_results r where r.week_plan_id in (:ids))",
            nativeQuery = true)
    boolean hasActivityResults(@Param("ids") Collection<Long> ids);
}
