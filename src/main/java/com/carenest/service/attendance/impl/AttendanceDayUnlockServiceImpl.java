package com.carenest.service.attendance.impl;

import com.carenest.dto.attendance.DayUnlockRequest;
import com.carenest.dto.attendance.DayUnlockResponse;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.entity.attendance.AttendanceDayUnlock;
import com.carenest.exception.GlobalException;
import com.carenest.repository.attendance.AttendanceDayUnlockRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.account.AccountService;
import com.carenest.service.attendance.AttendanceDayUnlockService;
import com.carenest.service.notification.NotificationService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.NotificationType;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AttendanceDayUnlockServiceImpl implements AttendanceDayUnlockService {
    private static final String LOG_PREFIX = "[AttendanceDayUnlockServiceImpl]";

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final AttendanceDayUnlockRepository unlockRepository;
    private final AttendanceDayRules rules;
    private final ClassroomService classroomService;
    private final AccountService accountService;
    private final NotificationService notificationService;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional(readOnly = true)
    public List<DayUnlockResponse> getUnlocks(CurrentUser currentUser) {
        String logPrefix = LOG_PREFIX + "|getUnlocks|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            if (!currentUser.hasRole(CareNestRole.PRINCIPAL) && !currentUser.hasRole(CareNestRole.VICE_PRINCIPAL)) {
                throw GlobalException.of(ApiCode.UNLOCK_ACCESS_DENIED);
            }
            Map<Long, Boolean> campusAllowed = new HashMap<>();
            List<AttendanceDayUnlock> unlocks =
                    unlockRepository.findAll(Sort.by(Sort.Direction.DESC, "unlockedAt")).stream()
                            .filter(u -> campusAllowed.computeIfAbsent(
                                    u.getCampusId(), id -> rules.canUnlock(currentUser, id)))
                            .toList();
            Map<Long, String> names = accountService.findFullNames(unlocks.stream()
                    .flatMap(u -> Stream.of(u.getUnlockedBy(), u.getRevokedBy()))
                    .filter(Objects::nonNull)
                    .toList());
            Map<Long, String> classNames = new HashMap<>();
            List<DayUnlockResponse> result = unlocks.stream()
                    .map(u -> AttendanceDayRules.toUnlockView(
                            u,
                            classNames.computeIfAbsent(
                                    u.getClassroomId(),
                                    id -> classroomService
                                            .findClassroomInfo(id)
                                            .map(ClassroomInfoResponse::name)
                                            .orElse(null)),
                            names))
                    .toList();
            log.info("{}|END", logPrefix);
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public DayUnlockResponse unlockDay(CurrentUser currentUser, DayUnlockRequest request) {
        String logPrefix = LOG_PREFIX + "|unlockDay|userId=" + currentUser.userId() + "|classId=" + request.classId();
        log.info("{}|START", logPrefix);
        try {
            ClassroomInfoResponse cls = classroomService
                    .findClassroomInfo(request.classId())
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_NOT_FOUND));
            if (!rules.canUnlock(currentUser, cls.campusId())) {
                throw GlobalException.of(ApiCode.CLASS_ACCESS_DENIED);
            }
            if (cls.yearStatus() != SchoolYearStatus.ACTIVE) {
                throw GlobalException.of(ApiCode.UNLOCK_YEAR_NOT_ACTIVE);
            }
            LocalDate date = request.date();
            LocalDate today = rules.today();
            if (!rules.isSchoolDay(date)
                    || date.isAfter(today)
                    || (cls.yearStart() != null && date.isBefore(cls.yearStart()))
                    || (cls.yearEnd() != null && date.isAfter(cls.yearEnd()))) {
                throw GlobalException.of(ApiCode.UNLOCK_DATE_OUT_OF_RANGE);
            }
            if (!rules.isBaseLocked(date, rules.cutoff(cls.schoolYearId(), date))) {
                throw GlobalException.of(ApiCode.DAY_NOT_LOCKED_YET);
            }
            // hạn do người mở chọn, sau hiện tại và không quá hết ngày kết thúc năm học
            Instant now = rules.now();
            Instant yearEndAt = cls.yearEnd() == null || rules.today().isAfter(cls.yearEnd())
                    ? null
                    : cls.yearEnd()
                            .atTime(LocalTime.MAX)
                            .atZone(clock.getZone())
                            .toInstant();
            if (!request.validUntil().isAfter(now)
                    || (yearEndAt != null && request.validUntil().isAfter(yearEndAt))) {
                throw GlobalException.of(ApiCode.UNLOCK_DEADLINE_INVALID);
            }
            String reason = request.reason().trim();
            classroomService.lockForUpdate(cls.id());
            if (rules.activeUnlock(cls.id(), date).isPresent()) {
                throw GlobalException.of(ApiCode.UNLOCK_ALREADY_ACTIVE);
            }
            // Không có giáo viên thì mở lại cũng không ai vào sửa được: chặn và báo người mở
            List<Long> teacherIds = rules.dayTeacherIds(cls, date);
            if (teacherIds.isEmpty()) {
                throw GlobalException.of(ApiCode.UNLOCK_NO_TEACHER);
            }
            AttendanceDayUnlock unlock = unlockRepository.save(AttendanceDayUnlock.create(
                    cls.id(), cls.campusId(), date, request.validUntil(), reason, currentUser.userId(), now));
            DayUnlockResponse response = rules.toUnlockView(unlock, cls.name());
            // ATT-08: báo GV dạy chính và người dạy thay đúng ngày được mở lại vào sửa điểm danh
            notificationService.notifyUsers(
                    teacherIds,
                    NotificationType.ATTENDANCE_DAY_UNLOCKED,
                    "Mở lại điểm danh " + cls.name(),
                    "Điểm danh ngày " + DMY.format(date) + " được mở lại để kiểm tra, sửa. Lý do: " + reason,
                    null);
            eventPublisher.publishEvent(new AttendanceDayUnlockedEvent(
                    cls.id(), cls.campusId(), date, request.validUntil(), reason, currentUser.userId()));
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public DayUnlockResponse revokeUnlock(CurrentUser currentUser, Long unlockId) {
        String logPrefix = LOG_PREFIX + "|revokeUnlock|userId=" + currentUser.userId() + "|unlockId=" + unlockId;
        log.info("{}|START", logPrefix);
        try {
            // Khóa lớp trước khi đọc lượt mở: không thu hồi giữa lúc giáo viên đang lưu điểm danh
            unlockRepository.findClassroomIdById(unlockId).ifPresent(classroomService::lockForUpdate);
            AttendanceDayUnlock unlock = unlockRepository
                    .findById(unlockId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.ATTENDANCE_UNLOCK_NOT_FOUND));
            if (!rules.canUnlock(currentUser, unlock.getCampusId())) {
                throw GlobalException.of(ApiCode.CLASS_ACCESS_DENIED);
            }
            Instant now = rules.now();
            if (!unlock.isActiveAt(now)) {
                throw GlobalException.of(ApiCode.UNLOCK_ALREADY_ENDED);
            }
            Instant previousUntil = unlock.getValidUntil();
            unlock.revoke(currentUser.userId(), now);
            eventPublisher.publishEvent(new AttendanceDayUnlockRevokedEvent(
                    unlock.getClassroomId(), unlock.getDate(), previousUntil, currentUser.userId()));
            String className = classroomService
                    .findClassroomInfo(unlock.getClassroomId())
                    .map(ClassroomInfoResponse::name)
                    .orElse(null);
            DayUnlockResponse response = rules.toUnlockView(unlock, className);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }
}
