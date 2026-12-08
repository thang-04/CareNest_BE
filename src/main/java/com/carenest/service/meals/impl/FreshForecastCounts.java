package com.carenest.service.meals.impl;

import com.carenest.dto.organization.AgeGroupDetailResponse;
import com.carenest.entity.meals.FreshForecastCount;
import com.carenest.service.organization.AgeGroupService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Sĩ số của bản dự trù theo kỳ (NUT-07, Thắng chốt 07/12/2026 bỏ bảng {@code fresh_forecast_counts}): số dự kiến của nhóm
 * tuổi = số trẻ lớn nhất của nhóm ở điểm trường trong các bản cân đối lần 1 của kỳ; kỳ chưa có bản cân đối nào thì lấy số
 * đang học đầu kỳ.
 */
@Component
@RequiredArgsConstructor
class FreshForecastCounts {
    private final DayDemand dayDemand;
    private final MealDemandCalculator demandCalculator;
    private final AgeGroupService ageGroupService;

    List<FreshForecastCount> of(Long campusId, LocalDate from, LocalDate to) {
        List<DayDemand.Balanced> balanced = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            dayDemand.of(date, DayBalanceReader.ROUND_EXPECTED).ifPresent(balanced::add);
        }
        return of(campusId, from, balanced);
    }

    List<FreshForecastCount> of(Long campusId, LocalDate from, Collection<DayDemand.Balanced> balanced) {
        Map<Long, Integer> enrolled = demandCalculator.enrolledByAgeGroup(campusId, from);
        Map<Long, Integer> expected = new HashMap<>();
        balanced.forEach(b -> b.draft().counts().stream()
                .filter(c -> c.campusId().equals(campusId))
                .forEach(c -> expected.merge(c.ageGroupId(), c.children(), Math::max)));
        List<FreshForecastCount> counts = new ArrayList<>();
        for (AgeGroupDetailResponse group : ageGroupService.getAgeGroups()) {
            if (!enrolled.containsKey(group.id()) && !expected.containsKey(group.id())) {
                continue;
            }
            int enrolledCount = enrolled.getOrDefault(group.id(), 0);
            int expectedCount = balanced.isEmpty() ? enrolledCount : expected.getOrDefault(group.id(), 0);
            counts.add(FreshForecastCount.of(group.id(), enrolledCount, expectedCount));
        }
        return counts;
    }

    static Map<Long, Integer> expectedByAgeGroup(List<FreshForecastCount> counts) {
        return counts.stream()
                .collect(Collectors.toMap(
                        FreshForecastCount::ageGroupId, FreshForecastCount::expectedCount, Integer::sum));
    }
}
