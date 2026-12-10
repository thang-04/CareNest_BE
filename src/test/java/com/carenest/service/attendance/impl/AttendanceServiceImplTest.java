package com.carenest.service.attendance.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.carenest.dto.attendance.CorrectMealParticipationRequest;
import com.carenest.dto.attendance.DayInfoResponse;
import com.carenest.dto.attendance.DayUnlockResponse;
import com.carenest.dto.child.ClassChildResponse;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.entity.attendance.AttendanceRecord;
import com.carenest.exception.GlobalException;
import com.carenest.repository.attendance.AttendanceRecordHistoryRepository;
import com.carenest.repository.attendance.AttendanceRecordRepository;
import com.carenest.repository.attendance.DailyHealthEntryRepository;
import com.carenest.repository.attendance.LeaveRequestRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.account.AccountService;
import com.carenest.service.attendance.AttendanceService;
import com.carenest.service.attendance.ChildClassHistoryService;
import com.carenest.service.child.ChildService;
import com.carenest.service.child.EnrollmentService;
import com.carenest.service.child.GuardianChildLinkService;
import com.carenest.service.notification.NotificationService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.AttendanceStatus;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.DayPart;
import com.carenest.utils.enums.MealSession;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/** Đã đến buổi chiều và khóa nghỉ sáng (ATT-13): báo sổ suất ăn, khóa lớp rồi mới xét lại trạng thái. */
class AttendanceServiceImplTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 21);
    private static final Instant NOW = Instant.parse("2026-10-21T08:00:00Z");
    private static final long CLASS = 10L;
    private static final long CAMPUS = 1L;
    private static final long CHILD = 100L;

    private final AttendanceRecordRepository records = mock(AttendanceRecordRepository.class);
    private final AttendanceDayRules rules = mock(AttendanceDayRules.class);
    private final ClassroomService classrooms = mock(ClassroomService.class);
    private final EnrollmentService enrollments = mock(EnrollmentService.class);
    private final ChildService children = mock(ChildService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final GuardianChildLinkService guardians = mock(GuardianChildLinkService.class);
    private final com.carenest.service.attendance.MealChangeGuard mealGuard =
            mock(com.carenest.service.attendance.MealChangeGuard.class);
    private AttendanceServiceImpl service;
    private AttendanceRecord morningLeave;

    @BeforeEach
    void setUp() {
        service = new AttendanceServiceImpl(
                records,
                mock(AttendanceRecordHistoryRepository.class),
                mock(DailyHealthEntryRepository.class),
                rules,
                classrooms,
                mock(ChildClassHistoryService.class),
                enrollments,
                children,
                mock(AccountService.class),
                events,
                mock(LeaveRequestRepository.class),
                guardians,
                mock(NotificationService.class),
                mock(com.carenest.repository.attendance.PickupRecordRepository.class),
                new EarlyPickupRule(mock(com.carenest.service.organization.AttendanceCutoffService.class)),
                mealGuard,
                mock(com.carenest.service.organization.SchoolStructureService.class));
        when(classrooms.findClassroomInfo(CLASS))
                .thenReturn(Optional.of(new ClassroomInfoResponse(
                        CLASS,
                        "Lớp A",
                        CAMPUS,
                        7L,
                        SchoolYearStatus.ACTIVE,
                        LocalDate.of(2026, 9, 1),
                        LocalDate.of(2027, 5, 31),
                        3L,
                        List.of(MealSession.LUNCH, MealSession.AFTERNOON),
                        null,
                        null)));
        when(rules.today()).thenReturn(TODAY);
        when(rules.now()).thenReturn(NOW);
        when(rules.isSchoolDay(TODAY)).thenReturn(true);
        when(rules.latestArrival(7L, TODAY)).thenReturn(LocalTime.of(14, 0));
        when(rules.afternoonStart(7L, TODAY)).thenReturn(LocalTime.of(13, 30));
        morningLeave = AttendanceRecord.create(
                CHILD, CLASS, CAMPUS, TODAY, AttendanceStatus.EXCUSED, List.of(MealSession.AFTERNOON), 5L, NOW);
        morningLeave.markAbsentPart(DayPart.MORNING);
    }

    @Test
    void tallyMealsCountsPresenceByDayPart() {
        // NUT-39: trẻ có mặt cả ngày, nghỉ chiều, đến buổi chiều sau đơn nghỉ sáng và trẻ vắng cả ngày
        List<MealSession> both = List.of(MealSession.LUNCH, MealSession.AFTERNOON);
        AttendanceRecord fullDay =
                AttendanceRecord.create(101L, CLASS, CAMPUS, TODAY, AttendanceStatus.PRESENT, both, 1L, NOW);
        AttendanceRecord leftAtNoon = AttendanceRecord.create(
                102L, CLASS, CAMPUS, TODAY, AttendanceStatus.PRESENT, List.of(MealSession.LUNCH), 1L, NOW);
        leftAtNoon.markAbsentPart(DayPart.AFTERNOON);
        AttendanceRecord cameAfternoon = AttendanceRecord.create(
                103L, CLASS, CAMPUS, TODAY, AttendanceStatus.PRESENT, List.of(MealSession.AFTERNOON), 1L, NOW);
        cameAfternoon.markAbsentPart(DayPart.MORNING);
        AttendanceRecord absent =
                AttendanceRecord.create(104L, CLASS, CAMPUS, TODAY, AttendanceStatus.EXCUSED, List.of(), 1L, NOW);
        ClassroomInfoResponse cls = classrooms.findClassroomInfo(CLASS).orElseThrow();
        when(classrooms.findYearClassrooms(7L)).thenReturn(List.of(cls));
        when(enrollments.findChildIdsInClassrooms(List.of(CLASS), TODAY))
                .thenReturn(Map.of(CLASS, Set.of(101L, 102L, 103L, 104L)));
        when(records.findByChildIdInAndDate(any(), eq(TODAY)))
                .thenReturn(List.of(fullDay, leftAtNoon, cameAfternoon, absent));

        AttendanceService.ClassMealTally tally =
                service.tallyMeals(TODAY, CAMPUS, 7L).getFirst();

        assertThat(tally.present()).isEqualTo(3);
        assertThat(tally.presentMorning()).isEqualTo(2);
        assertThat(tally.presentAfternoon()).isEqualTo(2);
        assertThat(tally.meals()).containsEntry(MealSession.LUNCH, 2).containsEntry(MealSession.AFTERNOON, 2);
    }

    @Test
    void saveAttendanceRejectsBeforeDropoffOpens() {
        // ATT-01c: chưa tới giờ mở đón trẻ thì không ghi điểm danh hôm nay
        CurrentUser teacher = new CurrentUser(1L, "kc", "t", "t", null, Set.of(CareNestRole.TEACHER), Set.of());
        when(rules.canRecordAttendanceDay(
                        teacher, classrooms.findClassroomInfo(CLASS).orElseThrow(), TODAY))
                .thenReturn(true);
        when(rules.dayInfo(eq(TODAY), any(), any()))
                .thenReturn(
                        new DayInfoResponse(TODAY, TODAY, "05:00", "08:30", null, null, true, false, NOW, false, null));
        when(rules.dropoffOpenFrom(7L, TODAY)).thenReturn(LocalTime.of(6, 30));
        when(rules.reachedToday(LocalTime.of(6, 30))).thenReturn(false);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.saveClassAttendance(
                        teacher, CLASS, new com.carenest.dto.attendance.SaveAttendanceRequest(TODAY, List.of())))
                .isInstanceOf(com.carenest.exception.GlobalException.class)
                .hasMessageContaining("06:30");
        org.mockito.Mockito.verifyNoInteractions(events);
    }

    @Test
    void markArrivedKeepsMealCountUnchanged() {
        CurrentUser teacher = new CurrentUser(1L, "kc", "t", "t", null, Set.of(CareNestRole.TEACHER), Set.of());
        when(rules.canRecordAttendanceDay(
                        teacher, classrooms.findClassroomInfo(CLASS).orElseThrow(), TODAY))
                .thenReturn(true);
        when(rules.dayInfo(eq(TODAY), any(), any()))
                .thenReturn(
                        new DayInfoResponse(TODAY, TODAY, "13:30", "08:30", null, null, true, true, NOW, true, null));
        when(rules.isBaseLocked(TODAY, LocalTime.of(14, 0))).thenReturn(false);
        when(rules.reachedToday(LocalTime.of(13, 30))).thenReturn(true);
        when(enrollments.findChildrenInClassroom(CLASS, TODAY))
                .thenReturn(List.of(new ClassChildResponse(CHILD, "An", LocalDate.of(2023, 1, 1))));
        when(records.findByChildIdInAndDate(List.of(CHILD), TODAY)).thenReturn(List.of(morningLeave));

        service.markArrived(teacher, CLASS, CHILD, TODAY);

        assertThat(morningLeave.getMeals()).containsExactly(MealSession.AFTERNOON);
        // ATT-07: bữa giữ nguyên; vẫn phát event để sổ chưa xác nhận cập nhật số, sổ đã xác nhận bị bỏ qua
        verify(events)
                .publishEvent(any(com.carenest.service.attendance.AttendanceService.AttendanceChangedEvent.class));
    }

    @Test
    void correctMealParticipationAfterCutoffUpdatesOnlyUnconfirmedMealParticipation() {
        CurrentUser teacher = new CurrentUser(1L, "kc", "t", "t", null, Set.of(CareNestRole.TEACHER), Set.of());
        AttendanceRecord present = AttendanceRecord.create(
                CHILD,
                CLASS,
                CAMPUS,
                TODAY,
                AttendanceStatus.PRESENT,
                List.of(MealSession.LUNCH, MealSession.AFTERNOON),
                1L,
                NOW);
        when(rules.canRecordAttendanceDay(
                        teacher, classrooms.findClassroomInfo(CLASS).orElseThrow(), TODAY))
                .thenReturn(true);
        when(rules.dayInfo(eq(TODAY), any(), any()))
                .thenReturn(new DayInfoResponse(
                        TODAY,
                        TODAY,
                        "09:00",
                        "08:30",
                        null,
                        null,
                        true,
                        true,
                        NOW,
                        false,
                        new DayUnlockResponse(
                                1L,
                                CLASS,
                                "Lớp A",
                                CAMPUS,
                                TODAY,
                                NOW.plusSeconds(3600),
                                "Sửa",
                                2L,
                                "PHT",
                                NOW,
                                null,
                                null,
                                null)));
        when(records.findByChildIdInAndDate(List.of(CHILD), TODAY)).thenReturn(List.of(present));
        when(children.findChildIdsWithoutMeals(Set.of(CHILD))).thenReturn(Set.of());

        var result = service.correctMealParticipation(
                teacher, CLASS, CHILD, new CorrectMealParticipationRequest(TODAY, false));

        assertThat(result.changed()).isEqualTo(1);
        assertThat(present.getStatus()).isEqualTo(AttendanceStatus.PRESENT);
        assertThat(present.getMeals()).isEmpty();
        verify(events).publishEvent(any(AttendanceService.AttendanceChangedEvent.class));
    }

    @Test
    void correctMealParticipationKeepsTheChosenMealsOnly() {
        CurrentUser teacher = new CurrentUser(1L, "kc", "t", "t", null, Set.of(CareNestRole.TEACHER), Set.of());
        AttendanceRecord present = AttendanceRecord.create(
                CHILD,
                CLASS,
                CAMPUS,
                TODAY,
                AttendanceStatus.PRESENT,
                List.of(MealSession.LUNCH, MealSession.AFTERNOON),
                1L,
                NOW);
        when(rules.canRecordAttendanceDay(
                        teacher, classrooms.findClassroomInfo(CLASS).orElseThrow(), TODAY))
                .thenReturn(true);
        when(rules.dayInfo(eq(TODAY), any(), any()))
                .thenReturn(new DayInfoResponse(
                        TODAY,
                        TODAY,
                        "09:00",
                        "08:30",
                        null,
                        null,
                        true,
                        true,
                        NOW,
                        false,
                        new DayUnlockResponse(
                                1L,
                                CLASS,
                                "Lớp A",
                                CAMPUS,
                                TODAY,
                                NOW.plusSeconds(3600),
                                "Sửa",
                                2L,
                                "PHT",
                                NOW,
                                null,
                                null,
                                null)));
        when(records.findByChildIdInAndDate(List.of(CHILD), TODAY)).thenReturn(List.of(present));
        when(children.findChildIdsWithoutMeals(Set.of(CHILD))).thenReturn(Set.of());

        service.correctMealParticipation(
                teacher,
                CLASS,
                CHILD,
                new CorrectMealParticipationRequest(
                        TODAY, true, Map.of(MealSession.LUNCH, true, MealSession.AFTERNOON, false)));

        assertThat(present.getMeals()).containsExactly(MealSession.LUNCH);
    }

    @Test
    void correctMealParticipationRejectsAMealTheClassDoesNotServe() {
        CurrentUser teacher = new CurrentUser(1L, "kc", "t", "t", null, Set.of(CareNestRole.TEACHER), Set.of());
        AttendanceRecord present = AttendanceRecord.create(
                CHILD,
                CLASS,
                CAMPUS,
                TODAY,
                AttendanceStatus.PRESENT,
                List.of(MealSession.LUNCH, MealSession.AFTERNOON),
                1L,
                NOW);
        when(rules.canRecordAttendanceDay(
                        teacher, classrooms.findClassroomInfo(CLASS).orElseThrow(), TODAY))
                .thenReturn(true);
        when(rules.dayInfo(eq(TODAY), any(), any()))
                .thenReturn(new DayInfoResponse(
                        TODAY,
                        TODAY,
                        "09:00",
                        "08:30",
                        null,
                        null,
                        true,
                        true,
                        NOW,
                        false,
                        new DayUnlockResponse(
                                1L,
                                CLASS,
                                "Lớp A",
                                CAMPUS,
                                TODAY,
                                NOW.plusSeconds(3600),
                                "Sửa",
                                2L,
                                "PHT",
                                NOW,
                                null,
                                null,
                                null)));
        when(records.findByChildIdInAndDate(List.of(CHILD), TODAY)).thenReturn(List.of(present));
        when(children.findChildIdsWithoutMeals(Set.of(CHILD))).thenReturn(Set.of());

        assertThatThrownBy(() -> service.correctMealParticipation(
                        teacher,
                        CLASS,
                        CHILD,
                        new CorrectMealParticipationRequest(TODAY, true, Map.of(MealSession.MORNING, true))))
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(ApiCode.MEAL_SESSION_NOT_SERVED);
        assertThat(present.getMeals()).containsExactly(MealSession.LUNCH, MealSession.AFTERNOON);
    }

    @Test
    void correctMealParticipationAfterCutoffRequiresActiveReopen() {
        CurrentUser teacher = new CurrentUser(1L, "kc", "t", "t", null, Set.of(CareNestRole.TEACHER), Set.of());
        when(rules.canRecordAttendanceDay(
                        teacher, classrooms.findClassroomInfo(CLASS).orElseThrow(), TODAY))
                .thenReturn(true);
        when(rules.dayInfo(eq(TODAY), any(), any()))
                .thenReturn(
                        new DayInfoResponse(TODAY, TODAY, "09:00", "08:30", null, null, true, true, NOW, true, null));

        assertThatThrownBy(() -> service.correctMealParticipation(
                        teacher, CLASS, CHILD, new CorrectMealParticipationRequest(TODAY, false)))
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(ApiCode.ATTENDANCE_LOCKED);
    }

    @Test
    void markArrivedRejectsBeforeAfternoonReceptionStarts() {
        CurrentUser teacher = new CurrentUser(1L, "kc", "t", "t", null, Set.of(CareNestRole.TEACHER), Set.of());
        when(rules.canRecordAttendanceDay(
                        teacher, classrooms.findClassroomInfo(CLASS).orElseThrow(), TODAY))
                .thenReturn(true);
        when(rules.dayInfo(eq(TODAY), any(), any()))
                .thenReturn(
                        new DayInfoResponse(TODAY, TODAY, "09:00", "08:30", null, null, true, true, NOW, true, null));
        when(rules.reachedToday(LocalTime.of(13, 30))).thenReturn(false);
        when(enrollments.findChildrenInClassroom(CLASS, TODAY))
                .thenReturn(List.of(new ClassChildResponse(CHILD, "An", LocalDate.of(2023, 1, 1))));
        when(records.findByChildIdInAndDate(List.of(CHILD), TODAY)).thenReturn(List.of(morningLeave));

        assertThatThrownBy(() -> service.markArrived(teacher, CLASS, CHILD, TODAY))
                .isInstanceOf(GlobalException.class)
                .extracting(error -> ((GlobalException) error).getApiCode())
                .isEqualTo(ApiCode.ATTENDANCE_ARRIVAL_NOT_ALLOWED);
    }

    @Test
    void correctFullDayPresentClearsMorningAbsenceWhenDayUnlocked() {
        CurrentUser teacher = teacherAllowedToRecord();
        DayUnlockResponse unlock = new DayUnlockResponse(
                55L, CLASS, "Lớp A", CAMPUS, TODAY, NOW, "GV ghi nhầm vắng sáng", 9L, "BGH", NOW, null, null, null);
        when(rules.dayInfo(eq(TODAY), any(), any()))
                .thenReturn(new DayInfoResponse(
                        TODAY, TODAY, "15:00", "08:30", null, null, true, true, NOW, false, unlock));
        AttendanceRecord arrivedAfternoon = morningUnexcusedThenArrived();
        when(records.findByChildIdInAndDate(List.of(CHILD), TODAY)).thenReturn(List.of(arrivedAfternoon));

        service.correctFullDayPresent(teacher, CLASS, CHILD, TODAY);

        assertThat(arrivedAfternoon.getAbsentPart()).isNull();
        assertThat(arrivedAfternoon.isAbsentPartUnexcused()).isFalse();
        assertThat(arrivedAfternoon.presentDays()).isEqualTo(1.0);
        assertThat(arrivedAfternoon.unexcusedDays()).isZero();
        assertThat(arrivedAfternoon.getMeals()).containsExactly(MealSession.AFTERNOON);
        // ATT-07: bữa giữ nguyên; vẫn phát event để sổ chưa xác nhận cập nhật số, sổ đã xác nhận bị bỏ qua
        verify(events)
                .publishEvent(any(com.carenest.service.attendance.AttendanceService.AttendanceChangedEvent.class));
    }

    @Test
    void correctFullDayPresentRejectsWhenDayNotUnlocked() {
        CurrentUser teacher = teacherAllowedToRecord();
        when(rules.dayInfo(eq(TODAY), any(), any()))
                .thenReturn(
                        new DayInfoResponse(TODAY, TODAY, "15:00", "08:30", null, null, true, true, NOW, true, null));
        AttendanceRecord arrivedAfternoon = morningUnexcusedThenArrived();
        when(records.findByChildIdInAndDate(List.of(CHILD), TODAY)).thenReturn(List.of(arrivedAfternoon));

        assertThatThrownBy(() -> service.correctFullDayPresent(teacher, CLASS, CHILD, TODAY))
                .isInstanceOf(GlobalException.class)
                .extracting(error -> ((GlobalException) error).getApiCode())
                .isEqualTo(ApiCode.ATTENDANCE_FULL_DAY_FIX_NOT_ALLOWED);
        assertThat(arrivedAfternoon.getAbsentPart()).isEqualTo(DayPart.MORNING);
    }

    @Test
    void correctFullDayPresentRejectsExcusedMorningLeave() {
        CurrentUser teacher = teacherAllowedToRecord();
        DayUnlockResponse unlock =
                new DayUnlockResponse(55L, CLASS, "Lớp A", CAMPUS, TODAY, NOW, "Sửa", 9L, "BGH", NOW, null, null, null);
        when(rules.dayInfo(eq(TODAY), any(), any()))
                .thenReturn(new DayInfoResponse(
                        TODAY, TODAY, "15:00", "08:30", null, null, true, true, NOW, false, unlock));
        // Đơn nghỉ sáng có phép của phụ huynh: không phải lỗi ghi nhầm của GV
        morningLeave.update(AttendanceStatus.PRESENT, morningLeave.getMeals(), 1L, NOW);
        when(records.findByChildIdInAndDate(List.of(CHILD), TODAY)).thenReturn(List.of(morningLeave));

        assertThatThrownBy(() -> service.correctFullDayPresent(teacher, CLASS, CHILD, TODAY))
                .isInstanceOf(GlobalException.class)
                .extracting(error -> ((GlobalException) error).getApiCode())
                .isEqualTo(ApiCode.ATTENDANCE_FULL_DAY_FIX_NOT_ALLOWED);
    }

    private CurrentUser teacherAllowedToRecord() {
        CurrentUser teacher = new CurrentUser(1L, "kc", "t", "t", null, Set.of(CareNestRole.TEACHER), Set.of());
        when(rules.canRecordAttendanceDay(
                        teacher, classrooms.findClassroomInfo(CLASS).orElseThrow(), TODAY))
                .thenReturn(true);
        when(enrollments.findChildrenInClassroom(CLASS, TODAY))
                .thenReturn(List.of(new ClassChildResponse(CHILD, "An", LocalDate.of(2023, 1, 1))));
        return teacher;
    }

    private AttendanceRecord morningUnexcusedThenArrived() {
        AttendanceRecord record = AttendanceRecord.create(
                CHILD, CLASS, CAMPUS, TODAY, AttendanceStatus.PRESENT, List.of(MealSession.AFTERNOON), 1L, NOW);
        record.markAbsentPart(DayPart.MORNING, true);
        return record;
    }

    @Test
    void closingMorningLeavesRechecksStatusAfterLockingClass() {
        when(records.findByDateAndAbsentPartAndStatus(TODAY, DayPart.MORNING, AttendanceStatus.EXCUSED))
                .thenReturn(List.of(morningLeave));
        when(records.findClassroomIdsWithOpenMorningLeave(TODAY)).thenReturn(List.of(CLASS));
        when(records.findByClassroomIdInAndDate(List.of(CLASS), TODAY)).thenReturn(List.of(morningLeave));
        when(rules.isLockedAt(eq(TODAY), any(), any())).thenReturn(true);
        when(children.findChildBriefs(anyList())).thenReturn(Map.of());
        // Trẻ được bấm "Đã đến" trong lúc job chờ khóa lớp
        doAnswer(inv -> {
                    morningLeave.update(AttendanceStatus.PRESENT, morningLeave.getMeals(), 1L, NOW);
                    return null;
                })
                .when(classrooms)
                .lockForUpdate(CLASS);

        int closed = service.closeMorningLeaves();

        assertThat(closed).isZero();
        assertThat(morningLeave.getStatus()).isEqualTo(AttendanceStatus.PRESENT);
    }
}
