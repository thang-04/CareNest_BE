package com.carenest.entity.meals;

import java.time.Instant;

/** Một dòng lịch sử biên bản: chốt, sửa lại hoặc ghi bù ngày đã qua; {@code note} là lý do. */
public record InspectionEvent(String action, Long actorId, String actorName, Instant at, String note) {

    public static final String SIGNED = "SIGNED";
    public static final String REOPENED = "REOPENED";
    public static final String PAST_EDITED = "PAST_EDITED";
}
