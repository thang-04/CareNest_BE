package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.carenest.dto.eduplan.ApprovedDayLessonResponse;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.ClassroomAccessPolicy;
import com.carenest.service.eduplan.EduLessonQueryService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.TeacherReadAccessService;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ClassTeachingActivityServiceImplTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 9);
    private static final CurrentUser TEACHER =
            new CurrentUser(5L, "kc-5", "teacher.it", "GV", null, Set.of(CareNestRole.TEACHER));

    private final ClassroomAccessPolicy access = mock(ClassroomAccessPolicy.class);
    private final EduLessonQueryService lessons = mock(EduLessonQueryService.class);
    private final ClassroomService classrooms = mock(ClassroomService.class);
    private final TeacherReadAccessService history = mock(TeacherReadAccessService.class);
    private final ClassTeachingActivityServiceImpl service = new ClassTeachingActivityServiceImpl(
            access,
            lessons,
            classrooms,
            history,
            Clock.fixed(Instant.parse("2026-11-11T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh")));

    @Test
    void returnsMondayToFridayWithOnlyReleasedDays() {
        when(classrooms.findClassroomInfo(1L))
                .thenReturn(Optional.of(
                        classroom(1L, SchoolYearStatus.ACTIVE, LocalDate.of(2026, 9, 1), LocalDate.of(2027, 5, 31))));
        when(access.canViewClassroom(TEACHER, 1L)).thenReturn(true);
        var activity = new ApprovedDayLessonResponse.Activity("hoc", "Hoạt động học", "Vẽ", List.of());
        when(lessons.findReleasedDayActivities(1L, MONDAY, MONDAY.plusDays(4)))
                .thenReturn(Map.of(
                        MONDAY.plusDays(1),
                        new ApprovedDayLessonResponse(9L, MONDAY, MONDAY.plusDays(1), "Tuần 1", List.of(activity))));

        var week = service.getWeek(TEACHER, 1L, null);

        assertThat(week.weekStart()).isEqualTo(MONDAY);
        assertThat(week.published()).isTrue();
        assertThat(week.days()).extracting("published").containsExactly(false, true, false, false, false);
        assertThat(week.days().get(1).activities()).containsExactly(activity);
    }

    @Test
    void teacherOfAnotherClassIsRejectedBeforeReadingPlans() {
        when(classrooms.findClassroomInfo(2L))
                .thenReturn(Optional.of(
                        classroom(2L, SchoolYearStatus.CLOSED, LocalDate.of(2025, 9, 1), LocalDate.of(2026, 5, 31))));

        assertThatThrownBy(() -> service.getWeek(TEACHER, 2L, LocalDate.of(2026, 5, 25)))
                .isInstanceOf(GlobalException.class);
        verifyNoInteractions(lessons);
    }

    @Test
    void closedYearShowsOnlyAssignedDaysOfTheWeek() {
        LocalDate start = LocalDate.of(2025, 9, 1);
        LocalDate end = LocalDate.of(2026, 5, 31);
        LocalDate monday = LocalDate.of(2026, 5, 25);
        LocalDate tuesday = monday.plusDays(1);
        LocalDate wednesday = monday.plusDays(2);
        LocalDate thursday = monday.plusDays(3);
        when(classrooms.findClassroomInfo(1L))
                .thenReturn(Optional.of(classroom(1L, SchoolYearStatus.CLOSED, start, end)));
        when(history.latestDay(5L, 1L, start, end)).thenReturn(thursday);
        when(history.covers(5L, 1L, tuesday, tuesday)).thenReturn(true);
        when(history.covers(5L, 1L, thursday, thursday)).thenReturn(true);
        var activity = new ApprovedDayLessonResponse.Activity("hoc", "Hoạt động học", "Vẽ", List.of());
        when(lessons.findReleasedDayActivities(1L, tuesday, thursday))
                .thenReturn(Map.of(
                        tuesday, new ApprovedDayLessonResponse(9L, monday, tuesday, "Tuần", List.of(activity)),
                        wednesday, new ApprovedDayLessonResponse(9L, monday, wednesday, "Tuần", List.of(activity)),
                        thursday, new ApprovedDayLessonResponse(9L, monday, thursday, "Tuần", List.of(activity))));

        var week = service.getWeek(TEACHER, 1L, monday);

        assertThat(week.days()).extracting("published").containsExactly(false, true, false, true, false);
        assertThat(week.days().get(2).activities()).isEmpty();
    }

    private static ClassroomInfoResponse classroom(Long id, SchoolYearStatus status, LocalDate start, LocalDate end) {
        return new ClassroomInfoResponse(id, "Lớp thử", 1L, 1L, status, start, end, 1L, List.of(), 25, null);
    }
}
