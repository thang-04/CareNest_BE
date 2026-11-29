package com.carenest.dto.organization;

import java.time.LocalDate;
import java.util.List;

public record ClassTeachersResponse(
        Long id,
        String name,
        Long campusId,
        Long ageGroupId,
        long childCount,
        Integer capacity,
        List<Long> teacherIds,
        Long homeroomTeacherId,
        // Tên giáo viên kèm theo để năm đã kết thúc vẫn hiện đúng người (không phụ thuộc danh sách giáo viên hiện tại)
        List<Teacher> teachers,
        // GV đứng lớp đang bị khóa tài khoản: không điểm danh, đánh giá được nên cần người thay
        List<Long> lockedTeacherIds,
        // Dạy thay đang hoặc sắp diễn ra: không tính vào giáo viên của lớp (AUTH-24)
        List<Substitute> substitutes) {

    public record Teacher(Long id, String fullName) {}

    public record Substitute(Long assignmentId, Long id, String fullName, LocalDate validFrom, LocalDate validTo) {}
}
