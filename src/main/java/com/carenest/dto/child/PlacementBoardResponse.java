package com.carenest.dto.child;

import com.carenest.utils.enums.PlacementAction;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Màn Xếp lớp năm học mới: lớp năm ACTIVE (nguồn) kèm trẻ đang học và kết quả đã xếp, lớp năm mới (đích) kèm chỗ đã dùng.
 * Dữ liệu trẻ chỉ gồm id, họ tên, ngày sinh (cần để xếp lớp). placementOpenFrom: ngày mở xếp lớp (kết thúc HK II năm
 * nguồn, CFG-YR-03); trước ngày đó bảng chỉ xem.
 */
public record PlacementBoardResponse(
        YearBrief year,
        YearBrief sourceYear,
        boolean editable,
        List<AgeGroupBrief> ageGroups,
        List<CampusBrief> campuses,
        List<SourceClass> classes,
        List<TargetClass> targets,
        List<NewAdmission> newAdmissions,
        LocalDate placementOpenFrom) {

    public PlacementBoardResponse(
            YearBrief year,
            YearBrief sourceYear,
            boolean editable,
            List<AgeGroupBrief> ageGroups,
            List<CampusBrief> campuses,
            List<SourceClass> classes,
            List<TargetClass> targets) {
        this(year, sourceYear, editable, ageGroups, campuses, classes, targets, List.of(), null);
    }

    public record YearBrief(Long id, String name) {}

    public record AgeGroupBrief(Long id, String shortName) {}

    public record CampusBrief(Long id, String name) {}

    public record SourceClass(
            Long id,
            String name,
            Long campusId,
            Long ageGroupId,
            Long nextAgeGroupId,
            boolean graduating,
            Long suggestedTargetId,
            List<ChildPlacement> children) {}

    /**
     * code, photoUrl: BE chưa có (luôn null), giữ để khớp dạng FE. programCompleted: lớp nhóm tuổi lớn nhất, kết quả
     * hoàn thành chương trình ở đánh giá cuối năm đã xác nhận (null = chưa đánh giá hoặc không phải lớp ra trường).
     * yearEndConfirmed: đã có
     * đánh giá cuối năm xác nhận (chỉ để tham khảo, không chặn xếp lớp).
     */
    public record ChildPlacement(
            Long id,
            String code,
            String fullName,
            String photoUrl,
            LocalDate birthDate,
            Placement placement,
            Boolean programCompleted,
            boolean yearEndConfirmed,
            boolean graduationEligible,
            Long suggestedAgeGroupId,
            Long suggestedTargetId) {}

    public record Placement(
            Long schoolYear,
            Long childId,
            Long fromClassId,
            PlacementAction action,
            Long toClassId,
            Long updatedBy,
            Instant updatedAt) {}

    public record TargetClass(Long id, String name, Long campusId, Long ageGroupId, Integer capacity, long taken) {}

    /** ageGroupId: nhóm tuổi của trẻ tính tại ngày bắt đầu năm học mới; null = không khớp nhóm nào. */
    public record NewAdmission(
            Long admissionId,
            Long childId,
            String fullName,
            LocalDate birthDate,
            Long campusId,
            Long targetClassId,
            LocalDate startDate,
            Long ageGroupId) {}
}
