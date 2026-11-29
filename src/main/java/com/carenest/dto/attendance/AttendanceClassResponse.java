package com.carenest.dto.attendance;

import com.carenest.utils.enums.MealSession;
import java.time.LocalDate;
import java.util.List;

/**
 * Lớp của năm học người dùng xem được. teaches = giáo viên được phân công lớp; canRecord = teaches và năm đang hoạt động;
 * canUnlock = HT/PHT điểm trường, năm đang hoạt động.
 */
public record AttendanceClassResponse(
        Long id,
        String name,
        Long campusId,
        Long ageGroupId,
        List<MealSession> mealSessions,
        boolean teaches,
        boolean canRecord,
        boolean canUnlock,
        Boolean historicalReadOnly,
        LocalDate lastReadableDate,
        // Tên ngắn điểm trường: giáo viên không đọc được danh sách điểm trường
        String campusName) {}
