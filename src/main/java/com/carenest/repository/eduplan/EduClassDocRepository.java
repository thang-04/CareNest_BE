package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduClassDoc;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EduClassDocRepository extends JpaRepository<EduClassDoc, Long>, EduClassDocLocking {

    // D28: lưu/xóa/tìm theo id định tuyến ở EduClassDocLockingImpl (lịch nhánh, giáo án tuần chưa là entity)
    @Override
    Optional<EduClassDoc> findById(Long id);

    @Override
    <S extends EduClassDoc> S save(S doc);

    @Override
    <S extends EduClassDoc> S saveAndFlush(S doc);

    @Override
    <S extends EduClassDoc> List<S> saveAll(Iterable<S> docs);

    @Override
    <S extends EduClassDoc> List<S> saveAllAndFlush(Iterable<S> docs);

    @Override
    void delete(EduClassDoc doc);

    @Override
    void deleteAll(Iterable<? extends EduClassDoc> docs);

    /** Loại tài liệu (kind) → bảng con; loại lạ ánh xạ thành rỗng (không khớp dòng nào). */
    static List<Class<? extends EduClassDoc>> typesOf(Collection<String> kinds) {
        List<Class<? extends EduClassDoc>> types = kinds.stream()
                // lịch nhánh, giáo án tuần chưa là entity (D28): fragment nạp riêng
                .filter(k -> !EduClassDoc.BRANCH.equals(k) && !EduClassDoc.DAY.equals(k))
                .map(EduClassDoc.TYPES::get)
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toList());
        // Tham số IN không được rỗng; lớp trừu tượng không có dòng nào nên không khớp
        if (types.isEmpty()) types.add(com.carenest.entity.eduplan.EduNoClassDoc.class);
        return types;
    }

    // D28: lịch nhánh lớp không phải entity ⇒ các hàm tìm hồ sơ ghép thêm lịch nhánh (id âm, đứng đầu như trước)
    private static List<EduClassDoc> withBranches(List<EduClassDoc> branches, List<EduClassDoc> docs) {
        if (branches.isEmpty()) return docs;
        List<EduClassDoc> all = new java.util.ArrayList<>(branches);
        all.addAll(docs);
        return all;
    }

    @Query("select d from EduClassDoc d where d.classroomId in :classIds order by d.id asc")
    List<EduClassDoc> findDocsByClassroomIds(@Param("classIds") Collection<Long> classroomIds);

    default List<EduClassDoc> findAllByClassroomIdInOrderByIdAsc(Collection<Long> classroomIds) {
        return withBranches(nonEntityDocs(classroomIds, null, true, true), findDocsByClassroomIds(classroomIds));
    }

    @Query("select d from EduClassDoc d where d.classroomId = :classId and d.yearPlanId = :planId")
    List<EduClassDoc> findDocsByClassroomAndPlan(@Param("classId") Long classroomId, @Param("planId") Long yearPlanId);

    default List<EduClassDoc> findAllByClassroomIdAndYearPlanId(Long classroomId, Long yearPlanId) {
        return withBranches(
                nonEntityDocs(List.of(classroomId), List.of(yearPlanId), true, true),
                findDocsByClassroomAndPlan(classroomId, yearPlanId));
    }

    @Query("select d from EduClassDoc d where d.classroomId in :classIds and d.yearPlanId in :planIds")
    List<EduClassDoc> findDocsByClassroomsAndPlans(
            @Param("classIds") Collection<Long> classroomIds, @Param("planIds") Collection<Long> yearPlanIds);

    /** Thành phần của các hồ sơ trong một trang danh sách (cùng lớp, cùng kế hoạch tổ). */
    default List<EduClassDoc> findAllByClassroomIdInAndYearPlanIdIn(
            Collection<Long> classroomIds, Collection<Long> yearPlanIds) {
        return withBranches(
                nonEntityDocs(classroomIds, yearPlanIds, true, true),
                findDocsByClassroomsAndPlans(classroomIds, yearPlanIds));
    }

    @Query("select d from EduClassDoc d where d.classroomId in :classIds and d.yearPlanId in :planIds"
            + " and type(d) in :types")
    List<EduClassDoc> findAllByClassroomIdInAndYearPlanIdInAndTypeIn(
            @Param("classIds") Collection<Long> classroomIds,
            @Param("planIds") Collection<Long> yearPlanIds,
            @Param("types") Collection<Class<? extends EduClassDoc>> types);

    default List<EduClassDoc> findAllByClassroomIdInAndYearPlanIdInAndKindIn(
            Collection<Long> classroomIds, Collection<Long> yearPlanIds, Collection<String> kinds) {
        return withBranches(
                nonEntityDocs(
                        classroomIds, yearPlanIds, kinds.contains(EduClassDoc.BRANCH), kinds.contains(EduClassDoc.DAY)),
                findAllByClassroomIdInAndYearPlanIdInAndTypeIn(classroomIds, yearPlanIds, typesOf(kinds)));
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
        // D28: lịch nhánh không phải entity ⇒ khi lọc có lịch nhánh thì ghép rồi mới cắt trang (id âm, đứng đầu)
        boolean withBranch = (allKinds || kinds.contains(EduClassDoc.BRANCH)) && semesterNo == null && themeId == null;
        boolean withDay = (allKinds || kinds.contains(EduClassDoc.DAY)) && semesterNo == null;
        List<EduClassDoc> branches = withBranch || withDay
                ? nonEntityDocs(classIds, null, withBranch, withDay).stream()
                        .filter(b -> themeId == null || themeId.equals(b.getThemeId()))
                        .filter(b -> allStatuses || statuses.contains(b.getStatus()))
                        .filter(b -> allPlans || !excludedPlanIds.contains(b.getYearPlanId()))
                        .filter(b -> allDocs
                                || authorClassIds.contains(b.getClassroomId())
                                || b.getStatus() == com.carenest.utils.enums.EduClassDocStatus.APPROVED)
                        .toList()
                : List.of();
        if (branches.isEmpty())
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
        List<EduClassDoc> all = withBranches(
                branches,
                findSummaryPageByTypes(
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
                                org.springframework.data.domain.Pageable.unpaged(pageable.getSort()))
                        .getContent());
        int from = (int) Math.min(pageable.getOffset(), all.size());
        return new org.springframework.data.domain.PageImpl<>(
                all.subList(from, Math.min(from + pageable.getPageSize(), all.size())), pageable, all.size());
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
        List<EduClassDoc> docs = findSummaryCandidatesByTypes(
                classIds, allKinds, typesOf(kinds), allStatuses, statuses, semesterNo, themeId);
        boolean branch = (allKinds || kinds.contains(EduClassDoc.BRANCH)) && semesterNo == null && themeId == null;
        boolean day = (allKinds || kinds.contains(EduClassDoc.DAY)) && semesterNo == null;
        if (!branch && !day) return docs;
        return withBranches(
                nonEntityDocs(classIds, null, branch, day).stream()
                        .filter(b -> themeId == null || themeId.equals(b.getThemeId()))
                        .filter(b -> allStatuses || statuses.contains(b.getStatus()))
                        .toList(),
                docs);
    }

    @Query(
            "select distinct d.yearPlanId from EduClassDoc d where d.classroomId in :classIds and d.yearPlanId is not null")
    List<Long> findDistinctYearPlanIds(@Param("classIds") Collection<Long> classIds);

    @Query("select d from EduClassDoc d where d.docKey = :key")
    Optional<EduClassDoc> findDocByKey(@Param("key") String docKey);

    default Optional<EduClassDoc> findByDocKey(String docKey) {
        return docKey != null && docKey.startsWith("bp_") || docKey != null && docKey.startsWith("dd_")
                ? nonEntityDoc(docKey)
                : findDocByKey(docKey);
    }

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
