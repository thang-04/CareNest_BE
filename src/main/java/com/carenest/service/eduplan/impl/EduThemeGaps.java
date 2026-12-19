package com.carenest.service.eduplan.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * EDU-80 (Tiền 19/12/2026): gói học kỳ chỉ gửi duyệt khi mọi MT của từng chủ đề trong kỳ đã được xếp vào ít nhất một ngày.
 * Gom MT chưa được xếp theo chủ đề để báo "chủ đề nào còn MT nào".
 */
final class EduThemeGaps {
    record Gap(Long themeId, String themeName, List<EduThemeGoals.GoalRef> goals) {}

    private EduThemeGaps() {}

    /** Chỉ giữ chủ đề còn MT chưa được xếp, theo thứ tự chủ đề của kỳ. */
    static List<Gap> of(
            List<Long> themeIds,
            Function<Long, String> nameOf,
            Function<Long, List<EduThemeGoals.GoalRef>> goalsOf,
            Function<Long, Set<Long>> placedOf) {
        List<Gap> gaps = new ArrayList<>();
        for (Long themeId : themeIds) {
            Set<Long> placed = placedOf.apply(themeId);
            List<EduThemeGoals.GoalRef> missing = goalsOf.apply(themeId).stream()
                    .filter(g -> !placed.contains(g.goalId()))
                    .toList();
            if (!missing.isEmpty()) gaps.add(new Gap(themeId, nameOf.apply(themeId), missing));
        }
        return gaps;
    }

    static int count(List<Gap> gaps) {
        return gaps.stream().mapToInt(gap -> gap.goals().size()).sum();
    }

    /** Nội dung thông báo: "Chủ đề Gia đình: MT1, MT2; Chủ đề Nghề nghiệp: MT5". */
    static String message(List<Gap> gaps) {
        return gaps.stream()
                .map(g -> "Chủ đề " + g.themeName() + ": "
                        + g.goals().stream().map(EduThemeGoals.GoalRef::label).collect(Collectors.joining(", ")))
                .collect(Collectors.joining("; "));
    }
}
