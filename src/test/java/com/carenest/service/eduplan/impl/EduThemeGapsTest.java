package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** EDU-80 (19/12/2026): gói học kỳ còn MT chưa được xếp ⇒ báo theo từng chủ đề. */
class EduThemeGapsTest {
    private static final EduThemeGoals.GoalRef MT1 = new EduThemeGoals.GoalRef(1L, 1, "MT1");
    private static final EduThemeGoals.GoalRef MT2 = new EduThemeGoals.GoalRef(2L, 2, "MT2");
    private static final EduThemeGoals.GoalRef MT5 = new EduThemeGoals.GoalRef(5L, 5, "MT5");
    private static final Map<Long, String> NAMES = Map.of(10L, "Gia đình", 20L, "Nghề nghiệp", 30L, "Giao thông");
    private static final Map<Long, List<EduThemeGoals.GoalRef>> GOALS =
            Map.of(10L, List.of(MT1, MT2), 20L, List.of(MT5), 30L, List.of());

    @Test
    void sameGoalMustBePlacedInEachTheme() {
        var gaps = EduThemeGaps.of(
                List.of(10L, 20L), NAMES::get, id -> List.of(MT1), id -> id == 10L ? Set.of(1L) : Set.of());

        assertThat(gaps).containsExactly(new EduThemeGaps.Gap(20L, "Nghề nghiệp", List.of(MT1)));
    }

    @Test
    void keepsOnlyThemesWithUnplacedGoalsInThemeOrder() {
        List<EduThemeGaps.Gap> gaps = EduThemeGaps.of(
                List.of(10L, 20L, 30L), NAMES::get, GOALS::get, id -> id == 10L ? Set.of(1L) : Set.of());

        assertThat(gaps).extracting(EduThemeGaps.Gap::themeId).containsExactly(10L, 20L);
        assertThat(EduThemeGaps.count(gaps)).isEqualTo(2);
        assertThat(gaps.get(0).goals()).containsExactly(MT2);
        assertThat(gaps.get(1).goals()).containsExactly(MT5);
    }

    @Test
    void emptyWhenEveryGoalIsPlaced() {
        assertThat(EduThemeGaps.of(List.of(10L, 20L), NAMES::get, GOALS::get, id -> Set.of(1L, 2L, 5L)))
                .isEmpty();
    }

    @Test
    void messageListsThemeThenItsGoals() {
        List<EduThemeGaps.Gap> gaps = EduThemeGaps.of(List.of(10L, 20L), NAMES::get, GOALS::get, id -> Set.of());

        assertThat(EduThemeGaps.message(gaps)).isEqualTo("Chủ đề Gia đình: MT1, MT2; Chủ đề Nghề nghiệp: MT5");
    }
}
