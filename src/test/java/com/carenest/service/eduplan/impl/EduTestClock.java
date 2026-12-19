package com.carenest.service.eduplan.impl;

import com.carenest.dto.eduplan.YearPlanRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Clock cố định cho integration test kế hoạch giáo dục. EDU-55/23 (Tiền 29/11/2026) chặn lưu chủ đề bắt đầu trước hôm
 * nay; dữ liệu test là lịch năm học đã bắt đầu nên lúc lưu kế hoạch tạm lùi "hôm nay" về trước chủ đề sớm nhất rồi
 * trả lại, các luật hạn chót vẫn chạy theo ngày cố định.
 */
public final class EduTestClock extends Clock {
    private final ZoneId zone;
    private volatile Instant now;

    public EduTestClock(Instant now, ZoneId zone) {
        this.now = now;
        this.zone = zone;
    }

    void setInstant(Instant instant) {
        now = Objects.requireNonNull(instant);
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return new EduTestClock(now, zone);
    }

    @Override
    public Instant instant() {
        return now;
    }

    /** Chạy {@code call} với "hôm nay" là ngày trước chủ đề sớm nhất của request nếu chủ đề đó đã qua. */
    public static <T> T beforeThemes(Clock clock, YearPlanRequest request, Supplier<T> call) {
        LocalDate earliest = request == null || request.themes() == null
                ? null
                : request.themes().stream()
                        .map(YearPlanRequest.Theme::startDate)
                        .filter(Objects::nonNull)
                        .min(LocalDate::compareTo)
                        .orElse(null);
        if (!(clock instanceof EduTestClock test) || earliest == null || !earliest.isBefore(LocalDate.now(test)))
            return call.get();
        Instant saved = test.now;
        test.now = earliest.minusDays(1).atStartOfDay(test.zone).toInstant();
        try {
            return call.get();
        } finally {
            test.now = saved;
        }
    }
}
