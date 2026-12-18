package com.carenest.dto.attendance;

import com.carenest.utils.enums.DayPart;
import com.carenest.utils.enums.HealthAction;
import com.carenest.utils.enums.HealthSymptom;
import com.carenest.utils.enums.MealSession;
import com.carenest.utils.enums.ParentAttendanceStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * App phụ huynh xem điểm danh, sức khỏe đầu ngày của con (AUTH-04, ATT-15). Chỉ số đã ghi: ngày đang được mở lại thì
 * trả số trước khi mở lại; mỗi dòng mang lớp của ngày đó (trẻ chuyển lớp / đã nghỉ học vẫn xem được số cũ).
 */
public final class ParentAttendanceDtos {

    private ParentAttendanceDtos() {}

    /** absentPart: buổi nghỉ; absentPartUnexcused phân biệt sáng vắng không phép; arrivedAt: lúc GV ghi có mặt. */
    public record ParentTodayResponse(
            LocalDate date,
            ParentAttendanceStatus status,
            DayPart absentPart,
            boolean absentPartUnexcused,
            Instant arrivedAt,
            Long classId,
            String className) {}

    /**
     * mealsEaten: bữa trẻ ăn; cancelledMeals: bữa của nhóm tuổi không ăn vì vắng / nghỉ buổi;
     * pickedUpByName và pickedUpAt: người đón và thời điểm trả trẻ thành công.
     */
    public record ParentAttendanceDay(
            LocalDate date,
            ParentAttendanceStatus status,
            DayPart absentPart,
            boolean absentPartUnexcused,
            Instant arrivedAt,
            List<MealSession> mealsEaten,
            List<MealSession> cancelledMeals,
            String pickedUpByName,
            Long classId,
            String className,
            Instant pickedUpAt) {}

    /** Ngày học trẻ đang học tới hôm nay; present / excused / absent quy đổi nửa buổi 0,5 (ATT-14). */
    public record ParentAttendanceTotals(int schoolDays, double present, double excused, double absent) {}

    /**
     * Lịch sinh hoạt đang áp dụng trong ngày để phụ huynh chủ động giờ đưa, đón trẻ; không kèm lịch sử cấu hình.
     * {@code effectiveFrom} null khi trường chưa cấu hình (giờ mặc định); {@code upcoming} null khi không có lịch đổi giờ.
     */
    public record ParentAttendanceSchedule(
            LocalDate date,
            Long schoolYearId,
            String schoolYearName,
            LocalTime dropoffOpenFrom,
            LocalTime morningStart,
            LocalTime morningEnd,
            LocalTime afternoonStart,
            LocalTime latestAfternoonArrival,
            LocalTime pickupStart,
            LocalTime fullDayPickupFrom,
            LocalTime pickupEnd,
            LocalTime afternoonEnd,
            LocalTime attendanceCutoff,
            LocalDate effectiveFrom,
            ParentUpcomingSchedule upcoming) {}

    /** Lịch đổi giờ gần nhất đã hẹn, đủ mười mốc để App so với giờ đang áp dụng. */
    public record ParentUpcomingSchedule(
            LocalDate effectiveFrom,
            LocalTime dropoffOpenFrom,
            LocalTime morningStart,
            LocalTime morningEnd,
            LocalTime afternoonStart,
            LocalTime latestAfternoonArrival,
            LocalTime pickupStart,
            LocalTime fullDayPickupFrom,
            LocalTime pickupEnd,
            LocalTime afternoonEnd,
            LocalTime attendanceCutoff) {}

    public record ParentAttendanceResponse(
            Long childId,
            LocalDate from,
            LocalDate to,
            List<ParentAttendanceDay> days,
            ParentAttendanceTotals totals) {}

    /**
     * Một lần ghi nhận sức khỏe đầu ngày. recordedAt: thời điểm ghi; note: ghi chú GV gửi phụ huynh.
     * actions: việc GV đã làm (PAR-01, HLT-14); referral: chỉ có khi chuyển cơ sở y tế.
     */
    public record ParentDailyHealthResponse(
            LocalDate date,
            BigDecimal temperature,
            List<HealthSymptom> symptoms,
            String note,
            String recordedByName,
            Long classId,
            String className,
            Instant recordedAt,
            List<HealthAction> actions,
            DailyHealthEntryResponse.Referral referral) {}
}
