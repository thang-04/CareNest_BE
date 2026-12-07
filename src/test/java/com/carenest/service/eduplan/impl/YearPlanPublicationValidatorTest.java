package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.carenest.dto.organization.SchoolYearDetailResponse;
import com.carenest.entity.eduplan.EduContentThemeTick;
import com.carenest.entity.eduplan.EduGoalContent;
import com.carenest.entity.eduplan.EduGoalRow;
import com.carenest.entity.eduplan.EduPlan;
import com.carenest.entity.eduplan.EduPlanBranchTemplate;
import com.carenest.entity.eduplan.EduTheme;
import com.carenest.exception.GlobalException;
import com.carenest.repository.eduplan.EduBreakRepository;
import com.carenest.repository.eduplan.EduContentThemeTickRepository;
import com.carenest.repository.eduplan.EduGoalContentRepository;
import com.carenest.repository.eduplan.EduPlanBranchTemplateRepository;
import com.carenest.repository.eduplan.EduPlanExpectedResultRepository;
import com.carenest.repository.eduplan.EduPlanGoalRepository;
import com.carenest.repository.eduplan.EduPlanSubDomainRepository;
import com.carenest.repository.eduplan.EduThemeRepository;
import com.carenest.service.organization.SchoolStructureService;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.utils.enums.EduGoalRowKind;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class YearPlanPublicationValidatorTest {
    @Test
    void oneDayBreakCannotShareAnEndpointWithAnotherBreak() {
        var start = LocalDate.of(2026, 12, 7);
        var end = start.plusDays(2);
        var breakRange = new EduTeachingCalendar.BreakRange(start, end);
        var overlappingDay = new EduTeachingCalendar.BreakRange(end, null);
        var nextDay = new EduTeachingCalendar.BreakRange(end.plusDays(1), null);

        YearPlanPublicationValidator.requireNonOverlappingBreaks(List.of(nextDay, breakRange));
        assertThatThrownBy(() ->
                        YearPlanPublicationValidator.requireNonOverlappingBreaks(List.of(overlappingDay, breakRange)))
                .isInstanceOf(GlobalException.class);
    }

    @Test
    void annualGoalsNeedContentAndAtLeastOneExpectedResultChain() {
        var group = mock(EduGoalRow.class);
        var first = mock(EduGoalRow.class);
        var second = mock(EduGoalRow.class);
        when(group.getKind()).thenReturn(EduGoalRowKind.GROUP);
        when(group.getId()).thenReturn(1L);
        when(group.getText()).thenReturn("Kết quả");
        when(first.getKind()).thenReturn(EduGoalRowKind.GOAL);
        when(first.getId()).thenReturn(2L);
        when(first.getText()).thenReturn("Mục tiêu 1");
        when(first.getGoalNo()).thenReturn((short) 1);
        when(first.getExpectedResultId()).thenReturn(1L);
        when(second.getKind()).thenReturn(EduGoalRowKind.GOAL);
        when(second.getId()).thenReturn(3L);
        when(second.getText()).thenReturn("Mục tiêu 2");
        var content = EduGoalContent.create();
        content.place(2L, (short) 0, "Nội dung");
        assertThatThrownBy(() -> YearPlanPublicationValidator.requireAnnualContents(
                        List.of(group, first, second), List.of(content)))
                .isInstanceOf(GlobalException.class)
                .satisfies(ex -> assertThat(((GlobalException) ex)
                                .getFieldErrors()
                                .getFirst()
                                .message())
                        .contains("Mục tiêu 2"));
        var another = EduGoalContent.create();
        another.place(3L, (short) 0, "Nội dung khác");
        YearPlanPublicationValidator.requireAnnualContents(List.of(group, first, second), List.of(content, another));
        assertThatThrownBy(() -> YearPlanPublicationValidator.requireAnnualContents(
                        List.of(first, second), List.of(content, another)))
                .isInstanceOf(GlobalException.class);
    }

    @Test
    void annualPlanCannotSendAfterDeletingTheLastGoalOfOneGroup() {
        var complete = mock(EduGoalRow.class);
        when(complete.getKind()).thenReturn(EduGoalRowKind.GROUP);
        when(complete.getId()).thenReturn(1L);
        when(complete.getText()).thenReturn("Nhóm đã đủ");
        var empty = mock(EduGoalRow.class);
        when(empty.getKind()).thenReturn(EduGoalRowKind.GROUP);
        when(empty.getId()).thenReturn(2L);
        when(empty.getText()).thenReturn("Nhóm bị xóa mục tiêu");
        var goal = mock(EduGoalRow.class);
        when(goal.getKind()).thenReturn(EduGoalRowKind.GOAL);
        when(goal.getExpectedResultId()).thenReturn(1L);
        when(goal.getText()).thenReturn("Mục tiêu ở nhóm khác");

        assertThatThrownBy(() ->
                        YearPlanPublicationValidator.requireGoalsForExpectedResults(List.of(complete, goal, empty)))
                .isInstanceOfSatisfying(
                        GlobalException.class,
                        error -> assertThat(error.getFieldErrors())
                                .singleElement()
                                .satisfies(field -> {
                                    assertThat(field.field()).isEqualTo("group.2");
                                    assertThat(field.message()).contains("Nhóm bị xóa mục tiêu");
                                }));
        YearPlanPublicationValidator.requireGoalsForExpectedResults(List.of(complete, goal));
    }

    @Test
    void teamPlanRequiresNonBlankContentInEveryTheme() {
        var first = mock(EduTheme.class);
        when(first.getId()).thenReturn(101L);
        var second = mock(EduTheme.class);
        when(second.getId()).thenReturn(102L);
        when(second.getName()).thenReturn("Chủ đề chưa được tích");
        var content = mock(EduGoalContent.class);
        when(content.getId()).thenReturn(11L);
        when(content.getText()).thenReturn("Nội dung");
        var blank = mock(EduGoalContent.class);
        when(blank.getId()).thenReturn(12L);
        when(blank.getText()).thenReturn(" ");

        assertThatThrownBy(() -> YearPlanPublicationValidator.requireContentsForThemes(
                        List.of(first, second),
                        List.of(content, blank),
                        List.of(EduContentThemeTick.of(11L, 101L), EduContentThemeTick.of(12L, 102L))))
                .isInstanceOfSatisfying(
                        GlobalException.class,
                        error -> assertThat(error.getFieldErrors())
                                .singleElement()
                                .satisfies(field -> {
                                    assertThat(field.field()).isEqualTo("theme.102");
                                    assertThat(field.message()).contains("Chủ đề chưa được tích");
                                }));
        YearPlanPublicationValidator.requireContentsForThemes(
                List.of(first, second),
                List.of(content),
                List.of(EduContentThemeTick.of(11L, 101L), EduContentThemeTick.of(11L, 102L)));
    }

    @Test
    void teamPlanRequiresEveryGoalToHaveATickedContent() {
        // EDU-69 (Tiền 06/12/2026): MT 1 có một nội dung tích, một nội dung chưa tích ⇒ đạt; MT 2 chỉ có nội dung trống
        // được tích ⇒ chặn
        var goal1 = mock(EduGoalRow.class);
        when(goal1.getId()).thenReturn(1L);
        when(goal1.getKind()).thenReturn(EduGoalRowKind.GOAL);
        var goal2 = mock(EduGoalRow.class);
        when(goal2.getId()).thenReturn(2L);
        when(goal2.getKind()).thenReturn(EduGoalRowKind.GOAL);
        when(goal2.getText()).thenReturn("Trẻ biết hát");
        var ticked = content(11L, 1L, "Bật xa");
        var unticked = content(12L, 1L, "Chạy");
        var blankTicked = content(21L, 2L, " ");

        assertThatThrownBy(() -> YearPlanPublicationValidator.requireTickedContentForGoals(
                        List.of(goal1, goal2),
                        List.of(ticked, unticked, blankTicked),
                        List.of(EduContentThemeTick.of(11L, 101L), EduContentThemeTick.of(21L, 101L))))
                .isInstanceOfSatisfying(
                        GlobalException.class,
                        error -> assertThat(error.getFieldErrors())
                                .singleElement()
                                .satisfies(field -> {
                                    assertThat(field.field()).isEqualTo("goal.2");
                                    assertThat(field.message()).contains("Trẻ biết hát");
                                }));
        YearPlanPublicationValidator.requireTickedContentForGoals(
                List.of(goal1), List.of(ticked, unticked), List.of(EduContentThemeTick.of(11L, 101L)));
    }

    private static EduGoalContent content(Long id, Long goalId, String text) {
        var content = mock(EduGoalContent.class);
        when(content.getId()).thenReturn(id);
        when(content.getGoalRowId()).thenReturn(goalId);
        when(content.getText()).thenReturn(text);
        return content;
    }

    @Test
    void submissionChecksFixedThemeWeekLimit() {
        var themes = mock(EduThemeRepository.class);
        var breaks = mock(EduBreakRepository.class);
        var templates = mock(EduPlanBranchTemplateRepository.class);
        var validator = new YearPlanPublicationValidator(
                mock(SchoolStructureService.class),
                breaks,
                themes,
                mock(EduPlanSubDomainRepository.class),
                mock(EduPlanExpectedResultRepository.class),
                mock(EduPlanGoalRepository.class),
                mock(EduGoalContentRepository.class),
                mock(EduContentThemeTickRepository.class),
                templates,
                mock(SchoolYearService.class));
        var plan = mock(EduPlan.class);
        var theme = mock(EduTheme.class);
        when(plan.getId()).thenReturn(42L);
        when(theme.getName()).thenReturn("Chủ đề A");
        when(theme.getStartDate()).thenReturn(LocalDate.of(2026, 9, 7));
        when(theme.getEndDate()).thenReturn(LocalDate.of(2026, 10, 9));
        when(themes.findAllByYearPlanIdOrderBySortOrderAsc(42L)).thenReturn(List.of(theme));
        assertThatThrownBy(() -> validator.validateSubmissionSchedule(plan))
                .isInstanceOf(GlobalException.class)
                .hasMessageContaining("Chủ đề A");
    }

    @Test
    void branchMustFitItsParentTheme() {
        var themes = mock(EduThemeRepository.class);
        var templates = mock(EduPlanBranchTemplateRepository.class);
        var validator = new YearPlanPublicationValidator(
                mock(SchoolStructureService.class),
                mock(EduBreakRepository.class),
                themes,
                mock(EduPlanSubDomainRepository.class),
                mock(EduPlanExpectedResultRepository.class),
                mock(EduPlanGoalRepository.class),
                mock(EduGoalContentRepository.class),
                mock(EduContentThemeTickRepository.class),
                templates,
                mock(SchoolYearService.class));
        var plan = mock(EduPlan.class);
        var theme = mock(EduTheme.class);
        var branch = mock(EduPlanBranchTemplate.class);
        when(plan.getId()).thenReturn(42L);
        when(theme.getId()).thenReturn(7L);
        when(theme.getStartDate()).thenReturn(LocalDate.of(2026, 9, 7));
        when(theme.getEndDate()).thenReturn(LocalDate.of(2026, 9, 18));
        when(branch.getThemeId()).thenReturn(7L);
        when(branch.getName()).thenReturn("Nhánh");
        when(branch.getStartDate()).thenReturn(LocalDate.of(2026, 9, 14));
        when(branch.getEndDate()).thenReturn(LocalDate.of(2026, 9, 25));
        when(themes.findAllByYearPlanIdOrderBySortOrderAsc(42L)).thenReturn(List.of(theme));
        when(templates.findAllByYearPlanIdOrderBySortOrderAsc(42L)).thenReturn(List.of(branch));
        assertThatThrownBy(() -> validator.validateSubmissionSchedule(plan))
                .isInstanceOf(GlobalException.class)
                .hasMessageContaining("ngoài chủ đề");
    }

    @Test
    void annualSubmissionRequiresAtLeastNineThemes() {
        assertThatThrownBy(() -> YearPlanPublicationValidator.requireMinimumThemes(8))
                .isInstanceOf(GlobalException.class)
                .hasMessageContaining("Chưa đạt số lượng chủ đề cho phép");
        YearPlanPublicationValidator.requireMinimumThemes(9);
    }

    private YearPlanPublicationValidator validator(EduPlanBranchTemplateRepository templates) {
        return new YearPlanPublicationValidator(
                mock(SchoolStructureService.class),
                mock(EduBreakRepository.class),
                mock(EduThemeRepository.class),
                mock(EduPlanSubDomainRepository.class),
                mock(EduPlanExpectedResultRepository.class),
                mock(EduPlanGoalRepository.class),
                mock(EduGoalContentRepository.class),
                mock(EduContentThemeTickRepository.class),
                templates,
                mock(SchoolYearService.class));
    }

    @Test
    void declaredBranchWithoutEndDateCannotBeSubmitted() {
        var templates = mock(EduPlanBranchTemplateRepository.class);
        var branch = mock(EduPlanBranchTemplate.class);
        when(branch.getName()).thenReturn("Nhánh một");
        when(branch.getStartDate()).thenReturn(LocalDate.of(2026, 9, 7));
        when(templates.findAllByYearPlanIdOrderBySortOrderAsc(42L)).thenReturn(List.of(branch));
        assertThatThrownBy(() -> validator(templates).validateBranchDates(42L))
                .isInstanceOf(GlobalException.class)
                .hasMessageContaining("Nhánh một");
    }

    @Test
    void optionalBranchCanBeAbsentAndCompleteBranchCanBeSubmitted() {
        var templates = mock(EduPlanBranchTemplateRepository.class);
        var branch = mock(EduPlanBranchTemplate.class);
        when(branch.getStartDate()).thenReturn(LocalDate.of(2026, 9, 7));
        when(branch.getEndDate()).thenReturn(LocalDate.of(2026, 9, 11));
        when(templates.findAllByYearPlanIdOrderBySortOrderAsc(1L)).thenReturn(List.of());
        when(templates.findAllByYearPlanIdOrderBySortOrderAsc(2L)).thenReturn(List.of(branch));
        assertThat(validator(templates).validateBranchDates(1L)).isEmpty();
        assertThat(validator(templates).validateBranchDates(2L)).containsExactly(branch);
    }

    @Test
    void themeScheduleGapThrowsException() {
        var t1 = mock(EduTheme.class);
        when(t1.getStartDate()).thenReturn(LocalDate.of(2026, 9, 7));
        when(t1.getEndDate()).thenReturn(LocalDate.of(2026, 9, 18));
        var t2 = mock(EduTheme.class);
        when(t2.getStartDate()).thenReturn(LocalDate.of(2026, 9, 28));
        when(t2.getEndDate()).thenReturn(LocalDate.of(2026, 10, 9));

        assertThatThrownBy(() -> EduYearPlanServiceImpl.requireNoThemeGaps(List.of(t1, t2), List.of()))
                .isInstanceOf(GlobalException.class)
                .hasMessageContaining("Bị trống ngày chưa tạo chủ đề")
                .hasMessageContaining("21/09/2026");
    }

    private static EduTheme dated(String start, String end) {
        var theme = mock(EduTheme.class);
        when(theme.getStartDate()).thenReturn(LocalDate.parse(start));
        when(theme.getEndDate()).thenReturn(LocalDate.parse(end));
        return theme;
    }

    private static SchoolYearDetailResponse semesters(String s1Start, String s1End, String s2Start, String s2End) {
        var year = mock(SchoolYearDetailResponse.class);
        when(year.semester1Start()).thenReturn(LocalDate.parse(s1Start));
        when(year.semester1End()).thenReturn(LocalDate.parse(s1End));
        when(year.semester2Start()).thenReturn(LocalDate.parse(s2Start));
        when(year.semester2End()).thenReturn(LocalDate.parse(s2End));
        return year;
    }

    @Test
    void themesMustStartAtSemesterOneStart() {
        var year = semesters("2026-09-07", "2027-01-15", "2027-01-18", "2027-05-28");
        assertThatThrownBy(() -> EduYearPlanServiceImpl.requireNoThemeGaps(
                        List.of(dated("2026-09-14", "2027-05-28")), List.of(), year))
                .isInstanceOf(GlobalException.class)
                .hasMessageContaining("từ 07/09/2026 đến 11/09/2026");
    }

    @Test
    void themesMustReachSemesterTwoEnd() {
        var year = semesters("2026-09-07", "2027-01-15", "2027-01-18", "2027-05-28");
        assertThatThrownBy(() -> EduYearPlanServiceImpl.requireNoThemeGaps(
                        List.of(dated("2026-09-07", "2027-05-21")), List.of(), year))
                .isInstanceOf(GlobalException.class)
                .hasMessageContaining("từ 24/05/2027 đến 28/05/2027");
    }

    @Test
    void daysBetweenSemestersAndUnconfiguredYearAreNotGaps() {
        var year = semesters("2026-09-07", "2027-01-15", "2027-01-25", "2027-05-28");
        EduYearPlanServiceImpl.requireNoThemeGaps(
                List.of(dated("2026-09-07", "2027-01-15"), dated("2027-01-25", "2027-05-28")), List.of(), year);
        // năm chưa cấu hình học kỳ: giữ cách dò cũ, một chủ đề thì không có khoảng trống
        EduYearPlanServiceImpl.requireNoThemeGaps(List.of(dated("2026-09-14", "2027-05-21")), List.of(), null);
    }
}
