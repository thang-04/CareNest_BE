package com.carenest.entity.meals;

import java.time.Instant;

/** Một dòng lịch sử biên bản: chốt hoặc sửa lại; {@code note} là lý do sửa lại. */
public record InspectionEvent(String action, Long actorId, String actorName, Instant at, String note) {

    public static final String SIGNED = "SIGNED";
    public static final String REOPENED = "REOPENED";
}
