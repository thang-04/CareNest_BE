package com.carenest.service.organization.impl;

import com.carenest.dto.common.FieldErrorResponse;
import com.carenest.dto.organization.CutoffRequest;
import com.carenest.dto.organization.CutoffResponse;
import com.carenest.entity.organization.AttendanceCutoff;
import com.carenest.entity.organization.SchoolYear;
import com.carenest.exception.GlobalException;
import com.carenest.repository.organization.AttendanceCutoffRepository;
import com.carenest.repository.organization.CampusRepository;
import com.carenest.repository.organization.RoomRepository;
import com.carenest.repository.organization.SchoolYearRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.notification.NotificationService;
import com.carenest.service.organization.AttendanceCutoffService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.NotificationType;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AttendanceCutoffServiceImpl implements AttendanceCutoffService {
    private static final String LOG_PREFIX = "[AttendanceCutoffServiceImpl]";

    private final AttendanceCutoffRepository attendanceCutoffRepository;
    private final SchoolYearRepository schoolYearRepository;
    private final SchoolConfigAccess schoolConfigAccess;
    private final Clock clock;
    private final CampusRepository campusRepository;
    private final StaffAssignmentService staffAssignmentService;
    private final NotificationService notificationService;
    private final ApplicationEventPublisher events;

    @Override
    @Transactional(readOnly = true)
    public CutoffResponse getCutoff(Long schoolYearId) {
        String logPrefix = LOG_PREFIX + "|getCutoff|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            CutoffResponse response = toResponse(findYear(schoolYearId));
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public CutoffResponse getCutoff(CurrentUser currentUser, Long schoolYearId) {
        String logPrefix = LOG_PREFIX + "|getCutoff|userId=" + currentUser.userId() + "|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            SchoolYear year = findYear(schoolYearId);
            // CFG-YR-05: năm chưa tới ngày mở chuẩn bị chỉ HT thấy
            schoolConfigAccess.checkYearVisible(currentUser, year);
            CutoffResponse response = toResponse(year);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public CutoffResponse saveCutoff(CurrentUser currentUser, Long schoolYearId, CutoffRequest request) {
        String logPrefix = LOG_PREFIX + "|saveCutoff|userId=" + currentUser.userId() + "|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            schoolConfigAccess.checkPrincipal(currentUser);
            SchoolYear year = findYear(schoolYearId);
            SchoolYearRules.checkOpen(year);
            if (request.effectiveFrom().isBefore(year.getStartDate())
                    || request.effectiveFrom().isAfter(year.getEndDate())) {
                throw GlobalException.of(ApiCode.CUTOFF_DATE_OUT_OF_YEAR, year.getName());
            }
            LocalTime time = request.time().withSecond(0).withNano(0);
            List<AttendanceCutoff> history =
                    attendanceCutoffRepository.findAllBySchoolYearIdOrderByIdDesc(schoolYearId);
            // Không để khoảng đầu năm học không có giờ chốt (sẽ rơi về giá trị mặc định mà màn hình báo đã cài)
            if (history.isEmpty() && request.effectiveFrom().isAfter(year.getStartDate())) {
                throw GlobalException.of(
                        ApiCode.CUTOFF_FIRST_FROM_YEAR_START,
                        DateTimeFormatter.ofPattern("dd/MM/yyyy").format(year.getStartDate()));
            }
            LocalTime latestArrival = request.latestAfternoonArrival() != null
                    ? request.latestAfternoonArrival().withSecond(0).withNano(0)
                    : history.isEmpty()
                            ? AttendanceCutoff.DEFAULT_LATEST_ARRIVAL
                            : history.getFirst().getLatestAfternoonArrival();
            AttendanceCutoff latest = history.isEmpty() ? null : history.getFirst();
            LocalTime dropoffOpenFrom = scheduleValue(
                    request.dropoffOpenFrom(),
                    latest == null ? null : latest.getDropoffOpenFrom(),
                    AttendanceCutoff.DEFAULT_DROPOFF_OPEN_FROM);
            LocalTime morningStart = scheduleValue(
                    request.morningStart(),
                    latest == null ? null : latest.getMorningStart(),
                    AttendanceCutoff.DEFAULT_MORNING_START);
            LocalTime morningEnd = scheduleValue(
                    request.morningEnd(),
                    latest == null ? null : latest.getMorningEnd(),
                    AttendanceCutoff.DEFAULT_MORNING_END);
            LocalTime afternoonStart = scheduleValue(
                    request.afternoonStart(),
                    latest == null ? null : latest.getAfternoonStart(),
                    AttendanceCutoff.DEFAULT_AFTERNOON_START);
            LocalTime pickupStart = scheduleValue(
                    request.pickupStart(),
                    latest == null ? null : latest.getPickupStart(),
                    AttendanceCutoff.DEFAULT_PICKUP_START);
            LocalTime fullDayPickupFrom = scheduleValue(
                    request.fullDayPickupFrom(),
                    latest == null ? null : latest.getFullDayPickupFrom(),
                    AttendanceCutoff.DEFAULT_FULL_DAY_PICKUP_FROM);
            LocalTime pickupEnd = scheduleValue(
                    request.pickupEnd(),
                    latest == null ? null : latest.getPickupEnd(),
                    AttendanceCutoff.DEFAULT_PICKUP_END);
            LocalTime afternoonEnd = scheduleValue(
                    request.afternoonEnd(),
                    latest == null ? null : latest.getAfternoonEnd(),
                    AttendanceCutoff.DEFAULT_AFTERNOON_END);
            // PCK-04, ATT-06, ATT-13 (phương án A): mỗi giờ sai thứ tự báo lỗi ở đúng ô
            List<FieldErrorResponse> violations = DailyScheduleRules.violations(new DailyScheduleRules.Schedule(
                    time,
                    latestArrival,
                    dropoffOpenFrom,
                    morningStart,
                    morningEnd,
                    afternoonStart,
                    fullDayPickupFrom,
                    pickupStart,
                    pickupEnd,
                    afternoonEnd));
            if (!violations.isEmpty()) {
                throw GlobalException.withFieldErrors(ApiCode.INVALID_REQUEST_DATA, violations);
            }
            // So với bản đang giữ cho đúng ngày áp dụng đó, không phải lần lưu cuối (có thể là ngày khác)
            AttendanceCutoff sameDate = history.stream()
                    .filter(c -> c.getEffectiveFrom().equals(request.effectiveFrom()))
                    .findFirst()
                    .orElse(null);
            if (sameDate != null
                    && sameDate.getCutoffTime().equals(time)
                    && sameDate.getLatestAfternoonArrival().equals(latestArrival)
                    && sameDate.getDropoffOpenFrom().equals(dropoffOpenFrom)
                    && sameDate.getMorningStart().equals(morningStart)
                    && sameDate.getMorningEnd().equals(morningEnd)
                    && sameDate.getAfternoonStart().equals(afternoonStart)
                    && sameDate.getPickupStart().equals(pickupStart)
                    && sameDate.getFullDayPickupFrom().equals(fullDayPickupFrom)
                    && sameDate.getPickupEnd().equals(pickupEnd)
                    && sameDate.getAfternoonEnd().equals(afternoonEnd)) {
                throw GlobalException.of(ApiCode.CUTOFF_UNCHANGED);
            }
            // Đổi giờ chốt lùi ngày làm đổi lại đơn nghỉ đã tính theo giờ chốt cũ (ATT-04): lần đặt sau chỉ áp dụng từ
            // hôm nay; lần đặt đầu tiên của năm học được tính từ đầu năm
            if (!history.isEmpty() && request.effectiveFrom().isBefore(LocalDate.now(clock))) {
                throw GlobalException.of(ApiCode.CUTOFF_DATE_PAST);
            }
            // Không đổi giờ chốt giữa ngày: hôm nay đã qua giờ chốt hiện hành hoặc giờ chốt mới thì ngày đã/đang khóa,
            // đổi lúc này làm đơn nghỉ và điểm danh đã xử lý bị tính lại sai
            LocalDate today = LocalDate.now(clock);
            if (!history.isEmpty() && request.effectiveFrom().equals(today)) {
                LocalTime nowTime = LocalTime.now(clock);
                LocalTime currentCutoff = history.stream()
                        .filter(c -> !c.getEffectiveFrom().isAfter(today))
                        .max(java.util.Comparator.comparing(AttendanceCutoff::getEffectiveFrom)
                                .thenComparing(AttendanceCutoff::getId))
                        .map(AttendanceCutoff::getCutoffTime)
                        .orElse(time);
                LocalTime earliest = currentCutoff.isBefore(time) ? currentCutoff : time;
                if (!nowTime.isBefore(earliest)) {
                    throw GlobalException.of(ApiCode.CUTOFF_CHANGE_TOO_LATE);
                }
            }
            Optional<DailySchedule> known = scheduleAt(schoolYearId, request.effectiveFrom());
            attendanceCutoffRepository.saveAndFlush(AttendanceCutoff.create(
                            schoolYearId,
                            time,
                            request.effectiveFrom(),
                            request.note() == null ? "" : request.note().trim(),
                            currentUser.userId())
                    .withLatestArrival(latestArrival)
                    .withDailySchedule(
                            dropoffOpenFrom,
                            morningStart,
                            morningEnd,
                            afternoonStart,
                            pickupStart,
                            fullDayPickupFrom,
                            pickupEnd,
                            afternoonEnd));
            // OBS-31: báo PHT, GV, bếp đang phân công khi đổi giờ chốt (lần đặt đầu của năm không báo)
            if (!history.isEmpty()) {
                notifyCutoffChanged(year, time, request.effectiveFrom());
            }
            publishScheduleChange(year, request.effectiveFrom(), known);
            CutoffResponse response = toResponse(year);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public CutoffResponse cancelScheduledCutoff(CurrentUser currentUser, Long schoolYearId, LocalDate effectiveFrom) {
        String logPrefix =
                LOG_PREFIX + "|cancelScheduledCutoff|userId=" + currentUser.userId() + "|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            schoolConfigAccess.checkPrincipal(currentUser);
            SchoolYear year = findYear(schoolYearId);
            SchoolYearRules.checkOpen(year);
            List<AttendanceCutoff> history =
                    attendanceCutoffRepository.findAllBySchoolYearIdOrderByIdDesc(schoolYearId);
            List<AttendanceCutoff> scheduled = history.stream()
                    .filter(c -> c.getEffectiveFrom().equals(effectiveFrom))
                    .toList();
            // Hôm nay trở về trước đã áp dụng cho điểm danh và suất ăn
            if (scheduled.isEmpty() || !effectiveFrom.isAfter(LocalDate.now(clock))) {
                throw GlobalException.of(ApiCode.CUTOFF_NOT_SCHEDULED);
            }
            // Bỏ mốc sớm nhất sẽ để trống giờ chốt đầu năm học
            if (history.stream().noneMatch(c -> c.getEffectiveFrom().isBefore(effectiveFrom))) {
                throw GlobalException.of(ApiCode.CUTOFF_FIRST_NOT_CANCELLABLE);
            }
            Optional<DailySchedule> known = scheduleAt(schoolYearId, effectiveFrom);
            scheduled.forEach(c -> c.cancel(currentUser.userId(), clock.instant()));
            attendanceCutoffRepository.flush();
            notifyCutoffCancelled(year, effectiveFrom);
            publishScheduleChange(year, effectiveFrom, known);
            CutoffResponse response = toResponse(year);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    // OBS-31: phụ huynh chỉ được báo khi giờ của năm đang học thật sự đổi; lần đặt đầu và lần chỉ sửa ghi chú thì
    // không.
    // Module attendance nghe event vì organization không được gọi module child (MODULE_MAP).
    private void publishScheduleChange(SchoolYear year, LocalDate from, Optional<DailySchedule> known) {
        if (year.getStatus() != SchoolYearStatus.ACTIVE || known.isEmpty()) {
            return;
        }
        DailySchedule current = scheduleAt(year.getId(), from).orElseThrow();
        if (current.sameTimes(known.get())) {
            return;
        }
        // Đổi ngay ngày đầu năm thì không có ngày liền trước: so với giờ đã đặt trước đó
        DailySchedule before = scheduleAt(year.getId(), from.minusDays(1)).orElse(known.get());
        events.publishEvent(new DailyScheduleChangedEvent(from, before, current));
    }

    private Optional<DailySchedule> scheduleAt(Long schoolYearId, LocalDate date) {
        return attendanceCutoffRepository
                .findFirstBySchoolYearIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(schoolYearId, date)
                .map(AttendanceCutoffServiceImpl::toDailySchedule);
    }

    private static DailySchedule toDailySchedule(AttendanceCutoff c) {
        return new DailySchedule(
                c.getEffectiveFrom(),
                c.getDropoffOpenFrom(),
                c.getMorningStart(),
                c.getMorningEnd(),
                c.getAfternoonStart(),
                c.getLatestAfternoonArrival(),
                c.getPickupStart(),
                c.getFullDayPickupFrom(),
                c.getPickupEnd(),
                c.getAfternoonEnd(),
                c.getCutoffTime());
    }

    private void notifyCutoffCancelled(SchoolYear year, LocalDate from) {
        List<Long> campusIds = campusRepository.findYearCampusIds(year.getId());
        Set<Long> staff = staffAssignmentService.findActiveStaffUserIds(campusIds, LocalDate.now(clock));
        if (staff.isEmpty()) {
            return;
        }
        notificationService.notifyUsers(
                staff,
                NotificationType.CUTOFF_CHANGED,
                "Hủy lịch đổi giờ điểm danh và báo ăn",
                "Lịch đổi giờ chốt và lịch sinh hoạt từ ngày "
                        + DateTimeFormatter.ofPattern("dd/MM/yyyy").format(from) + " của năm học " + year.getName()
                        + " đã được hủy.",
                "/attendance",
                false);
    }

    private void notifyCutoffChanged(SchoolYear year, LocalTime time, LocalDate from) {
        LocalDate today = LocalDate.now(clock);
        List<Long> campusIds = campusRepository.findYearCampusIds(year.getId());
        Set<Long> staff = staffAssignmentService.findActiveStaffUserIds(campusIds, today);
        if (staff.isEmpty()) {
            return;
        }
        notificationService.notifyUsers(
                staff,
                NotificationType.CUTOFF_CHANGED,
                "Cập nhật giờ điểm danh và báo ăn",
                "Cấu hình giờ chốt điểm danh, báo ăn và lịch sinh hoạt năm học " + year.getName()
                        + " được cập nhật từ ngày "
                        + DateTimeFormatter.ofPattern("dd/MM/yyyy").format(from)
                        + ". Giờ chốt là " + time + ".",
                "/attendance",
                false);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DailySchedule> findDailySchedule(Long schoolYearId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|findDailySchedule|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            Optional<DailySchedule> schedule = scheduleAt(schoolYearId, date);
            log.info("{}|END", logPrefix);
            return schedule;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<DailySchedule> findNextDailySchedule(Long schoolYearId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|findNextDailySchedule|schoolYearId=" + schoolYearId + "|date=" + date;
        log.info("{}|START", logPrefix);
        try {
            Optional<DailySchedule> current = scheduleAt(schoolYearId, date);
            // Mỗi ngày áp dụng lấy dòng lưu sau cùng: danh sách đã xếp id giảm dần nên dòng đầu của mỗi ngày là đúng
            Map<LocalDate, DailySchedule> upcoming = new TreeMap<>();
            attendanceCutoffRepository.findAllBySchoolYearIdOrderByIdDesc(schoolYearId).stream()
                    .filter(c -> c.getEffectiveFrom().isAfter(date))
                    .forEach(c -> upcoming.putIfAbsent(c.getEffectiveFrom(), toDailySchedule(c)));
            Optional<DailySchedule> next = upcoming.values().stream()
                    .filter(s -> current.isEmpty() || !s.sameTimes(current.get()))
                    .findFirst();
            log.info("{}|END", logPrefix);
            return next;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalTime> findCutoffTime(Long schoolYearId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|findCutoffTime|schoolYearId=" + schoolYearId + "|date=" + date;
        log.info("{}|START", logPrefix);
        try {
            Optional<LocalTime> time = attendanceCutoffRepository
                    .findFirstBySchoolYearIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(
                            schoolYearId, date)
                    .map(AttendanceCutoff::getCutoffTime);
            log.info("{}|END", logPrefix);
            return time;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalTime> findAfternoonStart(Long schoolYearId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|findAfternoonStart|schoolYearId=" + schoolYearId + "|date=" + date;
        log.info("{}|START", logPrefix);
        try {
            Optional<LocalTime> time = attendanceCutoffRepository
                    .findFirstBySchoolYearIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(
                            schoolYearId, date)
                    .map(AttendanceCutoff::getAfternoonStart);
            log.info("{}|END", logPrefix);
            return time;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalTime> findDropoffOpenFrom(Long schoolYearId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|findDropoffOpenFrom|schoolYearId=" + schoolYearId + "|date=" + date;
        log.info("{}|START", logPrefix);
        try {
            Optional<LocalTime> time = attendanceCutoffRepository
                    .findFirstBySchoolYearIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(
                            schoolYearId, date)
                    .map(AttendanceCutoff::getDropoffOpenFrom);
            log.info("{}|END", logPrefix);
            return time;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalTime> findLatestAfternoonArrival(Long schoolYearId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|findLatestAfternoonArrival|schoolYearId=" + schoolYearId + "|date=" + date;
        log.info("{}|START", logPrefix);
        try {
            Optional<LocalTime> time = attendanceCutoffRepository
                    .findFirstBySchoolYearIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(
                            schoolYearId, date)
                    .map(AttendanceCutoff::getLatestAfternoonArrival);
            log.info("{}|END", logPrefix);
            return time;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<LocalTime> findFullDayPickupFrom(Long schoolYearId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|findFullDayPickupFrom|schoolYearId=" + schoolYearId + "|date=" + date;
        log.info("{}|START", logPrefix);
        try {
            Optional<LocalTime> time = attendanceCutoffRepository
                    .findFirstBySchoolYearIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(
                            schoolYearId, date)
                    .map(AttendanceCutoff::getFullDayPickupFrom);
            log.info("{}|END", logPrefix);
            return time;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private CutoffResponse toResponse(SchoolYear year) {
        List<AttendanceCutoff> rows = attendanceCutoffRepository.findAllBySchoolYearIdOrderByIdDesc(year.getId());
        Set<Long> userIds = rows.stream()
                .map(AttendanceCutoff::getCreatedBy)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> names = userIds.isEmpty()
                ? Map.of()
                : attendanceCutoffRepository.findUserNames(userIds).stream()
                        .collect(Collectors.toMap(
                                RoomRepository.UserName::getUserId, RoomRepository.UserName::getFullName));
        List<CutoffResponse.Entry> history = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            AttendanceCutoff row = rows.get(i);
            LocalTime previous = i + 1 < rows.size() ? rows.get(i + 1).getCutoffTime() : null;
            history.add(new CutoffResponse.Entry(
                    row.getId(),
                    row.getCutoffTime(),
                    row.getEffectiveFrom(),
                    previous,
                    row.getNote(),
                    row.getCreatedBy(),
                    row.getCreatedBy() == null ? null : names.get(row.getCreatedBy()),
                    row.getCreatedAt(),
                    row.getLatestAfternoonArrival(),
                    row.getDropoffOpenFrom(),
                    row.getMorningStart(),
                    row.getMorningEnd(),
                    row.getAfternoonStart(),
                    row.getPickupStart(),
                    row.getFullDayPickupFrom(),
                    row.getPickupEnd(),
                    row.getAfternoonEnd()));
        }
        LocalTime todayTime = attendanceCutoffRepository
                .findFirstBySchoolYearIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(
                        year.getId(), schoolConfigAccess.today())
                .map(AttendanceCutoff::getCutoffTime)
                .orElse(null);
        CutoffResponse.Setting setting = null;
        if (!history.isEmpty()) {
            CutoffResponse.Entry latest = history.getFirst();
            setting = new CutoffResponse.Setting(
                    year.getId(),
                    latest.time(),
                    latest.effectiveFrom(),
                    latest.note(),
                    latest.userId(),
                    latest.userName(),
                    latest.at(),
                    history,
                    latest.latestAfternoonArrival(),
                    latest.dropoffOpenFrom(),
                    latest.morningStart(),
                    latest.morningEnd(),
                    latest.afternoonStart(),
                    latest.pickupStart(),
                    latest.fullDayPickupFrom(),
                    latest.pickupEnd(),
                    latest.afternoonEnd());
        }
        return new CutoffResponse(
                new CutoffResponse.Year(
                        year.getId(), year.getName(), year.getStartDate(), year.getEndDate(), year.getStatus()),
                setting,
                todayTime);
    }

    private SchoolYear findYear(Long schoolYearId) {
        return schoolYearRepository
                .findById(schoolYearId)
                .orElseThrow(() -> GlobalException.of(ApiCode.SCHOOL_YEAR_NOT_FOUND));
    }

    private static LocalTime scheduleValue(LocalTime requested, LocalTime previous, LocalTime fallback) {
        LocalTime value = requested != null ? requested : previous == null ? fallback : previous;
        return value.withSecond(0).withNano(0);
    }
}
