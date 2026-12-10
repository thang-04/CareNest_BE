package com.carenest.dto.organization;

/** Giáo viên không cử dạy thay được cho lớp trong khoảng ngày, kèm lý do ngắn để hiện ở ô chọn. */
public record UnavailableSubstituteResponse(Long teacherId, String reason) {}
