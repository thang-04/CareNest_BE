package com.carenest.service.attendance.impl;

import com.carenest.dto.attendance.DailyHealthEntryResponse;
import com.carenest.dto.attendance.DailyHealthRequest;
import com.carenest.dto.attendance.DailyHealthResponse.Attention;
import com.carenest.dto.attendance.DailyHealthResponse.ChildDay;
import com.carenest.dto.attendance.DailyHealthResponse.ClassOption;
import com.carenest.dto.attendance.DailyHealthResponse.ClassRow;
import com.carenest.dto.attendance.DailyHealthResponse.DailyHealthContact;
import com.carenest.dto.attendance.DailyHealthResponse.Option;
import com.carenest.dto.attendance.DailyHealthResponse.Options;
import com.carenest.dto.attendance.DailyHealthResponse.Overview;
import com.carenest.dto.attendance.DailyHealthResponse.Totals;
import com.carenest.dto.child.ChildBriefResponse;
import com.carenest.dto.child.ClassChildResponse;
import com.carenest.dto.child.GuardianLinkResponse;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.entity.attendance.AttendanceRecord;
import com.carenest.entity.attendance.DailyHealthEntry;
import com.carenest.entity.attendance.PickupRecord;
import com.carenest.exception.GlobalException;
import com.carenest.repository.attendance.AttendanceRecordRepository;
import com.carenest.repository.attendance.DailyHealthEntryRepository;
import com.carenest.repository.attendance.PickupRecordRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.account.AccountService;
import com.carenest.service.attendance.DailyHealthService;
import com.carenest.service.child.ChildIntakeService;
import com.carenest.service.child.ChildService;
import com.carenest.service.child.EnrollmentService;
import com.carenest.service.child.GuardianChildLinkService;
import com.carenest.service.notification.NotificationService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.SchoolStructureService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.PhoneNumbers;
import com.carenest.utils.enums.AttendanceStatus;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.HealthAction;
import com.carenest.utils.enums.HealthObservation;
import com.carenest.utils.enums.HealthSymptom;
import com.carenest.utils.enums.NotificationType;
import com.carenest.utils.enums.Permission;
import com.carenest.utils.enums.PickupOutcome;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class DailyHealthServiceImpl implements DailyHealthService {
    private static final String LOG_PREFIX = "[DailyHealthServiceImpl]";

    private final DailyHealthEntryRepository entryRepository;
    private final AttendanceRecordRepository recordRepository;
    private final PickupRecordRepository pickupRepository;
    private final AttendanceDayRules rules;
    private final ClassroomService classroomService;
    private final EnrollmentService enrollmentService;
    private final ChildService childService;
    private final com.carenest.service.attendance.ChildClassHistoryService childClassHistoryService;
    private final ChildIntakeService childIntakeService;
    private final SchoolStructureService schoolStructureService;
    private final AccountService accountService;
    private final GuardianChildLinkService guardianChildLinkService;
    private final NotificationService notificationService;

    @Override
    @Transactional(readOnly = true)
    public ChildDay getClassChildHealth(CurrentUser currentUser, Long classId, Long childId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|getClassChildHealth|userId=" + currentUser.userId() + "|classId=" + classId
                + "|childId=" + childId;
        log.info("{}|START", logPrefix);
        try {
            LocalDate day = date == null ? rules.today() : date;
            ClassroomInfoResponse cls = classroomService
                    .findClassroomInfo(classId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_NOT_FOUND));
            // Người dạy thay xem đúng ngày trong đợt của mình (kể cả đợt đã hết, ngày được mở lại)
            if (!rules.canViewDay(currentUser, cls, day)) {
                throw GlobalException.of(ApiCode.CLASS_ACCESS_DENIED);
            }
            ClassChildResponse child = childInClass(cls.id(), childId, day);
            List<DailyHealthEntryResponse> entries =
                    toViews(entryRepository.findByChildIdAndDateOrderByRecordedAtDescIdDesc(childId, day).stream()
                            .filter(e -> e.getClassroomId().equals(cls.id()))
                            .toList());
            Instant handedOverAt = handedOverAt(childId, day);
            ChildDay result = new ChildDay(
                    cls.id(),
                    cls.name(),
                    child.id(),
                    child.fullName(),
                    day,
                    handedOverAt == null && canRecordFor(currentUser, cls, childId, day),
                    entries,
                    handedOverAt,
                    contacts(childId),
                    historyStatus(cls, childId),
                    handedOverAt == null && day.equals(rules.today()) && canMarkIn(currentUser, cls, day));
            log.info("{}|END", logPrefix);
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public DailyHealthEntryResponse markMistaken(CurrentUser currentUser, Long entryId, String reason) {
        String logPrefix = LOG_PREFIX + "|markMistaken|userId=" + currentUser.userId() + "|entryId=" + entryId;
        log.info("{}|START", logPrefix);
        try {
            DailyHealthEntry entry = entryRepository
                    .findForUpdate(entryId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.HEALTH_ENTRY_NOT_FOUND));
            ClassroomInfoResponse cls = classroomService
                    .findClassroomInfo(entry.getClassroomId())
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_NOT_FOUND));
            if (!canMarkIn(currentUser, cls, entry.getDate())) {
                throw GlobalException.of(ApiCode.CLASS_ACCESS_DENIED);
            }
            // HLT-22: chỉ trong ngày ghi và trước khi trả trẻ; ngày cũ được mở lại điểm danh cũng không
            if (!entry.getDate().equals(rules.today()) || handedOverAt(entry.getChildId(), entry.getDate()) != null) {
                throw GlobalException.of(ApiCode.HEALTH_MISTAKE_CLOSED);
            }
            if (entry.isMistaken()) {
                throw GlobalException.of(ApiCode.HEALTH_ENTRY_ALREADY_MISTAKEN);
            }
            entry.markMistaken(currentUser.userId(), reason.trim(), rules.now());
            if (entry.getObservation() == HealthObservation.NOTED) {
                notifyCorrection(entry.getChildId(), entry.getDate());
            }
            DailyHealthEntryResponse result = toViews(List.of(entry)).getFirst();
            log.info("{}|END", logPrefix);
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public DailyHealthEntryResponse addEntry(CurrentUser currentUser, DailyHealthRequest request) {
        String logPrefix = LOG_PREFIX + "|addEntry|userId=" + currentUser.userId() + "|classId=" + request.classId()
                + "|childId=" + request.childId();
        log.info("{}|START", logPrefix);
        try {
            // Gửi lặp cùng requestId ⇒ trả lại lần đã lưu, không tạo dòng mới
            entryRepository.lockRequest(currentUser.userId(), request.requestId());
            var previous = entryRepository.findByRecordedByAndRequestId(currentUser.userId(), request.requestId());
            if (previous.isPresent()) {
                DailyHealthEntryResponse same = toViews(List.of(previous.get())).getFirst();
                log.info("{}|END", logPrefix);
                return same;
            }
            ClassroomInfoResponse cls = classroomService
                    .findClassroomInfo(request.classId())
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_NOT_FOUND));
            if (!currentUser.hasPermission(Permission.DAILY_HEALTH_RECORD)
                    || !rules.canRecordDay(currentUser, cls, request.date())) {
                throw GlobalException.of(ApiCode.CLASS_ACCESS_DENIED);
            }
            if (cls.yearStatus() != SchoolYearStatus.ACTIVE) {
                throw GlobalException.of(ApiCode.HEALTH_YEAR_NOT_ACTIVE);
            }
            ClassChildResponse child = childInClass(cls.id(), request.childId(), request.date());
            // HLT-15: ghi cả sau giờ chốt, khóa khi hết ngày; ngày cũ đang được mở lại điểm danh (ATT-08) thì ghi được
            if (!writableDay(cls.id(), request.date())) {
                throw GlobalException.of(ApiCode.HEALTH_TODAY_ONLY);
            }
            if (pickupRepository.existsByChildIdAndDateAndOutcome(
                    request.childId(), request.date(), PickupOutcome.HANDED_OVER)) {
                throw GlobalException.of(ApiCode.HEALTH_CHILD_PICKED_UP);
            }
            if (!isPresent(request.childId(), cls.id(), request.date())) {
                throw GlobalException.of(ApiCode.HEALTH_CHILD_NOT_PRESENT);
            }
            boolean noted = request.observation() == HealthObservation.NOTED;
            List<HealthSymptom> symptoms = noted ? distinct(request.symptoms()) : List.of();
            List<HealthAction> actions = distinct(request.actions());
            String note = request.note() == null ? "" : request.note().trim();
            if (noted && symptoms.isEmpty() && note.isEmpty()) {
                throw GlobalException.of(ApiCode.HEALTH_NOTE_REQUIRED);
            }
            if (!noted && !actions.isEmpty()) {
                throw GlobalException.of(ApiCode.HEALTH_ACTIONS_NOT_ALLOWED);
            }
            DailyHealthRequest.Referral referral = actions.contains(HealthAction.REFERRAL) ? request.referral() : null;
            if (actions.contains(HealthAction.REFERRAL)
                    && (referral == null || blank(referral.place()) || referral.time() == null)) {
                throw GlobalException.of(ApiCode.HEALTH_REFERRAL_INCOMPLETE);
            }
            String escortPhone = referral == null || blank(referral.escortPhone())
                    ? null
                    : PhoneNumbers.normalize(referral.escortPhone())
                            .orElseThrow(() -> GlobalException.of(ApiCode.PHONE_NUMBER_INVALID));
            // Báo phụ huynh một lần mỗi ngày: lần ghi "cần lưu ý" đầu tiên của trẻ trong ngày
            boolean firstNoted = noted
                    && entryRepository
                            .findByChildIdAndDateOrderByRecordedAtDescIdDesc(request.childId(), request.date())
                            .stream()
                            .noneMatch(e -> !e.isMistaken() && e.getObservation() == HealthObservation.NOTED);
            DailyHealthEntry entry = entryRepository.save(DailyHealthEntry.builder()
                    .requestId(request.requestId())
                    .childId(request.childId())
                    .classroomId(cls.id())
                    .campusId(cls.campusId())
                    .date(request.date())
                    .temperature(request.temperature())
                    .observation(request.observation())
                    .symptoms(symptoms)
                    .note(note)
                    .actions(actions)
                    .referralPlace(referral == null ? null : referral.place().trim())
                    .referralTime(referral == null ? null : referral.time())
                    .referralEscort(
                            referral == null || blank(referral.escort())
                                    ? null
                                    : referral.escort().trim())
                    .referralEscortPhone(escortPhone)
                    .recordedBy(currentUser.userId())
                    .recordedAt(rules.now())
                    .build());
            if (firstNoted) {
                // HLT-14: có biểu hiện ⇒ báo phụ huynh ngay; câu chữ không chứa triệu chứng, banner chỉ câu chung
                notificationService.notifyEvent(
                        guardianChildLinkService.findLinksOfChild(request.childId()).stream()
                                .map(GuardianLinkResponse::userId)
                                .toList(),
                        NotificationType.DAILY_HEALTH_NOTED,
                        Map.of(
                                "tenTre",
                                "Bé " + child.fullName(),
                                "ngay",
                                DateTimeFormatter.ofPattern("dd/MM/yyyy").format(request.date())),
                        request.childId());
            }
            DailyHealthEntryResponse saved = toViews(List.of(entry)).getFirst();
            log.info("{}|END", logPrefix);
            return saved;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Overview getOverview(
            CurrentUser currentUser, LocalDate date, Long schoolYearId, Long campusId, Long ageGroupId, Long classId) {
        String logPrefix = LOG_PREFIX + "|getOverview|userId=" + currentUser.userId() + "|campusId=" + campusId;
        log.info("{}|START", logPrefix);
        try {
            checkLeader(currentUser);
            if (date == null) {
                throw GlobalException.of(ApiCode.REQUIRED_FIELD_MISSING, "ngày");
            }
            if (campusId != null && !rules.canReadCampus(currentUser, campusId)) {
                throw GlobalException.of(ApiCode.CAMPUS_ACCESS_DENIED);
            }
            List<ClassroomInfoResponse> scoped = classroomService.findYearClassrooms(schoolYearId).stream()
                    .filter(c -> campusId == null || c.campusId().equals(campusId))
                    .filter(c -> rules.canView(currentUser, c))
                    .toList();
            Set<Long> scopedAgeGroups =
                    scoped.stream().map(ClassroomInfoResponse::ageGroupId).collect(Collectors.toSet());
            Options options = new Options(
                    schoolStructureService.findAgeGroups().stream()
                            .filter(g -> scopedAgeGroups.contains(g.id()))
                            .map(g -> new Option(g.id(), g.name()))
                            .toList(),
                    scoped.stream()
                            .map(c -> new ClassOption(c.id(), c.name(), c.ageGroupId(), c.campusId()))
                            .toList());
            List<ClassroomInfoResponse> classes = scoped.stream()
                    .filter(c -> ageGroupId == null || ageGroupId.equals(c.ageGroupId()))
                    .filter(c -> classId == null || classId.equals(c.id()))
                    .toList();
            List<Long> classIds =
                    classes.stream().map(ClassroomInfoResponse::id).toList();
            Map<Long, List<AttendanceRecord>> presentByClass =
                    recordRepository.findByClassroomIdInAndDate(classIds, date).stream()
                            .filter(r -> r.getStatus() == AttendanceStatus.PRESENT)
                            .collect(Collectors.groupingBy(AttendanceRecord::getClassroomId));
            List<DailyHealthEntryResponse> dayEntries = toViews(
                    entryRepository.findByClassroomIdInAndDateOrderByRecordedAtDescIdDesc(classIds, date).stream()
                            .filter(e -> !e.isMistaken())
                            .toList());
            Map<Long, Set<Long>> childrenByClass = enrollmentService.findChildIdsInClassrooms(classIds, date);
            Set<Long> childIds = childrenByClass.values().stream()
                    .flatMap(Collection::stream)
                    .collect(Collectors.toSet());
            Map<Long, ChildBriefResponse> children = childService.findChildBriefs(childIds);
            LocalDate statusDate = classes.isEmpty()
                            || !rules.today().isAfter(classes.getFirst().yearEnd())
                    ? rules.today()
                    : classes.getFirst().yearEnd();
            Map<Long, Map<Long, String>> historyByClass =
                    childClassHistoryService.statusesByClass(childrenByClass, statusDate);

            int[] totals = new int[3];
            List<ClassRow> rows = new ArrayList<>();
            List<Attention> attention = new ArrayList<>();
            for (ClassroomInfoResponse cls : classes) {
                Set<Long> classChildIds = childrenByClass.getOrDefault(cls.id(), Set.of());
                Set<Long> present = presentByClass.getOrDefault(cls.id(), List.of()).stream()
                        .map(AttendanceRecord::getChildId)
                        .collect(Collectors.toSet());
                // Lần mới nhất của mỗi trẻ (dayEntries đã sắp mới nhất trước)
                Map<Long, List<DailyHealthEntryResponse>> byChild = new LinkedHashMap<>();
                dayEntries.stream()
                        .filter(e -> e.classId().equals(cls.id()))
                        .forEach(e -> byChild.computeIfAbsent(e.childId(), k -> new ArrayList<>())
                                .add(e));
                int checked =
                        (int) present.stream().filter(byChild::containsKey).count();
                int noted = 0;
                var history = historyByClass.getOrDefault(cls.id(), Map.of());
                for (Map.Entry<Long, List<DailyHealthEntryResponse>> e : byChild.entrySet()) {
                    DailyHealthEntryResponse latest = e.getValue().getFirst();
                    // Sức khỏe đầu ngày chỉ đo khi trẻ có mặt (Cần chốt 04/11/2026): trẻ đổi sang vắng sau khi ghi thì
                    // không tính vào "cần chú ý"
                    if (latest.observation() != HealthObservation.NOTED || !present.contains(e.getKey())) {
                        continue;
                    }
                    noted++;
                    ChildBriefResponse child = children.get(e.getKey());
                    List<DailyHealthEntryResponse> readings = new ArrayList<>(e.getValue());
                    Collections.reverse(readings);
                    attention.add(new Attention(
                            e.getKey(),
                            child == null ? null : child.fullName(),
                            cls.id(),
                            cls.name(),
                            cls.campusId(),
                            latest,
                            readings,
                            history.get(e.getKey())));
                }
                totals[0] += present.size();
                totals[1] += checked;
                totals[2] += noted;
                rows.add(new ClassRow(
                        cls.id(), cls.name(), cls.campusId(), classChildIds.size(), present.size(), checked, noted));
            }
            attention.sort(Comparator.comparing((Attention a) -> a.latest().recordedAt())
                    .reversed());
            Overview overview = new Overview(
                    date,
                    campusId,
                    rules.isSchoolDay(date),
                    options,
                    // Chưa có module thông báo phụ huynh ⇒ notified = 0
                    new Totals(totals[0], totals[1], totals[2], 0),
                    rows,
                    attention);
            log.info("{}|END", logPrefix);
            return overview;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ChildDay getChildHistory(CurrentUser currentUser, Long childId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|getChildHistory|userId=" + currentUser.userId() + "|childId=" + childId;
        log.info("{}|START", logPrefix);
        try {
            checkLeader(currentUser);
            if (date == null) {
                throw GlobalException.of(ApiCode.REQUIRED_FIELD_MISSING, "ngày");
            }
            List<DailyHealthEntry> entries =
                    entryRepository.findByChildIdAndDateOrderByRecordedAtDescIdDesc(childId, date);
            Long classId = entries.isEmpty()
                    ? enrollmentService.findActiveClassroomIds(childId, date).stream()
                            .findFirst()
                            .orElseThrow(() -> GlobalException.of(ApiCode.CHILD_NOT_FOUND))
                    : entries.getFirst().getClassroomId();
            ClassroomInfoResponse cls = viewableClass(currentUser, classId);
            String childName = enrollmentService.findChildrenInClassroom(classId, date).stream()
                    .filter(c -> c.id().equals(childId))
                    .map(ClassChildResponse::fullName)
                    .findFirst()
                    .orElse(null);
            ChildDay result = new ChildDay(
                    cls.id(),
                    cls.name(),
                    childId,
                    childName,
                    date,
                    false,
                    toViews(entries),
                    handedOverAt(childId, date),
                    contacts(childId),
                    historyStatus(cls, childId),
                    false);
            log.info("{}|END", logPrefix);
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private static void checkLeader(CurrentUser user) {
        if (!user.hasRole(CareNestRole.PRINCIPAL) && !user.hasRole(CareNestRole.VICE_PRINCIPAL)) {
            throw GlobalException.of(ApiCode.HEALTH_OVERVIEW_ACCESS_DENIED);
        }
    }

    private ClassroomInfoResponse viewableClass(CurrentUser user, Long classId) {
        ClassroomInfoResponse cls = classroomService
                .findClassroomInfo(classId)
                .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_NOT_FOUND));
        if (!rules.canView(user, cls)) {
            throw GlobalException.of(ApiCode.CLASS_ACCESS_DENIED);
        }
        return cls;
    }

    private ClassChildResponse childInClass(Long classId, Long childId, LocalDate date) {
        return enrollmentService.findChildrenInClassroom(classId, date).stream()
                .filter(c -> c.id().equals(childId))
                .findFirst()
                .orElseThrow(() -> GlobalException.of(ApiCode.CHILD_NOT_IN_CLASS));
    }

    private Instant handedOverAt(Long childId, LocalDate date) {
        return pickupRepository.findByChildIdInAndDateOrderByRecordedAtAscIdAsc(List.of(childId), date).stream()
                .filter(PickupRecord::isHandedOver)
                .map(PickupRecord::getHandedOverAt)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private String historyStatus(ClassroomInfoResponse cls, Long childId) {
        return childClassHistoryService
                .statuses(
                        cls.id(),
                        List.of(childId),
                        rules.today().isAfter(cls.yearEnd()) ? cls.yearEnd() : rules.today())
                .get(childId);
    }

    private List<DailyHealthContact> contacts(Long childId) {
        return childIntakeService.findGuardianContacts(childId).stream()
                .map(c -> new DailyHealthContact(c.fullName(), c.relationship(), c.phone()))
                .toList();
    }

    private boolean writableDay(Long classId, LocalDate date) {
        LocalDate today = rules.today();
        return date.equals(today)
                || (date.isBefore(today) && rules.activeUnlock(classId, date).isPresent());
    }

    // HLT-15 (Cần chốt 14/11/2026): sức khỏe "cần lưu ý" báo phụ huynh đã liên kết; nội dung xem trong App, không đưa
    // triệu chứng vào thông báo
    private void notifyGuardians(Long childId, LocalDate date) {
        List<Long> guardians = guardianChildLinkService.findLinksOfChild(childId).stream()
                .map(GuardianLinkResponse::userId)
                .toList();
        if (guardians.isEmpty()) {
            return;
        }
        notificationService.notifyUsers(
                guardians,
                NotificationType.DAILY_HEALTH_NOTED,
                "Sức khỏe của bé cần lưu ý",
                "Cô giáo ghi nhận sức khỏe của bé ngày "
                        + DateTimeFormatter.ofPattern("dd/MM/yyyy").format(date)
                        + " cần lưu ý. Mở ứng dụng để xem chi tiết.",
                childId);
    }

    // Thông báo đính chính không chứa triệu chứng, cùng nguyên tắc với thông báo "cần lưu ý"
    private void notifyCorrection(Long childId, LocalDate date) {
        List<Long> guardians = guardianChildLinkService.findLinksOfChild(childId).stream()
                .map(GuardianLinkResponse::userId)
                .toList();
        if (guardians.isEmpty()) {
            return;
        }
        notificationService.notifyUsers(
                guardians,
                NotificationType.DAILY_HEALTH_NOTED,
                "Đính chính ghi nhận sức khỏe của bé",
                "Một ghi nhận sức khỏe của bé ngày "
                        + DateTimeFormatter.ofPattern("dd/MM/yyyy").format(date)
                        + " là ghi nhầm. Mở ứng dụng để xem thông tin hiện tại.",
                childId);
    }

    // Mọi giáo viên được ghi sức khỏe của lớp ngày đó, không riêng người đã ghi
    private boolean canMarkIn(CurrentUser user, ClassroomInfoResponse cls, LocalDate date) {
        return cls.yearStatus() == SchoolYearStatus.ACTIVE
                && user.hasPermission(Permission.DAILY_HEALTH_RECORD)
                && rules.canRecordDay(user, cls, date);
    }

    private boolean isPresent(Long childId, Long classId, LocalDate date) {
        return recordRepository.findByChildIdInAndDate(List.of(childId), date).stream()
                .anyMatch(r -> r.getClassroomId().equals(classId) && r.getStatus() == AttendanceStatus.PRESENT);
    }

    private boolean canRecordFor(CurrentUser user, ClassroomInfoResponse cls, Long childId, LocalDate date) {
        return cls.yearStatus() == SchoolYearStatus.ACTIVE
                && writableDay(cls.id(), date)
                && user.hasPermission(Permission.DAILY_HEALTH_RECORD)
                && rules.canRecordDay(user, cls, date)
                && isPresent(childId, cls.id(), date);
    }

    private List<DailyHealthEntryResponse> toViews(List<DailyHealthEntry> entries) {
        Map<Long, String> names = accountService.findFullNames(entries.stream()
                .flatMap(e -> Stream.of(e.getRecordedBy(), e.getMistakenBy()))
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        return entries.stream()
                .map(e -> new DailyHealthEntryResponse(
                        e.getId(),
                        e.getRequestId(),
                        e.getClassroomId(),
                        e.getChildId(),
                        e.getDate(),
                        e.getTemperature(),
                        e.getObservation(),
                        e.getSymptoms(),
                        e.getNote(),
                        e.getActions(),
                        e.getReferralPlace() == null
                                ? null
                                : new DailyHealthEntryResponse.Referral(
                                        e.getReferralPlace(),
                                        e.getReferralTime(),
                                        e.getReferralEscort(),
                                        e.getReferralEscortPhone()),
                        e.getNotificationStatus(),
                        e.getRecordedBy(),
                        names.get(e.getRecordedBy()),
                        e.getRecordedAt(),
                        e.isMistaken()
                                ? new DailyHealthEntryResponse.Mistake(
                                        e.getMistakenBy(),
                                        names.get(e.getMistakenBy()),
                                        e.getMistakenAt(),
                                        e.getMistakenReason())
                                : null))
                .toList();
    }

    private static <E extends Enum<E>> List<E> distinct(List<E> values) {
        return values == null
                ? List.of()
                : values.stream().filter(Objects::nonNull).distinct().sorted().toList();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChildDaySigns> findLatestDaySigns(Collection<Long> childIds, LocalDate from, LocalDate to) {
        String logPrefix = LOG_PREFIX + "|findLatestDaySigns|children=" + childIds.size();
        log.info("{}|START", logPrefix);
        try {
            // Danh sách xếp mới nhất trước: lấy lần ghi nhận đầu tiên của mỗi trẻ / ngày
            Map<String, ChildDaySigns> latest = new LinkedHashMap<>();
            if (!childIds.isEmpty()) {
                entryRepository.findByChildIdInAndDateBetweenOrderByRecordedAtDescIdDesc(childIds, from, to).stream()
                        .filter(e -> !e.isMistaken())
                        .forEach(e -> latest.putIfAbsent(
                                e.getChildId() + "|" + e.getDate(),
                                new ChildDaySigns(
                                        e.getChildId(),
                                        e.getDate(),
                                        e.getObservation() == HealthObservation.NOTED ? e.getSymptoms() : List.of(),
                                        e.getNote())));
            }
            List<ChildDaySigns> result = List.copyOf(latest.values());
            log.info("{}|count={}|END", logPrefix, result.size());
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChildHealthEntry> findDayEntries(Collection<Long> childIds, LocalDate from, LocalDate to) {
        String logPrefix = LOG_PREFIX + "|findDayEntries|children=" + childIds.size();
        log.info("{}|START", logPrefix);
        try {
            List<ChildHealthEntry> result = new ArrayList<>();
            if (!childIds.isEmpty()) {
                entryRepository.findByChildIdInAndDateBetweenOrderByRecordedAtDescIdDesc(childIds, from, to).stream()
                        .filter(e -> !e.isMistaken())
                        .forEach(e -> result.add(new ChildHealthEntry(
                                e.getChildId(),
                                e.getClassroomId(),
                                e.getDate(),
                                e.getTemperature(),
                                e.getObservation() == HealthObservation.NOTED ? e.getSymptoms() : List.of(),
                                e.getNote(),
                                e.getRecordedBy(),
                                e.getRecordedAt())));
                Collections.reverse(result);
            }
            log.info("{}|count={}|END", logPrefix, result.size());
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }
}
