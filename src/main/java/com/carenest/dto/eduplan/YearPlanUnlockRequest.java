package com.carenest.dto.eduplan;

import java.time.LocalDate;

/** Spec 004 (Q5): Hiệu trưởng mở khóa kế hoạch năm học / tổ — hạn mới bắt buộc, lý do tùy chọn ở chi tiết. */
public record YearPlanUnlockRequest(String note, LocalDate deadline, Boolean fromDetail) {}
