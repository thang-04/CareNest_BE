package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.carenest.dto.eduplan.ApprovedDayLessonResponse.Goal;
import com.carenest.dto.eduplan.DayActivity;
import com.carenest.dto.eduplan.EduConfigResponse;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduClassDocRelease;
import com.carenest.entity.eduplan.EduPlanGoal;
import com.carenest.repository.eduplan.EduClassDocReleaseRepository;
import com.carenest.repository.eduplan.EduClassDocRepository;
import com.carenest.repository.eduplan.EduPlanGoalRepository;
import com.carenest.service.eduplan.EduConfigService;
import com.carenest.utils.enums.EduClassDocStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class EduLessonQueryServiceImplTest {
    private final EduClassDocRepository docs = mock(EduClassDocRepository.class);
    private final EduClassDocReleaseRepository releases = mock(EduClassDocReleaseRepository.class);
    private final EduPlanGoalRepository goals = mock(EduPlanGoalRepository.class);
    private final EduConfigService config = mock(EduConfigService.class);
    private final EduLessonQueryServiceImpl service =
            new EduLessonQueryServiceImpl(docs, releases, goals, config, mock(EduThemeGoals.class), new ObjectMapper());

    @Test
    void observationsKeepOldApprovedLessonUntilReplacementLessonIsApproved() {
        LocalDate monday = LocalDate.of(2026, 11, 9);
        EduClassDoc old = week(100L, EduClassDocStatus.APPROVED, monday);
        EduClassDoc update = mock(EduClassDoc.class);
        when(update.getKind()).thenReturn(EduClassDoc.WEEK);
        when(update.getStatus()).thenReturn(EduClassDocStatus.REVIEW);
        when(update.getWeekStart()).thenReturn(monday);
        when(update.getId()).thenReturn(200L);
        when(update.getContent()).thenReturn("{}");
        EduClassDoc releasedDay = day(EduClassDocStatus.APPROVED, "[]", monday);
        when(docs.findAllByClassroomIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(old, update, releasedDay));
        when(config.getEduConfig())
                .thenReturn(new EduConfigResponse(List.of(), List.of(), List.of(), null, List.of(), null));
        when(goals.findAllById(Set.of())).thenReturn(List.of());

        assertThat(service.findApprovedDayLessons(1L, monday, monday)
                        .get(monday)
                        .classDocId())
                .isEqualTo(100L);
        when(update.getStatus()).thenReturn(EduClassDocStatus.APPROVED);
        assertThat(service.findApprovedDayLessons(1L, monday, monday)
                        .get(monday)
                        .classDocId())
                .isEqualTo(200L);
    }

    @Test
    void lessonNeedsReleasedDayPlanOfTheWeek() {
        // Spec 003 FR-008: kế hoạch tuần ban hành trong kế hoạch giáo dục chủ đề nhưng giáo án ngày chưa duyệt ⇒ chưa
        // chấm
        LocalDate monday = LocalDate.of(2026, 11, 9);
        when(config.getEduConfig())
                .thenReturn(new EduConfigResponse(List.of(), List.of(), List.of(), null, List.of(), null));
        when(goals.findAllById(Set.of())).thenReturn(List.of());
        EduClassDoc approvedWeek = week(100L, EduClassDocStatus.APPROVED, monday);
        EduClassDoc draftDay = day(EduClassDocStatus.DRAFT, "[]", monday);
        when(docs.findAllByClassroomIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(approvedWeek, draftDay));
        assertThat(service.findApprovedDayLessons(1L, monday, monday)).isEmpty();
        // Hồ sơ đã ban hành rồi mở lại sửa phần tương lai: ngày đã dạy vẫn chấm được
        EduClassDoc reopenedDay = day(EduClassDocStatus.DRAFT, "[{\"action\":\"revise_future\"}]", monday);
        when(docs.findAllByClassroomIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(approvedWeek, reopenedDay));
        assertThat(service.findApprovedDayLessons(1L, monday, monday)).containsKey(monday);
    }

    private static EduClassDoc day(EduClassDocStatus status, String history, LocalDate monday) {
        EduClassDoc doc = mock(EduClassDoc.class);
        when(doc.getKind()).thenReturn(EduClassDoc.DAY);
        when(doc.getStatus()).thenReturn(status);
        when(doc.getHistory()).thenReturn(history);
        when(doc.getWeekStart()).thenReturn(monday);
        return doc;
    }

    @Test
    void teachingActivitiesKeepTypedActivityWithoutGoalsAndSkipDraftDay() {
        LocalDate monday = LocalDate.of(2026, 11, 9);
        when(config.getEduConfig())
                .thenReturn(new EduConfigResponse(
                        List.of(),
                        List.of(),
                        List.of(),
                        null,
                        List.of(new EduConfigResponse.WeekRow("hoc", "Hoạt động học", false, false, null)),
                        null));
        when(goals.findAllById(Set.of())).thenReturn(List.of());
        EduClassDoc week = doc(EduClassDoc.WEEK, 5L, monday, "{'grid':{'hoc':{'days':['Vẽ ngôi nhà']}}}");
        EduClassDoc releasedDay = day(EduClassDocStatus.APPROVED, "[]", monday);
        when(releasedDay.getYearPlanId()).thenReturn(9L);
        when(docs.findAllByClassroomIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(week, releasedDay));

        assertThat(service.findReleasedDayActivities(1L, monday, monday)
                        .get(monday)
                        .activities())
                .extracting("label", "topic")
                .containsExactly(org.assertj.core.api.Assertions.tuple("Hoạt động học", "Vẽ ngôi nhà"));
        // Đánh giá trẻ vẫn chỉ nhận hoạt động có mục tiêu
        assertThat(service.findApprovedDayLessons(1L, monday, monday)
                        .get(monday)
                        .activities())
                .isEmpty();

        EduClassDoc draftDay = day(EduClassDocStatus.DRAFT, "[]", monday);
        when(draftDay.getYearPlanId()).thenReturn(9L);
        when(docs.findAllByClassroomIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(week, draftDay));
        assertThat(service.findReleasedDayActivities(1L, monday, monday)).isEmpty();
    }

    @Test
    void goalIdsKeepLineageMappingAcrossTeamUpdates() {
        EduPlanGoal goal = mock(EduPlanGoal.class);
        when(goal.getId()).thenReturn(300L);
        when(goal.lineage()).thenReturn(30L);
        when(goals.findAllById(List.of(300L))).thenReturn(List.of(goal));

        assertThat(service.findGoalLineages(List.of(300L))).containsEntry(300L, 30L);
        assertThat(service.findGoalLineages(List.of())).isEmpty();
    }

    private static EduClassDoc week(Long id, EduClassDocStatus status, LocalDate monday) {
        EduClassDoc doc = mock(EduClassDoc.class);
        when(doc.getKind()).thenReturn(EduClassDoc.WEEK);
        when(doc.getStatus()).thenReturn(status);
        when(doc.getWeekStart()).thenReturn(monday);
        when(doc.getId()).thenReturn(id);
        when(doc.getContent()).thenReturn("{}");
        return doc;
    }

    private static EduClassDoc doc(String kind, Long themeId, LocalDate monday, String content) {
        EduClassDoc doc = mock(EduClassDoc.class);
        when(doc.getKind()).thenReturn(kind);
        when(doc.getStatus()).thenReturn(EduClassDocStatus.APPROVED);
        when(doc.getWeekStart()).thenReturn(monday);
        when(doc.getYearPlanId()).thenReturn(9L);
        when(doc.getThemeId()).thenReturn(themeId);
        when(doc.getId()).thenReturn(100L);
        when(doc.getContent()).thenReturn(content.replace('\'', '"'));
        return doc;
    }

    private static EduPlanGoal goal(long id, int no) {
        EduPlanGoal g = mock(EduPlanGoal.class);
        when(g.getId()).thenReturn(id);
        when(g.getGoalNo()).thenReturn((short) no);
        when(g.getText()).thenReturn("MT " + no);
        return g;
    }

    private List<Long> goalsOn(LocalDate date) {
        return service.findApprovedDayLessons(1L, date, date).get(date).activities().stream()
                .flatMap(a -> a.goals().stream())
                .map(Goal::id)
                .toList();
    }

    @Test
    void legacyPicksKeepSameGoalsBeforeAndAfterCardNormalization() {
        // SC-002: tuần cũ trỏ "goalId#0"; kế hoạch chủ đề cũ (ô chữ) hay đã lưu thành thẻ đều ra cùng MT
        LocalDate monday = LocalDate.of(2026, 11, 9);
        when(config.getEduConfig())
                .thenReturn(new EduConfigResponse(
                        List.of(),
                        List.of(),
                        List.of(),
                        null,
                        List.of(new EduConfigResponse.WeekRow("hoc", "Hoạt động học", false, false, null)),
                        null));
        List<EduPlanGoal> found = List.of(goal(7, 3));
        when(goals.findAllById(Set.of(7L))).thenReturn(found);
        EduClassDoc week = doc(
                EduClassDoc.WEEK,
                5L,
                monday,
                "{'picks':{'hoc.0':[{'id':'7#0','goalId':'7','goalNo':3,'text':'HĐ học: Đi bước lùi'}]}}");
        EduClassDoc day = doc(EduClassDoc.DAY, 5L, monday, "{}");
        EduClassDoc legacyTheme =
                doc(EduClassDoc.THEME, 5L, null, "{'rows':{'7':{'activities':'HĐ học: Đi bước lùi'}}}");
        when(docs.findAllByClassroomIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(week, day, legacyTheme));
        List<Long> before = goalsOn(monday);
        EduClassDoc cardTheme = doc(
                EduClassDoc.THEME,
                5L,
                null,
                "{'activities':[{'id':'7#0','slot':'hoc','name':'HĐ học: Đi bước lùi','goalIds':['7'],'legacy':true}]}");
        when(docs.findAllByClassroomIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(week, day, cardTheme));
        assertThat(goalsOn(monday)).isEqualTo(before).containsExactly(7L);
    }

    @Test
    void releasedDossierWeekAndMultiGoalCardDriveAssessment() {
        // FR-026, FR-029: thẻ gắn 2 MT; giáo án ngày đã ban hành có bản tuần theo kế hoạch giáo dục ngày ⇒ dùng bản đó
        LocalDate monday = LocalDate.of(2026, 11, 9);
        when(config.getEduConfig())
                .thenReturn(new EduConfigResponse(
                        List.of(),
                        List.of(),
                        List.of(),
                        null,
                        List.of(new EduConfigResponse.WeekRow("hoc", "Hoạt động học", false, false, null)),
                        null));
        List<EduPlanGoal> found = List.of(goal(7, 3), goal(8, 4));
        when(goals.findAllById(Set.of(7L, 8L))).thenReturn(found);
        EduClassDoc theme = doc(
                EduClassDoc.THEME,
                5L,
                null,
                "{'activities':[{'id':'c-1','slot':'hoc','name':'Bật xa','goalIds':['7','8']}]}");
        EduClassDoc week = doc(EduClassDoc.WEEK, 5L, monday, "{'picks':{}}");
        EduClassDoc day = doc(
                EduClassDoc.DAY,
                5L,
                monday,
                "{'week':{'picks':{'hoc.0':[{'cardId':'c-1','goalIds':['7'],'text':'Bật xa'},{'text':'gõ tay'}]}}}");
        when(docs.findAllByClassroomIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(theme, week, day));
        assertThat(goalsOn(monday)).containsExactly(7L, 8L);
    }

    @Test
    void reopenedDossierUsesLastReleasedContentNotDraftEdits() {
        // EDU-19 + EDU-64: hồ sơ đã ban hành mở lại điều chỉnh ⇒ đánh giá theo bản ban hành, không theo bản Nháp đang
        // sửa
        LocalDate monday = LocalDate.of(2026, 11, 9);
        when(config.getEduConfig())
                .thenReturn(new EduConfigResponse(
                        List.of(),
                        List.of(),
                        List.of(),
                        null,
                        List.of(new EduConfigResponse.WeekRow("hoc", "Hoạt động học", false, false, null)),
                        null));
        List<EduPlanGoal> found = List.of(goal(7, 3));
        when(goals.findAllById(Set.of(7L))).thenReturn(found);
        EduClassDoc theme = doc(
                EduClassDoc.THEME,
                5L,
                null,
                "{'activities':[{'id':'c-1','slot':'hoc','name':'Bật xa','goalIds':['7']},"
                        + "{'id':'c-2','slot':'hoc','name':'Ném xa','goalIds':['8']}]}");
        EduClassDoc week = doc(EduClassDoc.WEEK, 5L, monday, "{'picks':{}}");
        EduClassDoc draftDay =
                doc(EduClassDoc.DAY, 5L, monday, "{'week':{'picks':{'hoc.0':[{'cardId':'c-2','text':'Ném xa'}]}}}");
        when(draftDay.getStatus()).thenReturn(EduClassDocStatus.DRAFT);
        when(draftDay.getHistory()).thenReturn("[{\"action\":\"revise_future\"}]");
        when(draftDay.getDocKey()).thenReturn("dp_1_5");
        EduClassDoc dossier = mock(EduClassDoc.class);
        when(dossier.getKind()).thenReturn(EduClassDoc.DOSSIER);
        when(dossier.getStatus()).thenReturn(EduClassDocStatus.DRAFT);
        when(dossier.getId()).thenReturn(50L);
        EduClassDocRelease release = mock(EduClassDocRelease.class);
        when(release.getPrintSnapshot())
                .thenReturn("{\"members\":[{\"kind\":\"day\",\"docKey\":\"dp_1_5\",\"content\":"
                        + "{\"week\":{\"picks\":{\"hoc.0\":[{\"cardId\":\"c-1\",\"text\":\"Bật xa\"}]}}}}]}");
        when(releases.findAllByClassDocIdInOrderByReleasedAtAscIdAsc(List.of(50L)))
                .thenReturn(List.of(release));
        when(docs.findAllByClassroomIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(theme, week, draftDay, dossier));
        assertThat(goalsOn(monday)).containsExactly(7L);
    }

    @Test
    void dayActivitiesListEveryRowWithContentIncludingRowsWithoutGoals() {
        // EDU-37: phụ huynh thấy tên mọi hoạt động trong ngày của giáo án đã ban hành, cả dòng gõ tay không MT
        LocalDate monday = LocalDate.of(2026, 11, 9);
        when(config.getEduConfig())
                .thenReturn(new EduConfigResponse(
                        List.of(),
                        List.of(),
                        List.of(),
                        null,
                        List.of(
                                new EduConfigResponse.WeekRow("don", "Đón trẻ", false, false, null),
                                new EduConfigResponse.WeekRow("hoc", "Hoạt động học", false, false, null),
                                new EduConfigResponse.WeekRow("choi", "Chơi ngoài trời", false, false, null)),
                        null));
        EduClassDoc theme = doc(
                EduClassDoc.THEME,
                5L,
                null,
                "{'activities':[{'id':'c-1','slot':'hoc','name':'Bật xa','goalIds':['7']}]}");
        EduClassDoc week = doc(EduClassDoc.WEEK, 5L, monday, "{'picks':{}}");
        EduClassDoc day = doc(
                EduClassDoc.DAY,
                5L,
                monday,
                "{'week':{'picks':{'hoc.0':[{'cardId':'c-1','text':'Bật xa'}],"
                        + "'don.0':[{'text':'Trò chuyện buổi sáng'}]},"
                        + "'grid':{'choi':{'days':['Quan sát cây']}}}}");
        when(docs.findAllByClassroomIdInOrderByIdAsc(List.of(1L))).thenReturn(List.of(theme, week, day));

        assertThat(service.findDayActivities(1L, monday))
                .extracting(DayActivity::label, DayActivity::items)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Đón trẻ", List.of("Trò chuyện buổi sáng")),
                        org.assertj.core.groups.Tuple.tuple("Hoạt động học", List.of("Bật xa")),
                        org.assertj.core.groups.Tuple.tuple("Chơi ngoài trời", List.of("Quan sát cây")));
        // Ngày không có giáo án đã ban hành ⇒ rỗng
        assertThat(service.findDayActivities(1L, monday.plusDays(7))).isEmpty();
    }
}
