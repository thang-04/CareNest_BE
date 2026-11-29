package com.carenest.dto.organization;

import java.util.List;

/**
 * Màn Phân công giáo viên: lớp của năm học (trong phạm vi người xem) và giáo viên có thể chọn. {@code
 * substituteCandidates}: mọi giáo viên, vì người dạy thay được lấy từ điểm trường khác (SCH-04).
 */
public record TeacherAssignmentResponse(
        SchoolYearDetailResponse year,
        List<AgeGroupDetailResponse> ageGroups,
        List<ClassTeachersResponse> classes,
        List<TeacherCandidateResponse> teachers,
        List<TeacherCandidateResponse> substituteCandidates) {}
