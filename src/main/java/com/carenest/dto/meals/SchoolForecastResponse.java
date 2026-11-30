package com.carenest.dto.meals;

import java.time.LocalDate;
import java.util.List;

/** Tổng hàng tươi trong kỳ đang xem; mỗi cơ sở giữ bản gốc và phân biệt đã lưu với xem trước. */
public record SchoolForecastResponse(
        LocalDate date,
        LocalDate periodFrom,
        LocalDate periodTo,
        List<FreshForecastResponse.FreshForecastDay> days,
        List<FreshForecastResponse.FreshForecastLine> lines,
        List<CampusForecast> campuses) {
    public record CampusForecast(
            Long campusId,
            String name,
            boolean saved,
            boolean canCreate,
            String reason,
            FreshForecastResponse forecast) {}
}
