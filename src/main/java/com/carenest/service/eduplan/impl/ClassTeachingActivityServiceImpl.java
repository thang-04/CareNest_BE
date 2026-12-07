package com.carenest.service.eduplan.impl;

import com.carenest.dto.eduplan.ApprovedDayLessonResponse;
import com.carenest.dto.eduplan.ClassTeachingActivitiesResponse;
import com.carenest.dto.eduplan.ClassTeachingActivitiesResponse.TeachingDay;
import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.ClassroomAccessPolicy;
import com.carenest.service.eduplan.ClassTeachingActivityService;
import com.carenest.service.eduplan.EduLessonQueryService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.TeacherReadAccessService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClassTeachingActivityServiceImpl implements ClassTeachingActivityService {
    private static final String LOG_PREFIX = "[ClassTeachingActivityServiceImpl]";
    private static final int SCHOOL_DAYS = 5;

    private final ClassroomAccessPolicy classroomAccessPolicy;
    private final EduLessonQueryService lessonQueryService;
    private final ClassroomService classroomService;
    private final TeacherReadAccessService teacherReadAccessService;
    private final Clock clock;

    @Override
    public ClassTeachingActivitiesResponse getWeek(CurrentUser currentUser, Long classId, LocalDate weekStart) {
        String logPrefix = LOG_PREFIX + "|getWeek|userId=" + currentUser.userId() + "|classId=" + classId;
        log.info("{}|START", logPrefix);
        try {
            LocalDate today = LocalDate.now(clock);
            LocalDate monday = (weekStart == null ? today : weekStart).with(DayOfWeek.MONDAY);
            List<LocalDate> schoolDays =
                    IntStream.range(0, SCHOOL_DAYS).mapToObj(monday::plusDays).toList();
            List<LocalDate> readable = readableDays(currentUser, classId, schoolDays, today);
            Map<LocalDate, ApprovedDayLessonResponse> lessons = readable.isEmpty()
                    ? Map.of()
                    : lessonQueryService.findReleasedDayActivities(classId, readable.getFirst(), readable.getLast());
            List<TeachingDay> days = schoolDays.stream()
                    .map(date -> {
                        ApprovedDayLessonResponse lesson = readable.contains(date) ? lessons.get(date) : null;
                        return new TeachingDay(date, lesson != null, lesson == null ? List.of() : lesson.activities());
                    })
                    .toList();
            long publishedDays = days.stream().filter(TeachingDay::published).count();
            log.info("{}|publishedDays={}|END", logPrefix, publishedDays);
            return new ClassTeachingActivitiesResponse(classId, monday, publishedDays > 0, days);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private List<LocalDate> readableDays(CurrentUser user, Long classId, List<LocalDate> schoolDays, LocalDate today) {
        var classroom = classroomService
                .findClassroomInfo(classId)
                .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_ACCESS_DENIED));
        if (classroom.yearStatus() != SchoolYearStatus.CLOSED
                && classroomAccessPolicy.canViewClassroom(user, classId)) {
            return schoolDays;
        }

        // AUTH-03: lớp đã dạy chỉ đọc được các ngày thuộc phân công của chính giáo viên.
        LocalDate start = classroom.yearStart();
        LocalDate end = classroom.yearEnd();
        if (start == null || end == null || !user.hasRole(CareNestRole.TEACHER)) {
            throw GlobalException.of(ApiCode.CLASS_ACCESS_DENIED);
        }
        LocalDate latest =
                teacherReadAccessService.latestDay(user.userId(), classId, start, end.isBefore(today) ? end : today);
        if (latest == null) {
            throw GlobalException.of(ApiCode.CLASS_ACCESS_DENIED);
        }
        return schoolDays.stream()
                .filter(day -> !day.isBefore(start) && !day.isAfter(latest))
                .filter(day -> teacherReadAccessService.covers(user.userId(), classId, day, day))
                .toList();
    }
}
