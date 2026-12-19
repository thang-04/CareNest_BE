package com.carenest.service.observation.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.carenest.dto.eduplan.ApprovedDayLessonResponse;
import com.carenest.dto.observation.TicketDtos.IssueTicketsRequest;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.service.eduplan.EduLessonQueryService;
import com.carenest.service.organization.AttendanceCutoffService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.Permission;
import com.carenest.utils.enums.SchoolYearStatus;
import com.carenest.utils.enums.TicketType;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BehaviourTicketRulesTest {

    @Test
    @DisplayName("OBS-10 (Cần chốt 11/11/2026): phiếu tuần chỉ cần 3 cờ, không còn điều kiện có mặt 4 ngày")
    void weeklyTicketNeedsOnlyThreeFlags() {
        assertThat(BehaviourTicketServiceImpl.eligible(TicketType.WEEKLY, 3, 3, null))
                .isTrue();
        assertThat(BehaviourTicketServiceImpl.eligible(TicketType.WEEKLY, 5, 2, null))
                .isFalse();
    }

    @Test
    @DisplayName("OBS-10: phiếu tháng cần ít nhất 3 phiếu tuần")
    void monthlyTicketNeedsThreeWeeklyTickets() {
        assertThat(BehaviourTicketServiceImpl.eligible(TicketType.MONTHLY, null, null, 3))
                .isTrue();
        assertThat(BehaviourTicketServiceImpl.eligible(TicketType.MONTHLY, null, null, 2))
                .isFalse();
    }

    private static Predicate<LocalDate> schoolDays(LocalDate... holidays) {
        Set<LocalDate> off = Set.of(holidays);
        return d -> d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY && !off.contains(d);
    }

    @Test
    @DisplayName("OBS-10 (Cần chốt 18/11/2026): phiếu tuần phát từ thứ Sáu; thứ Sáu nghỉ thì ngày học cuối của tuần")
    void weeklyTicketOpensOnFriday() {
        LocalDate monday = LocalDate.of(2027, 1, 11);
        LocalDate friday = monday.plusDays(4);
        assertThat(BehaviourTicketServiceImpl.lastTeachingDay(monday, friday, Set.of(), schoolDays()))
                .contains(friday);
        assertThat(BehaviourTicketServiceImpl.lastTeachingDay(monday, friday, Set.of(), schoolDays(friday)))
                .contains(friday.minusDays(1));
    }

    @Test
    void weeklyBoardAndIssueWaitForAfternoonOfLastPlannedSchoolDay() {
        LocalDate monday = LocalDate.of(2027, 1, 11);
        LocalDate thursday = monday.plusDays(3);
        LocalDate friday = monday.plusDays(4);
        LocalTime afternoon = LocalTime.of(14, 0);
        var cls = new ClassroomInfoResponse(
                1L, "Lớp Chồi 1", 2L, 3L, SchoolYearStatus.ACTIVE, monday, friday, 4L, List.of(), null, null);
        var rules = mock(ObservationDayRules.class);
        var lessons = mock(EduLessonQueryService.class);
        var cutoff = mock(AttendanceCutoffService.class);
        var user = mock(CurrentUser.class);
        when(rules.findClass(1L)).thenReturn(cls);
        when(rules.canView(user, cls)).thenReturn(true);
        when(rules.isSchoolDay(thursday)).thenReturn(true);
        when(rules.isSchoolDay(friday)).thenReturn(true);
        when(lessons.findApprovedDayLessons(1L, monday, friday))
                .thenReturn(Map.of(thursday, mock(ApprovedDayLessonResponse.class)));
        when(cutoff.findAfternoonStart(3L, thursday)).thenReturn(Optional.of(afternoon));
        when(user.hasRole(CareNestRole.TEACHER)).thenReturn(true);
        when(user.hasPermission(Permission.ASSESSMENT_RECORD)).thenReturn(true);
        var service = new BehaviourTicketServiceImpl(
                rules, null, lessons, null, null, null, null, null, null, null, null, cutoff);
        var request = new IssueTicketsRequest(1L, TicketType.WEEKLY, monday, List.of(99L));

        when(rules.localNow()).thenReturn(monday.atTime(15, 0), thursday.atTime(13, 59), thursday.atTime(afternoon));
        assertThat(service.getBoard(user, 1L, TicketType.WEEKLY, null).periods())
                .isEmpty();
        assertThatThrownBy(() -> service.issue(user, request)).isInstanceOfSatisfying(GlobalException.class, error -> {
            assertThat(error.getApiCode()).isEqualTo(ApiCode.TICKET_PERIOD_NOT_ENDED);
            assertThat(error.getMessage()).contains("14/01/2027 14:00");
        });
        assertThatThrownBy(() -> service.issue(user, request))
                .isInstanceOfSatisfying(
                        GlobalException.class,
                        error -> assertThat(error.getApiCode()).isEqualTo(ApiCode.TICKET_FORBIDDEN));
        verify(rules).canRecordDay(user, cls, thursday);
    }

    @Test
    void weekWithoutPlanUsesSchoolCalendarAndSkipsFullWeekBreak() {
        LocalDate monday = LocalDate.of(2027, 1, 11);
        LocalDate friday = monday.plusDays(4);
        assertThat(BehaviourTicketServiceImpl.lastTeachingDay(monday, friday, Set.of(friday), schoolDays(friday)))
                .contains(friday.minusDays(1));
        assertThat(BehaviourTicketServiceImpl.lastTeachingDay(monday, friday, Set.of(), day -> false))
                .isEmpty();
    }

    @Test
    @DisplayName("OBS-10 (Cần chốt 18/11/2026): phiếu toàn diện phát từ thứ Sáu cuối cùng của tháng")
    void monthlyTicketOpensOnLastFridayOfMonth() {
        // Tháng 3/2027 kết thúc thứ Tư 31/03 ⇒ thứ Sáu cuối là 26/03
        assertThat(BehaviourTicketServiceImpl.monthlyIssueFrom(LocalDate.of(2027, 3, 1), schoolDays()))
                .isEqualTo(LocalDate.of(2027, 3, 26));
        assertThat(BehaviourTicketServiceImpl.monthlyIssueFrom(
                        LocalDate.of(2027, 1, 1), schoolDays(LocalDate.of(2027, 1, 29))))
                .isEqualTo(LocalDate.of(2027, 1, 28));
    }

    @Test
    @DisplayName("OBS-10 (Cần chốt 18/11/2026): tuần vắt hai tháng thuộc tháng chứa thứ Sáu")
    void weekBelongsToMonthOfItsFriday() {
        LocalDate march = LocalDate.of(2027, 3, 1);
        LocalDate april = LocalDate.of(2027, 4, 1);
        // Tuần 29/03 – 02/04/2027: thứ Sáu 02/04 ⇒ tháng 4
        assertThat(BehaviourTicketServiceImpl.weekMondayTo(march)).isEqualTo(LocalDate.of(2027, 3, 27));
        assertThat(BehaviourTicketServiceImpl.weekMondayFrom(april)).isEqualTo(LocalDate.of(2027, 3, 28));
        LocalDate monday = LocalDate.of(2027, 3, 29);
        assertThat(monday).isAfter(BehaviourTicketServiceImpl.weekMondayTo(march));
        assertThat(monday)
                .isBetween(
                        BehaviourTicketServiceImpl.weekMondayFrom(april),
                        BehaviourTicketServiceImpl.weekMondayTo(april));
        // Tuần 01/03 – 05/03 thuộc tháng 3; tuần 22/02 – 26/02 thuộc tháng 2
        assertThat(LocalDate.of(2027, 3, 1))
                .isBetween(
                        BehaviourTicketServiceImpl.weekMondayFrom(march),
                        BehaviourTicketServiceImpl.weekMondayTo(march));
        assertThat(LocalDate.of(2027, 2, 22)).isBefore(BehaviourTicketServiceImpl.weekMondayFrom(march));
    }
}
