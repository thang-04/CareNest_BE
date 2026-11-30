package com.carenest.dto.meals;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/** Lập bổ sung một cơ sở trong luồng dự trù cả trường, có kiểm tra lại bản hiện hành. */
public record SchoolForecastRequest(
        @NotNull Long campusId,
        @NotNull LocalDate date,
        @NotNull LocalDate periodFrom,
        @NotNull LocalDate periodTo) {}
