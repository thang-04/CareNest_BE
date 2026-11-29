package com.carenest.service.organization.impl;

import com.carenest.entity.organization.Classroom;
import com.carenest.entity.organization.StaffAssignment;
import com.carenest.exception.GlobalException;
import com.carenest.repository.organization.ClassroomRepository;
import com.carenest.repository.organization.SchoolHolidayRepository;
import com.carenest.repository.organization.StaffAssignmentRepository;
import com.carenest.utils.ApiCode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * SCH-04: mỗi ngày học lớp phải đủ 2 giáo viên có mặt (giáo viên của lớp không đi dạy thay nơi khác, cộng người đang
 * dạy thay cho lớp), nên cử đi hay rút người dạy thay đều không được làm lớp thiếu người.
 */
@Component
@RequiredArgsConstructor
class SubstituteCoverageRule {
    private static final int TEACHERS_PRESENT = 2;
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final StaffAssignmentRepository staffAssignmentRepository;
    private final ClassroomRepository classroomRepository;
    private final SchoolHolidayRepository schoolHolidayRepository;

    /** Cử {@code userId} đi dạy thay lớp {@code targetClassId}: các lớp người đó đang đứng phải còn đủ người. */
    void checkLeaving(Long userId, Long targetClassId, LocalDate from, LocalDate to) {
        List<StaffAssignment> homes =
                staffAssignmentRepository.findTeacherAssignmentsBetween(List.of(userId), from, to).stream()
                        .filter(a -> !a.isSubstitute() && !a.getClassroomId().equals(targetClassId))
                        .toList();
        for (StaffAssignment home : homes) {
            Presence presence = presenceOf(home.getClassroomId(), from, to);
            for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
                if (!covers(home, day) || !isSchoolDay(day)) {
                    continue;
                }
                int present = presence.on(day, userId, null);
                if (present < TEACHERS_PRESENT) {
                    throw GlobalException.of(
                            ApiCode.SUBSTITUTE_HOME_CLASS_SHORT,
                            className(home.getClassroomId()),
                            present,
                            DMY.format(day));
                }
            }
        }
    }

    /** Kết thúc sớm đợt dạy thay: không được khi lớp còn giáo viên đi dạy thay nơi khác và sẽ thiếu người. */
    void checkEndingCover(StaffAssignment cover, LocalDate lastDay) {
        LocalDate from = lastDay.plusDays(1);
        LocalDate to = cover.getValidTo();
        if (to == null || from.isAfter(to)) {
            return;
        }
        Presence presence = presenceOf(cover.getClassroomId(), from, to);
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            if (isSchoolDay(day)
                    && presence.someoneAway(day)
                    && presence.on(day, null, cover.getId()) < TEACHERS_PRESENT) {
                throw GlobalException.of(
                        ApiCode.SUBSTITUTE_COVER_STILL_NEEDED, className(cover.getClassroomId()), DMY.format(day));
            }
        }
    }

    private Presence presenceOf(Long classroomId, LocalDate from, LocalDate to) {
        List<StaffAssignment> ofClass =
                staffAssignmentRepository.findCurrentTeachers(List.of(classroomId), from).stream()
                        .filter(a -> !a.getValidFrom().isAfter(to))
                        .toList();
        Set<Long> mainIds = new HashSet<>();
        ofClass.stream().filter(a -> !a.isSubstitute()).forEach(a -> mainIds.add(a.getUserId()));
        List<StaffAssignment> away = mainIds.isEmpty()
                ? List.of()
                : staffAssignmentRepository.findTeacherAssignmentsBetween(mainIds, from, to).stream()
                        .filter(a -> a.isSubstitute() && !a.getClassroomId().equals(classroomId))
                        .toList();
        return new Presence(ofClass, away);
    }

    private record Presence(List<StaffAssignment> ofClass, List<StaffAssignment> away) {
        int on(LocalDate day, Long leavingUserId, Long endingId) {
            return (int) ofClass.stream()
                    .filter(a -> covers(a, day) && !a.getId().equals(endingId))
                    .filter(a ->
                            a.isSubstitute() || (!a.getUserId().equals(leavingUserId) && !isAway(a.getUserId(), day)))
                    .map(StaffAssignment::getUserId)
                    .distinct()
                    .count();
        }

        boolean someoneAway(LocalDate day) {
            return ofClass.stream().anyMatch(a -> !a.isSubstitute() && covers(a, day) && isAway(a.getUserId(), day));
        }

        private boolean isAway(Long userId, LocalDate day) {
            return away.stream().anyMatch(a -> a.getUserId().equals(userId) && covers(a, day));
        }
    }

    private static boolean covers(StaffAssignment a, LocalDate day) {
        return !day.isBefore(a.getValidFrom()) && (a.getValidTo() == null || !day.isAfter(a.getValidTo()));
    }

    private boolean isSchoolDay(LocalDate day) {
        return day.getDayOfWeek() != DayOfWeek.SATURDAY
                && day.getDayOfWeek() != DayOfWeek.SUNDAY
                && !schoolHolidayRepository.existsByStartDateLessThanEqualAndEndDateGreaterThanEqual(day, day);
    }

    private String className(Long classroomId) {
        return classroomRepository.findById(classroomId).map(Classroom::getName).orElse("");
    }
}
