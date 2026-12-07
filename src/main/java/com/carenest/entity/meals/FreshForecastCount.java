package com.carenest.entity.meals;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * Sĩ số một nhóm tuổi của bản dự trù: số đang học lúc lập (tham chiếu) và số dự kiến PHT chốt để tính suất. Bảng con
 * {@code fresh_forecast_counts}.
 */
@Embeddable
public record FreshForecastCount(
        @Column(name = "age_group_id", nullable = false) Long ageGroupId,
        @Column(name = "enrolled_count", nullable = false) int enrolledCount,
        @Column(name = "expected_count", nullable = false) int expectedCount) {

    public static FreshForecastCount of(Long ageGroupId, int enrolledCount, int expectedCount) {
        return new FreshForecastCount(ageGroupId, enrolledCount, expectedCount);
    }
}
