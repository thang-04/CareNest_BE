package com.carenest.service.observation.impl;

import com.carenest.dto.child.ClassChildResponse;
import com.carenest.dto.observation.EvaluationDtos.ChildRef;
import com.carenest.dto.observation.EvaluationDtos.ClassRef;
import com.carenest.dto.observation.EvaluationDtos.DateRange;
import com.carenest.dto.observation.EvaluationDtos.DevelopmentChildRow;
import com.carenest.dto.observation.EvaluationDtos.DevelopmentResponse;
import com.carenest.dto.observation.EvaluationDtos.DevelopmentWeek;
import com.carenest.dto.observation.EvaluationDtos.Draft;
import com.carenest.dto.observation.EvaluationDtos.EvaluationDay;
import com.carenest.dto.observation.EvaluationDtos.EvaluationDetailResponse;
import com.carenest.dto.observation.EvaluationDtos.EvaluationRow;
import com.carenest.dto.observation.EvaluationDtos.EventRow;
import com.carenest.dto.observation.EvaluationDtos.ProgramCompletionResponse;
import com.carenest.dto.observation.EvaluationDtos.ProgramRow;
import com.carenest.dto.observation.EvaluationDtos.ProgramTotals;
import com.carenest.dto.observation.EvaluationDtos.SummaryInfo;
import com.carenest.dto.observation.EvaluationDtos.TicketRef;
import com.carenest.dto.observation.YearEndSheetDtos.YearEndSheetRequest;
import com.carenest.dto.organization.AgeGroupDetailResponse;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.dto.organization.SchoolYearDetailResponse;
import com.carenest.entity.observation.BehaviourTicket;
import com.carenest.entity.observation.ChildEvaluation;
import com.carenest.entity.observation.ChildEvaluationEvent;
import com.carenest.entity.observation.DailyObservation;
import com.carenest.entity.observation.EvaluationRevision;
import com.carenest.exception.GlobalException;
import com.carenest.repository.observation.BehaviourTicketRepository;
import com.carenest.repository.observation.ChildEvaluationEventRepository;
import com.carenest.repository.observation.ChildEvaluationRepository;
import com.carenest.repository.observation.DailyObservationRepository;
import com.carenest.repository.observation.EvaluationRevisionRepository;
import com.carenest.repository.observation.RewardListItemRepository;
import com.carenest.repository.observation.RewardListRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.account.AccountService;
import com.carenest.service.child.EnrollmentService;
import com.carenest.service.observation.ChildEvaluationService;
import com.carenest.service.observation.EvaluationDeadlineService;
import com.carenest.service.observation.YearEndSheetService;
import com.carenest.service.organization.AgeGroupService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.EvaluationAction;
import com.carenest.utils.enums.EvaluationDraftSource;
import com.carenest.utils.enums.EvaluationLockKind;
import com.carenest.utils.enums.EvaluationPeriodType;
import com.carenest.utils.enums.EvaluationStatus;
import com.carenest.utils.enums.Permission;
import com.carenest.utils.enums.SchoolYearStatus;
import java.text.Collator;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class ChildEvaluationServiceImpl implements ChildEvaluationService {

    private static final String LOG_PREFIX = "[ChildEvaluationServiceImpl]";
    // Như FE validateEvaluationContent
    static final int CONTENT_MIN = 30;
    static final int CONTENT_MAX = 3000;
    // Lớp 5–6 tuổi: nhóm tuổi từ 60 tháng (sổ chỉ đạo chuyên môn mục 8)
    static final int PROGRAM_AGE_FROM_MONTHS = 60;
    // Hồ sơ phát triển: tối đa hơn một năm học
    static final int DEVELOPMENT_MAX_DAYS = 400;
    private static final DateTimeFormatter MONTH_TEXT = DateTimeFormatter.ofPattern("MM/yyyy");

    private final ObservationDayRules rules;
    private final ClassroomService classroomService;
    private final SchoolYearService schoolYearService;
    private final AgeGroupService ageGroupService;
    private final EnrollmentService enrollmentService;
    private final com.carenest.service.attendance.ChildClassHistoryService childClassHistoryService;
    private final AccountService accountService;
    private final EvaluationSources sources;
    private final ChildEvaluationRepository evaluationRepository;
    private final ChildEvaluationEventRepository eventRepository;
    private final DailyObservationRepository observationRepository;
    private final BehaviourTicketRepository ticketRepository;
    private final YearEndSheetService yearEndSheetService;
    private final EvaluationNotifier evaluationNotifier;
    private final EvaluationDeadlineService evaluationDeadlineService;
    private final AiPeriodCommentDraftGenerator aiDraftGenerator;
    private final PeriodCommentFactsBuilder factsBuilder;
    private final RewardListRepository rewardListRepository;
    private final RewardListItemRepository rewardItemRepository;
    private final EvaluationRevisionRepository revisionRepository;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public List<EvaluationRow> list(
            CurrentUser currentUser,
            EvaluationPeriodType periodType,
            Long schoolYearId,
            Long classId,
            LocalDate month) {
        EvaluationPeriodType type = periodType == null ? EvaluationPeriodType.MONTH : periodType;
        String logPrefix =
                LOG_PREFIX + "|list|userId=" + currentUser.userId() + "|type=" + type + "|classId=" + classId;
        log.info("{}|START", logPrefix);
        try {
            List<ClassroomInfoResponse> years = classroomService.findYearClassrooms(schoolYearId);
            Set<Long> ledGroups = type == EvaluationPeriodType.YEAR
                    ? rules.teamLeaderAgeGroupIds(currentUser, schoolYearId)
                    : Set.of();
            List<ClassroomInfoResponse> visible = years.stream()
                    .filter(c -> teaches(currentUser, c)
                            || rules.readsCampus(currentUser, c.campusId())
                            || leads(ledGroups, c))
                    .filter(c -> classId == null || classId.equals(c.id()))
                    .toList();
            if (classId != null && visible.isEmpty()) {
                throw GlobalException.of(ApiCode.EVALUATION_VIEW_FORBIDDEN);
            }
            if (month != null && !years.isEmpty()) {
                checkMonth(month, years.getFirst());
            }
            for (ClassroomInfoResponse cls : visible.stream()
                    .sorted(Comparator.comparing(ClassroomInfoResponse::id))
                    .toList()) {
                // Chỉ GV đang dạy lớp mở danh sách mới tạo bản nháp kỳ đã kết thúc; BGH, tổ trưởng chỉ xem bản đã xác
                // nhận
                // nên lượt xem của họ không ghi DB, không khóa lớp
                // Chỉ quyền ghi mới tạo nháp: người chỉ có ASSESSMENT_VIEW mở danh sách không ghi DB
                if (type == EvaluationPeriodType.YEAR
                        && cls.yearStatus() == SchoolYearStatus.ACTIVE
                        && currentUser.hasPermission(Permission.ASSESSMENT_RECORD)
                        && (rules.canRecordPeriod(currentUser, cls)
                                || (type == EvaluationPeriodType.YEAR && rules.finishesYearEnd(currentUser, cls)))) {
                    ensureDrafts(currentUser, cls);
                }
            }
            Map<Long, ClassroomInfoResponse> byId =
                    visible.stream().collect(Collectors.toMap(ClassroomInfoResponse::id, c -> c));
            // Quyền dạy tính theo lớp, không theo từng bản đánh giá
            Map<Long, Boolean> teachingByClass = new HashMap<>();
            List<ChildEvaluation> evaluations = byId.isEmpty()
                    ? List.of()
                    : evaluationRepository.findByClassroomIdInAndPeriodType(byId.keySet(), type).stream()
                            .filter(e -> teachesCached(teachingByClass, currentUser, byId.get(e.getClassroomId()))
                                    || e.isConfirmed())
                            .filter(e -> month == null
                                    || YearMonth.from(e.getPeriodStart()).equals(YearMonth.from(month)))
                            .toList();
            List<EvaluationRow> rows = toRows(currentUser, evaluations, byId, false);
            log.info("{}|rows={}|END", logPrefix, rows.size());
            return rows;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public EvaluationDetailResponse get(CurrentUser currentUser, Long id) {
        String logPrefix = LOG_PREFIX + "|get|userId=" + currentUser.userId() + "|id=" + id;
        log.info("{}|START", logPrefix);
        try {
            ChildEvaluation ev = find(id);
            ClassroomInfoResponse cls = rules.findClass(ev.getClassroomId());
            boolean teacher = teaches(currentUser, cls);
            if (!teacher
                    && !(ev.isConfirmed()
                            && (rules.readsCampus(currentUser, cls.campusId())
                                    || canReadChildHistory(currentUser, ev.getChildId())
                                    || leadsYearEnd(currentUser, ev, cls)))) {
                throw GlobalException.of(ApiCode.EVALUATION_VIEW_FORBIDDEN);
            }
            boolean year = ev.getPeriodType() == EvaluationPeriodType.YEAR;
            LocalDate to = minDate(ev.getPeriodEnd(), rules.today());
            EvaluationSources.ChildData data = sources.load(
                            cls, List.of(ev.getChildId()), ev.getPeriodStart(), to, !year)
                    .getOrDefault(ev.getChildId(), null);
            ClassChildResponse child = childOf(ev);
            // Học kỳ, cuối năm: kèm các đánh giá tháng đã xác nhận trong kỳ để GV viết nhận xét chung
            List<EvaluationRow> monthly = ev.getPeriodType() != EvaluationPeriodType.MONTH
                    ? toRows(
                            currentUser,
                            evaluationRepository
                                    .findByChildIdAndPeriodTypeAndStatusAndPeriodStartBetweenOrderByPeriodStartAsc(
                                            ev.getChildId(),
                                            EvaluationPeriodType.MONTH,
                                            EvaluationStatus.CONFIRMED,
                                            ev.getPeriodStart(),
                                            ev.getPeriodEnd())
                                    .stream()
                                    .filter(e -> e.getClassroomId().equals(cls.id()))
                                    .toList(),
                            Map.of(cls.id(), cls),
                            false)
                    : List.of();
            EvaluationRow row = toRows(currentUser, List.of(ev), Map.of(cls.id(), cls), true)
                    .getFirst();
            int observed = data == null ? 0 : data.structured().observedDays();
            log.info("{}|END", logPrefix);
            return new EvaluationDetailResponse(
                    row,
                    new ChildRef(
                            ev.getChildId(),
                            child == null ? null : child.fullName(),
                            child == null ? null : child.dateOfBirth(),
                            row.historyStatus()),
                    new ClassRef(
                            cls.id(),
                            cls.name(),
                            cls.campusId(),
                            teacher,
                            cls.yearStatus() == SchoolYearStatus.ACTIVE
                                    && rules.canRecordPeriod(currentUser, cls)
                                    && row.historyStatus() == null
                                    && (!year || yearEndOpen(currentUser, cls)),
                            rules.isHomeroom(currentUser, cls)),
                    data == null ? List.of() : data.days(),
                    cls.mealSessions(),
                    monthly,
                    new SummaryInfo(
                            data == null ? null : data.structured(),
                            data == null ? 0 : data.presentDays(),
                            observed,
                            observed));
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional
    public EvaluationRow saveContent(CurrentUser currentUser, Long id, String content) {
        String logPrefix = LOG_PREFIX + "|saveContent|userId=" + currentUser.userId() + "|id=" + id;
        log.info("{}|START", logPrefix);
        try {
            ChildEvaluation ev = find(id);
            ClassroomInfoResponse cls = checkEditable(currentUser, ev);
            String text = checkContent(content);
            ev.edit(text);
            evaluationRepository.saveAndFlush(ev);
            eventRepository.save(
                    ChildEvaluationEvent.of(ev.getId(), EvaluationAction.EDITED, currentUser.userId(), rules.now()));
            log.info("{}|END", logPrefix);
            return toRows(currentUser, List.of(ev), Map.of(cls.id(), cls), true).getFirst();
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional
    public EvaluationRow confirm(CurrentUser currentUser, Long id, String content) {
        return confirm(currentUser, id, content, null, null);
    }

    @Override
    @Transactional
    public EvaluationRow confirm(
            CurrentUser currentUser, Long id, String content, Boolean programCompleted, YearEndSheetRequest sheet) {
        String logPrefix = LOG_PREFIX + "|confirm|userId=" + currentUser.userId() + "|id=" + id;
        log.info("{}|START", logPrefix);
        try {
            ChildEvaluation ev = find(id);
            // Bản đã xác nhận: mở lại trong cùng giao dịch rồi kiểm như bản chưa xác nhận (hạn, quyền); lỗi thì hoàn
            // tác
            if (ev.isConfirmed() && ev.getPeriodType() == EvaluationPeriodType.YEAR) {
                revise(currentUser, ev, programCompleted);
            }
            ClassroomInfoResponse cls = checkEditable(currentUser, ev);
            if (programCompleted != null && programApplicable(ev, cls, ageFromMonths())) {
                ev.markProgram(programCompleted);
            }
            if (sheet != null) {
                yearEndSheetService.save(currentUser, ev.getId(), sheet);
            }
            if (!rules.isHomeroom(currentUser, cls)) {
                throw GlobalException.of(ApiCode.CONFIRM_HOMEROOM_ONLY);
            }
            String text = checkContent(content);
            if (ev.getPeriodType() == EvaluationPeriodType.YEAR && !yearEndOpen(currentUser, cls)) {
                throw GlobalException.of(ApiCode.YEAR_END_NOT_OPEN);
            }
            if (programApplicable(ev, cls, ageFromMonths()) && ev.getProgramCompleted() == null) {
                throw GlobalException.of(ApiCode.EVALUATION_PROGRAM_REQUIRED);
            }
            Instant at = rules.now();
            // Cuối năm: chốt phiếu đánh giá sự phát triển (OBS-28) trước khi đổi trạng thái
            yearEndSheetService.checkConfirmable(ev);
            yearEndSheetService.freeze(ev);
            ev.confirm(text, currentUser.userId(), at);
            evaluationRepository.saveAndFlush(ev);
            eventRepository.save(
                    ChildEvaluationEvent.of(ev.getId(), EvaluationAction.CONFIRMED, currentUser.userId(), at));
            evaluationNotifier.childEvaluationConfirmed(ev.getChildId());
            log.info("{}|END", logPrefix);
            return toRows(currentUser, List.of(ev), Map.of(cls.id(), cls), true).getFirst();
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional
    public EvaluationRow redraft(CurrentUser currentUser, Long id, boolean ai) {
        String logPrefix = LOG_PREFIX + "|redraft|userId=" + currentUser.userId() + "|id=" + id + "|ai=" + ai;
        log.info("{}|START", logPrefix);
        try {
            ChildEvaluation ev = find(id);
            ClassroomInfoResponse cls = checkEditable(currentUser, ev);
            Instant at = rules.now();
            DraftResult draft = draftOf(logPrefix, cls, ev, ai);
            ev.redraft(draft.content(), draft.source(), draft.model(), draft.promptVersion(), at);
            evaluationRepository.saveAndFlush(ev);
            eventRepository.save(
                    ChildEvaluationEvent.of(ev.getId(), EvaluationAction.AI_REDRAFTED, currentUser.userId(), at));
            log.info("{}|END", logPrefix);
            return toRows(currentUser, List.of(ev), Map.of(cls.id(), cls), true).getFirst();
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional
    public EvaluationRow markProgram(CurrentUser currentUser, Long id, Boolean completed) {
        String logPrefix = LOG_PREFIX + "|markProgram|userId=" + currentUser.userId() + "|id=" + id;
        log.info("{}|START", logPrefix);
        try {
            ChildEvaluation ev = find(id);
            ClassroomInfoResponse cls = checkEditable(currentUser, ev);
            if (!programApplicable(ev, cls, ageFromMonths())) {
                throw GlobalException.of(ApiCode.EVALUATION_PROGRAM_NOT_APPLICABLE);
            }
            if (completed == null) {
                throw GlobalException.of(ApiCode.EVALUATION_PROGRAM_REQUIRED);
            }
            ev.markProgram(completed);
            evaluationRepository.saveAndFlush(ev);
            log.info("{}|completed={}|END", logPrefix, completed);
            return toRows(currentUser, List.of(ev), Map.of(cls.id(), cls), true).getFirst();
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public ProgramCompletionResponse programReport(CurrentUser currentUser, Long schoolYearId, Long campusId) {
        String logPrefix = LOG_PREFIX + "|programReport|userId=" + currentUser.userId() + "|campusId=" + campusId;
        log.info("{}|START", logPrefix);
        try {
            if (!rules.isLeader(currentUser)) {
                throw GlobalException.of(ApiCode.PROGRAM_REPORT_FORBIDDEN);
            }
            if (campusId != null && !rules.readsCampus(currentUser, campusId)) {
                throw GlobalException.of(ApiCode.CAMPUS_ACCESS_DENIED);
            }
            Map<Long, Integer> ageFrom = ageFromMonths();
            List<ClassroomInfoResponse> scoped = classroomService.findYearClassrooms(schoolYearId).stream()
                    .filter(c -> rules.readsCampus(currentUser, c.campusId()))
                    .filter(c -> isProgramClass(c, ageFrom))
                    .sorted(Comparator.comparing(ClassroomInfoResponse::campusId)
                            .thenComparing(ClassroomInfoResponse::name))
                    .toList();
            List<ClassroomInfoResponse> visible = scoped.stream()
                    .filter(c -> campusId == null || campusId.equals(c.campusId()))
                    .toList();
            Map<Long, List<ChildEvaluation>> confirmed = visible.isEmpty()
                    ? Map.of()
                    : evaluationRepository
                            .findByClassroomIdInAndPeriodType(
                                    visible.stream()
                                            .map(ClassroomInfoResponse::id)
                                            .toList(),
                                    EvaluationPeriodType.YEAR)
                            .stream()
                            .filter(ChildEvaluation::isConfirmed)
                            .collect(Collectors.groupingBy(ChildEvaluation::getClassroomId));
            List<ProgramRow> rows = visible.stream()
                    .map(c -> {
                        LocalDate at = maxDate(c.yearStart(), minDate(rules.today(), c.yearEnd()));
                        Set<Long> roster = enrollmentService.findChildrenInClassroom(c.id(), at).stream()
                                .map(ClassChildResponse::id)
                                .collect(Collectors.toSet());
                        List<ChildEvaluation> evs = confirmed.getOrDefault(c.id(), List.of()).stream()
                                .filter(e -> roster.contains(e.getChildId()))
                                .toList();
                        int done = (int) evs.stream()
                                .filter(e -> Boolean.TRUE.equals(e.getProgramCompleted()))
                                .count();
                        int notDone = (int) evs.stream()
                                .filter(e -> Boolean.FALSE.equals(e.getProgramCompleted()))
                                .count();
                        int total = roster.size();
                        return new ProgramRow(
                                c.id(),
                                c.name(),
                                c.campusId(),
                                total,
                                done,
                                notDone,
                                total - done - notDone,
                                rate(done, total));
                    })
                    .toList();
            int children = rows.stream().mapToInt(ProgramRow::children).sum();
            int done = rows.stream().mapToInt(ProgramRow::completed).sum();
            int notDone = rows.stream().mapToInt(ProgramRow::notCompleted).sum();
            log.info("{}|classes={}|END", logPrefix, rows.size());
            return new ProgramCompletionResponse(
                    scoped.stream()
                            .map(ClassroomInfoResponse::campusId)
                            .distinct()
                            .toList(),
                    rows,
                    new ProgramTotals(children, done, notDone, children - done - notDone, rate(done, children)));
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public List<DevelopmentChildRow> developmentChildren(CurrentUser currentUser, Long schoolYearId, Long classId) {
        String logPrefix = LOG_PREFIX + "|developmentChildren|userId=" + currentUser.userId() + "|classId=" + classId;
        log.info("{}|START", logPrefix);
        try {
            // AUTH-23 (Cần chốt 10/11/2026): tổ trưởng xem hồ sơ phát triển các lớp nhóm tuổi mình (chỉ xem)
            Set<Long> ledGroups = rules.teamLeaderAgeGroupIds(currentUser, schoolYearId);
            List<ClassroomInfoResponse> visible = classroomService.findYearClassrooms(schoolYearId).stream()
                    .filter(c -> teaches(currentUser, c)
                            || rules.hasReadableHistory(currentUser, c)
                            || rules.readsCampus(currentUser, c.campusId())
                            || ledGroups.contains(c.ageGroupId()))
                    .filter(c -> classId == null || classId.equals(c.id()))
                    .toList();
            if (classId != null && visible.isEmpty()) {
                throw GlobalException.of(ApiCode.CLASS_ACCESS_DENIED);
            }
            Collator vi = Collator.getInstance(Locale.of("vi"));
            // Trẻ từng học lớp trong năm; current = còn học lớp tại hôm nay (trẻ đã chuyển/nghỉ vẫn mở được hồ sơ)
            List<DevelopmentChildRow> rows = visible.stream()
                    .flatMap(c -> {
                        boolean teaching = teaches(currentUser, c);
                        LocalDate anchor = maxDate(c.yearStart(), minDate(rules.today(), c.yearEnd()));
                        Set<Long> current = enrollmentService.findChildrenInClassroom(c.id(), anchor).stream()
                                .map(ClassChildResponse::id)
                                .collect(Collectors.toSet());
                        var children = enrollmentService.findChildrenInClassroomDuring(c.id(), c.yearStart(), anchor);
                        if (!teaching
                                && !rules.readsCampus(currentUser, c.campusId())
                                && !rules.leadsClass(currentUser, c)) {
                            Set<Long> allowed =
                                    enrollmentService.findStaysInClassroom(c.id(), c.yearStart(), anchor).stream()
                                            .filter(stay ->
                                                    rules.hasReadableHistory(currentUser, c, stay.from(), stay.to()))
                                            .map(EnrollmentService.ClassStay::childId)
                                            .collect(Collectors.toSet());
                            children = children.stream()
                                    .filter(ch -> allowed.contains(ch.id()))
                                    .toList();
                        }
                        var history = childClassHistoryService.statuses(
                                c.id(),
                                children.stream().map(ClassChildResponse::id).toList(),
                                anchor);
                        return children.stream()
                                .map(ch -> new DevelopmentChildRow(
                                        ch.id(),
                                        ch.fullName(),
                                        ch.dateOfBirth(),
                                        c.id(),
                                        c.name(),
                                        c.campusId(),
                                        current.contains(ch.id()),
                                        teaching,
                                        history.get(ch.id())));
                    })
                    .sorted(Comparator.comparing(DevelopmentChildRow::className, vi)
                            .thenComparing(DevelopmentChildRow::fullName, vi))
                    .toList();
            log.info("{}|rows={}|END", logPrefix, rows.size());
            return rows;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public DevelopmentResponse development(CurrentUser currentUser, Long childId, LocalDate start, LocalDate end) {
        String logPrefix = LOG_PREFIX + "|development|userId=" + currentUser.userId() + "|childId=" + childId;
        log.info("{}|START|start={}|end={}", logPrefix, start, end);
        try {
            LocalDate today = rules.today();
            if (start == null || end == null || start.isAfter(end) || start.isAfter(today)) {
                throw GlobalException.of(ApiCode.INVALID_DATE_RANGE);
            }
            if (ChronoUnit.DAYS.between(start, end) + 1 > DEVELOPMENT_MAX_DAYS) {
                throw GlobalException.of(ApiCode.DATE_RANGE_TOO_LONG, DEVELOPMENT_MAX_DAYS);
            }
            LocalDate rangeEnd = minDate(end, today);
            List<EnrollmentService.ChildClassStay> stays = enrollmentService.findChildStays(childId, start, rangeEnd);
            if (stays.isEmpty()) {
                throw GlobalException.of(ApiCode.DEVELOPMENT_CHILD_NO_CLASS);
            }
            // Lớp gần nhất trong khoảng mà người xem có quyền (GV đang dạy / BGH phụ trách). GV lớp cũ (Cần chốt
            // 03/11/2026, E5) chỉ xem dữ liệu tới hết thời gian trẻ còn ở lớp mình
            EnrollmentService.ChildClassStay chosen = null;
            ClassroomInfoResponse cls = null;
            boolean teacher = false;
            boolean currentChildAccess = false;
            // Quyền theo trẻ đang phụ trách không mất khi cô lọc khoảng trước ngày trẻ chuyển đến.
            for (Long currentId : enrollmentService.findActiveClassroomIds(childId, today)) {
                var currentClass = rules.findClass(currentId);
                boolean t = teaches(currentUser, currentClass);
                if (currentClass.yearStatus() == SchoolYearStatus.ACTIVE
                        && (t
                                || rules.readsCampus(currentUser, currentClass.campusId())
                                || rules.leadsClass(currentUser, currentClass))) {
                    cls = currentClass;
                    chosen = new EnrollmentService.ChildClassStay(currentId, today, today);
                    teacher = t;
                    currentChildAccess = true;
                    break;
                }
            }
            for (int i = stays.size() - 1; i >= 0 && chosen == null; i--) {
                ClassroomInfoResponse c = rules.findClass(stays.get(i).classroomId());
                boolean t = currentUser.hasRole(CareNestRole.TEACHER)
                        && rules.canViewRange(
                                currentUser,
                                c,
                                stays.get(i).from(),
                                stays.get(i).to());
                if (t || rules.readsCampus(currentUser, c.campusId()) || rules.leadsClass(currentUser, c)) {
                    chosen = stays.get(i);
                    cls = c;
                    teacher = t;
                }
            }
            if (chosen == null) {
                throw GlobalException.of(ApiCode.CHILD_ACCESS_DENIED);
            }
            // Xem lại lớp cũ: chỉ khoảng trẻ ở lớp đó và chỉ nhận xét, phiếu của lớp đó
            boolean history = !currentChildAccess;
            LocalDate from = history ? chosen.from() : start;
            LocalDate to = history ? chosen.to() : rangeEnd;
            Long historyClassId = history ? cls.id() : null;
            LocalDate at = chosen.to();
            ClassChildResponse child = enrollmentService.findChildrenInClassroom(cls.id(), at).stream()
                    .filter(c -> c.id().equals(childId))
                    .findFirst()
                    .orElse(null);
            EvaluationSources.ChildData data =
                    sources.loadTimeline(cls, childId, from, to).get(childId);
            List<EvaluationDay> days = data == null ? List.of() : data.days();

            List<ChildEvaluation> confirmed = evaluationRepository
                    .findByChildIdAndStatusAndPeriodEndGreaterThanEqualAndPeriodStartLessThanEqual(
                            childId, EvaluationStatus.CONFIRMED, from, to)
                    .stream()
                    .filter(e -> historyClassId == null || historyClassId.equals(e.getClassroomId()))
                    .toList();
            Map<Long, ClassroomInfoResponse> classes = new HashMap<>();
            classes.put(cls.id(), cls);
            confirmed.stream()
                    .map(ChildEvaluation::getClassroomId)
                    .distinct()
                    .filter(id -> !classes.containsKey(id))
                    .forEach(id -> classroomService.findClassroomInfo(id).ifPresent(c -> classes.put(id, c)));
            List<EvaluationRow> rows = toRows(currentUser, confirmed, classes, false);

            List<TicketRef> tickets =
                    ticketRepository
                            .findByChildIdInAndPeriodStartBetween(List.of(childId), from.minusMonths(1), to)
                            .stream()
                            .filter(t -> !t.getPeriodEnd().isBefore(from))
                            .filter(t -> historyClassId == null || historyClassId.equals(t.getClassroomId()))
                            .sorted(Comparator.comparing(BehaviourTicket::getPeriodStart)
                                    .reversed())
                            .map(t -> new TicketRef(t.getId(), t.getType(), t.getPeriodStart(), t.getPeriodEnd()))
                            .toList();
            log.info("{}|days={}|evaluations={}|END", logPrefix, days.size(), rows.size());
            return new DevelopmentResponse(
                    new ChildRef(
                            childId,
                            child == null ? null : child.fullName(),
                            child == null ? null : child.dateOfBirth(),
                            childClassHistoryService
                                    .statuses(cls.id(), List.of(childId), minDate(today, cls.yearEnd()))
                                    .get(childId)),
                    new ClassRef(
                            cls.id(),
                            cls.name(),
                            cls.campusId(),
                            teacher,
                            cls.yearStatus() == SchoolYearStatus.ACTIVE && rules.canRecordPeriod(currentUser, cls),
                            rules.isHomeroom(currentUser, cls)),
                    new DateRange(from, to),
                    data == null ? 0 : data.presentDays(),
                    data == null ? 0 : data.flagCount(),
                    data == null ? null : data.structured(),
                    days,
                    cls.mealSessions(),
                    weeks(from, to, today, data),
                    // Đánh giá tháng và học kỳ đã xác nhận; cuối năm tách riêng
                    rows.stream()
                            .filter(r -> r.periodType() != EvaluationPeriodType.YEAR)
                            .toList(),
                    rows.stream()
                            .filter(r -> r.periodType() == EvaluationPeriodType.YEAR)
                            .toList(),
                    tickets,
                    sources.absentDates(childId, from, to));
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    // Tuần thứ 2–6 phủ khoảng ngày; chỉ đếm ngày trong khoảng
    private static List<DevelopmentWeek> weeks(
            LocalDate start, LocalDate to, LocalDate today, EvaluationSources.ChildData data) {
        Map<LocalDate, EvaluationDay> byDate = new HashMap<>();
        if (data != null) {
            data.days().forEach(d -> byDate.put(d.date(), d));
        }
        List<DevelopmentWeek> weeks = new ArrayList<>();
        for (LocalDate monday = start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                !monday.isAfter(to);
                monday = monday.plusWeeks(1)) {
            LocalDate friday = monday.plusDays(4);
            int assessments = 0;
            int present = 0;
            int flags = 0;
            int met = 0;
            int scored = 0;
            for (LocalDate d = maxDate(monday, start); !d.isAfter(minDate(friday, to)); d = d.plusDays(1)) {
                if (data != null && data.presentDates().contains(d)) {
                    present++;
                }
                if (data != null && data.flagDates().contains(d)) {
                    flags++;
                }
                EvaluationDay day = byDate.get(d);
                if (day != null) {
                    assessments++;
                    met += day.met().size();
                    scored += day.met().size()
                            + day.effort().size()
                            + day.notMet().size();
                }
            }
            weeks.add(new DevelopmentWeek(
                    monday,
                    friday,
                    assessments,
                    present,
                    flags,
                    scored == 0 ? null : rate(met, scored),
                    friday.isBefore(today)));
        }
        return weeks;
    }

    private static Integer rate(int part, int total) {
        return total == 0 ? null : Math.round(part * 100f / total);
    }

    private Map<Long, Integer> ageFromMonths() {
        Map<Long, Integer> ageFrom = new HashMap<>();
        for (AgeGroupDetailResponse g : ageGroupService.getAgeGroups()) {
            if (g.ageFromMonths() != null) {
                ageFrom.put(g.id(), g.ageFromMonths());
            }
        }
        return ageFrom;
    }

    private static boolean isProgramClass(ClassroomInfoResponse cls, Map<Long, Integer> ageFrom) {
        return cls != null
                && cls.ageGroupId() != null
                && ageFrom.getOrDefault(cls.ageGroupId(), 0) >= PROGRAM_AGE_FROM_MONTHS;
    }

    private static boolean programApplicable(ChildEvaluation e, ClassroomInfoResponse cls, Map<Long, Integer> ageFrom) {
        return e.getPeriodType() == EvaluationPeriodType.YEAR && isProgramClass(cls, ageFrom);
    }

    // OBS-06 (Cần chốt 10/11/2026): đánh giá cuối năm mở khi học kỳ II kết thúc (từ ngày kết thúc HK II); năm chưa
    // đặt ngày HK II thì từ ngày kết thúc năm học. Năm đã đóng thì luôn mở để chốt nốt
    private boolean yearEndOpen(CurrentUser user, ClassroomInfoResponse cls) {
        if (cls.yearStatus() == SchoolYearStatus.CLOSED) {
            return true;
        }
        SchoolYearDetailResponse year = schoolYearService.getSchoolYear(user, cls.schoolYearId());
        LocalDate semester2End = year == null ? null : year.semester2End();
        LocalDate from = semester2End == null ? cls.yearEnd() : minDate(semester2End, cls.yearEnd());
        return !rules.today().isBefore(from);
    }

    // ---------- tạo bản nháp ----------

    // Cuối năm: từ ngày 1 tháng cuối của năm học, mọi trẻ đang học lớp. Cần chốt 24/11/2026: bỏ nhận xét tháng và nhận
    // xét học kỳ cá nhân, không tạo nháp hai loại này nữa (dữ liệu cũ chỉ xem)
    private void ensureDrafts(CurrentUser currentUser, ClassroomInfoResponse cls) {
        classroomService.lockForUpdate(cls.id());
        if (!yearEndOpen(currentUser, cls)) {
            return;
        }
        EvaluationPeriodType type = EvaluationPeriodType.YEAR;
        Set<String> existing = evaluationRepository.findByClassroomIdInAndPeriodType(List.of(cls.id()), type).stream()
                .map(e -> e.getChildId() + "|" + e.getPeriodStart())
                .collect(Collectors.toCollection(HashSet::new));
        // Đánh giá tháng đã xác nhận trước đây vẫn đếm vào nháp cuối năm
        Map<Long, Integer> months =
                evaluationRepository
                        .findByClassroomIdInAndPeriodType(List.of(cls.id()), EvaluationPeriodType.MONTH)
                        .stream()
                        .filter(ChildEvaluation::isConfirmed)
                        .collect(Collectors.toMap(ChildEvaluation::getChildId, e -> 1, Integer::sum));
        List<ChildEvaluation> created =
                new ArrayList<>(draftsFor(cls, type, cls.yearStart(), cls.yearEnd(), existing, months));
        if (created.isEmpty()) {
            return;
        }
        List<ChildEvaluation> saved = evaluationRepository.saveAllAndFlush(created);
        Instant at = rules.now();
        eventRepository.saveAll(saved.stream()
                // Nháp tạo sẵn luôn từ mẫu câu (EvaluationDraftWriter), không phải AI
                .map(e -> ChildEvaluationEvent.of(e.getId(), EvaluationAction.TEMPLATE_DRAFTED, null, at))
                .toList());
        log.info("{}|ensureDrafts|classId={}|created={}", LOG_PREFIX, cls.id(), saved.size());
    }

    private List<ChildEvaluation> draftsFor(
            ClassroomInfoResponse cls,
            EvaluationPeriodType type,
            LocalDate start,
            LocalDate end,
            Set<String> existing,
            Map<Long, Integer> confirmedMonths) {
        LocalDate today = rules.today();
        List<ClassChildResponse> roster = type != EvaluationPeriodType.YEAR
                ? enrollmentService.findChildrenInClassroomDuring(cls.id(), start, minDate(end, today))
                : enrollmentService.findChildrenInClassroom(cls.id(), minDate(end, today));
        List<ClassChildResponse> children = roster.stream()
                .filter(c -> !existing.contains(c.id() + "|" + start))
                .toList();
        if (children.isEmpty()) {
            return List.of();
        }
        Map<Long, EvaluationSources.ChildData> data = sources.load(
                cls, children.stream().map(ClassChildResponse::id).toList(), start, minDate(end, today), false);
        Instant at = rules.now();
        List<ChildEvaluation> drafts = new ArrayList<>();
        for (ClassChildResponse child : children) {
            EvaluationSources.ChildData d = data.get(child.id());
            boolean noData =
                    d == null || (d.presentDays() == 0 && d.structured().observedDays() == 0);
            if (type != EvaluationPeriodType.YEAR && noData) {
                continue;
            }
            String content = d == null
                    ? null
                    : EvaluationDraftWriter.write(
                            type,
                            child.fullName(),
                            start,
                            d.presentDays(),
                            d.flagCount(),
                            d.structured(),
                            confirmedMonths.getOrDefault(child.id(), 0));
            drafts.add(ChildEvaluation.draft(
                    child.id(), cls.id(), cls.campusId(), cls.schoolYearId(), type, start, end, content, at));
            existing.add(child.id() + "|" + start);
        }
        return drafts;
    }

    private record DraftResult(String content, EvaluationDraftSource source, String model, String promptVersion) {}

    // Mẫu câu luôn có; xin AI (OBS-34) mà AI tắt / lỗi / đầu ra không đạt kiểm thì giữ mẫu câu (AI-03)
    private DraftResult draftOf(String logPrefix, ClassroomInfoResponse cls, ChildEvaluation ev, boolean ai) {
        LocalDate today = rules.today();
        EvaluationSources.ChildData d = sources.load(
                        cls, List.of(ev.getChildId()), ev.getPeriodStart(), minDate(ev.getPeriodEnd(), today), false)
                .get(ev.getChildId());
        if (d == null) {
            return new DraftResult(null, EvaluationDraftSource.TEMPLATE, null, null);
        }
        ClassChildResponse child = childOf(ev);
        String template = EvaluationDraftWriter.write(
                ev.getPeriodType(),
                child == null ? "" : child.fullName(),
                ev.getPeriodStart(),
                d.presentDays(),
                d.flagCount(),
                d.structured(),
                confirmedMonths(ev));
        DraftResult fallback = new DraftResult(template, EvaluationDraftSource.TEMPLATE, null, null);
        if (!ai || child == null || !aiDraftGenerator.isEnabled()) {
            return fallback;
        }
        try {
            PeriodCommentFacts facts = factsBuilder.build(cls, ev, child, today);
            if (facts == null || !facts.hasContent()) {
                return fallback;
            }
            AiPeriodCommentDraftGenerator.Result result = aiDraftGenerator.generate(facts);
            return new DraftResult(result.content(), EvaluationDraftSource.AI, result.model(), result.promptVersion());
        } catch (RuntimeException ex) {
            log.warn("{}|aiFallback|type={}", logPrefix, ex.getClass().getSimpleName());
            return fallback;
        }
    }

    // Chỉ đếm đánh giá tháng của chính lớp này, khớp danh sách ở trang chi tiết
    private int confirmedMonths(ChildEvaluation ev) {
        return ev.getPeriodType() != EvaluationPeriodType.MONTH
                ? (int) evaluationRepository
                        .findByChildIdAndPeriodTypeAndStatusAndPeriodStartBetweenOrderByPeriodStartAsc(
                                ev.getChildId(),
                                EvaluationPeriodType.MONTH,
                                EvaluationStatus.CONFIRMED,
                                ev.getPeriodStart(),
                                ev.getPeriodEnd())
                        .stream()
                        .filter(e -> e.getClassroomId().equals(ev.getClassroomId()))
                        .count()
                : 0;
    }

    // ---------- kiểm tra ----------

    private ChildEvaluation find(Long id) {
        return evaluationRepository.findById(id).orElseThrow(() -> GlobalException.of(ApiCode.EVALUATION_NOT_FOUND));
    }

    // GV xem bản nháp: đang dạy lớp hoặc từng dạy lớp của năm đã kết thúc
    private boolean teaches(CurrentUser user, ClassroomInfoResponse cls) {
        return cls != null && user.hasRole(CareNestRole.TEACHER) && rules.canView(user, cls);
    }

    // OBS-28 (Cần chốt 04/11/2026): tổ trưởng xem đánh giá cuối năm đã xác nhận của các lớp nhóm tuổi mình, không sửa
    private static boolean leads(Set<Long> ledGroups, ClassroomInfoResponse cls) {
        return cls.ageGroupId() != null && ledGroups.contains(cls.ageGroupId());
    }

    private boolean leadsYearEnd(CurrentUser user, ChildEvaluation ev, ClassroomInfoResponse cls) {
        return ev.getPeriodType() == EvaluationPeriodType.YEAR && rules.leadsClass(user, cls);
    }

    // OBS-30: giữ bản cũ để tra; không đổi hoàn thành chương trình khi đề xuất khen thưởng dựa vào nó đã gửi / duyệt
    private void revise(CurrentUser user, ChildEvaluation ev, Boolean programCompleted) {
        if (programCompleted != null && !programCompleted.equals(ev.getProgramCompleted())) {
            rewardListRepository
                    .findByClassroomId(ev.getClassroomId())
                    .filter(list -> !list.isEditable())
                    .filter(list -> rewardItemRepository.findByListIdIn(List.of(list.getId())).stream()
                            .anyMatch(item -> item.getChildId().equals(ev.getChildId())
                                    && item.titleList().stream()
                                            .anyMatch(RewardListServiceImpl.PROGRAM_TITLES::contains)))
                    .ifPresent(list -> {
                        throw GlobalException.of(ApiCode.EVALUATION_PROGRAM_REWARD_LOCKED);
                    });
        }
        java.util.Map<String, Object> old = new java.util.LinkedHashMap<>();
        old.put("content", ev.getFinalContent());
        old.put("programCompleted", ev.getProgramCompleted());
        old.put("goalResults", ev.getGoalResults());
        old.put("domainComments", ev.getDomainComments());
        old.put("forChild", ev.getNoteForChild());
        old.put("forTeacher", ev.getNoteForTeacher());
        old.put("forSchool", ev.getNoteForSchool());
        old.put("forParent", ev.getNoteForParent());
        old.put("confirmedBy", ev.getConfirmedBy());
        old.put("confirmedAt", ev.getConfirmedAt());
        revisionRepository.save(EvaluationRevision.of(
                EvaluationRevision.YEAR, ev.getId(), objectMapper.writeValueAsString(old), user.userId(), rules.now()));
        yearEndSheetService.reopenForRevision(ev);
    }

    private ClassroomInfoResponse checkEditable(CurrentUser user, ChildEvaluation ev) {
        // Cần chốt 24/11/2026: nhận xét tháng, nhận xét học kỳ cá nhân đã bỏ — dữ liệu cũ chỉ xem, không sửa / xác nhận
        // /
        // tạo lại nháp (chặn trước khi gọi AI)
        if (ev.getPeriodType() != EvaluationPeriodType.YEAR) {
            throw GlobalException.of(ApiCode.EVALUATION_PERIOD_RETIRED);
        }
        ClassroomInfoResponse cls = rules.findClass(ev.getClassroomId());
        boolean yearEnd = ev.getPeriodType() == EvaluationPeriodType.YEAR && rules.finishesYearEnd(user, cls);
        if (!rules.canRecordPeriod(user, cls) && !yearEnd) {
            throw GlobalException.of(ApiCode.EVALUATION_EDIT_FORBIDDEN);
        }
        if (cls.yearStatus() != SchoolYearStatus.ACTIVE) {
            throw GlobalException.of(ApiCode.ASSESSMENT_YEAR_NOT_ACTIVE);
        }
        if (!childClassHistoryService
                .statuses(
                        cls.id(),
                        List.of(ev.getChildId()),
                        rules.today().isAfter(cls.yearEnd()) ? cls.yearEnd() : rules.today())
                .isEmpty()) throw GlobalException.of(ApiCode.EVALUATION_EDIT_FORBIDDEN);
        if (ev.isConfirmed()) {
            throw GlobalException.of(ApiCode.EVALUATION_ALREADY_CONFIRMED);
        }
        // OBS-06 (Cần chốt 10/11/2026): cuối năm chỉ sửa / xác nhận từ ngày kết thúc HK II; trước đó chỉ xem
        if (ev.getPeriodType() == EvaluationPeriodType.YEAR && !yearEndOpen(user, cls)) {
            throw GlobalException.of(ApiCode.YEAR_END_NOT_OPEN);
        }
        // OBS-28: quá hạn sau ngày kết thúc HK II thì khóa cả lớp, trừ khi BGH đang mở lại
        evaluationDeadlineService.checkWritable(cls, EvaluationLockKind.YEAR, EvaluationDeadlineServiceImpl.YEAR_KEY);
        return cls;
    }

    static String checkContent(String content) {
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw GlobalException.of(ApiCode.EVALUATION_CONTENT_REQUIRED);
        }
        if (text.length() < CONTENT_MIN) {
            throw GlobalException.of(ApiCode.EVALUATION_CONTENT_TOO_SHORT, CONTENT_MIN);
        }
        if (text.length() > CONTENT_MAX) {
            throw GlobalException.of(ApiCode.EVALUATION_CONTENT_TOO_LONG, CONTENT_MAX);
        }
        String lower = text.toLowerCase(Locale.ROOT);
        DiagnosticTerms.matches(text).stream().findFirst().ifPresent(term -> {
            throw GlobalException.of(ApiCode.EVALUATION_DIAGNOSTIC_TERM, term);
        });
        return text;
    }

    private void checkMonth(LocalDate month, ClassroomInfoResponse year) {
        LocalDate first = year.yearStart().withDayOfMonth(1);
        LocalDate last = minDate(rules.today(), year.yearEnd()).withDayOfMonth(1);
        if (month.getDayOfMonth() != 1 || month.isBefore(first) || month.isAfter(last)) {
            throw GlobalException.of(
                    ApiCode.EVALUATION_MONTH_INVALID, MONTH_TEXT.format(first), MONTH_TEXT.format(last));
        }
    }

    // ---------- dòng trả về ----------

    private List<EvaluationRow> toRows(
            CurrentUser user,
            List<ChildEvaluation> evaluations,
            Map<Long, ClassroomInfoResponse> classes,
            boolean withHistory) {
        if (evaluations.isEmpty()) {
            return List.of();
        }
        Map<String, String> childNames = childNames(evaluations);
        Map<Long, List<ChildEvaluationEvent>> events = withHistory
                ? eventRepository
                        .findByEvaluationIdInOrderByAtAscIdAsc(
                                evaluations.stream().map(ChildEvaluation::getId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(ChildEvaluationEvent::getEvaluationId))
                : Map.of();
        Map<Long, String> userNames = accountService.findFullNames(Stream.concat(
                        evaluations.stream().map(ChildEvaluation::getConfirmedBy),
                        events.values().stream().flatMap(List::stream).map(ChildEvaluationEvent::getUserId))
                .filter(Objects::nonNull)
                .distinct()
                .toList());
        Map<String, Map<LocalDate, Boolean>> flags = flagsOf(evaluations);
        boolean aiEnabled = aiDraftGenerator.isEnabled();
        Map<Long, Integer> ageFrom = evaluations.stream().anyMatch(e -> e.getPeriodType() == EvaluationPeriodType.YEAR)
                ? ageFromMonths()
                : Map.of();
        Map<Long, Boolean> teachingByClass = new HashMap<>();
        Map<Long, Map<Long, String>> historyByClass = new HashMap<>();
        evaluations.stream()
                .collect(Collectors.groupingBy(ChildEvaluation::getClassroomId))
                .forEach((id, items) -> {
                    var cls = classes.get(id);
                    var at = rules.today().isAfter(cls.yearEnd()) ? cls.yearEnd() : rules.today();
                    historyByClass.put(
                            id,
                            childClassHistoryService.statuses(
                                    id,
                                    items.stream()
                                            .map(ChildEvaluation::getChildId)
                                            .toList(),
                                    at));
                });
        return evaluations.stream()
                .map(e -> {
                    ClassroomInfoResponse cls = classes.get(e.getClassroomId());
                    boolean teacher = teachesCached(teachingByClass, user, cls);
                    int flagCount = (int)
                            flags.getOrDefault(e.getChildId() + "|" + e.getClassroomId(), Map.of()).keySet().stream()
                                    .filter(d -> !d.isBefore(e.getPeriodStart()) && !d.isAfter(e.getPeriodEnd()))
                                    .count();
                    return new EvaluationRow(
                            e.getId(),
                            e.getChildId(),
                            childNames.get(e.getClassroomId() + "|" + e.getChildId()),
                            e.getClassroomId(),
                            cls == null ? null : cls.name(),
                            e.getCampusId(),
                            e.getSchoolYearId(),
                            e.getPeriodType(),
                            e.getPeriodStart(),
                            e.getPeriodEnd(),
                            e.getStatus(),
                            teacher && e.getDraftContent() != null
                                    ? new Draft(e.getDraftContent(), e.getDraftAt(), e.getDraftSource())
                                    : null,
                            e.isConfirmed() || teacher ? e.getFinalContent() : null,
                            programApplicable(e, cls, ageFrom),
                            e.getProgramCompleted(),
                            e.getConfirmedBy(),
                            e.getConfirmedBy() == null ? null : userNames.get(e.getConfirmedBy()),
                            e.getConfirmedAt(),
                            e.getPeriodType() == EvaluationPeriodType.YEAR ? null : flagCount,
                            events.getOrDefault(e.getId(), List.of()).stream()
                                    .map(ev -> new EventRow(
                                            ev.getId(),
                                            ev.getAction(),
                                            ev.getUserId(),
                                            ev.getUserId() == null ? null : userNames.get(ev.getUserId()),
                                            ev.getAt()))
                                    .toList(),
                            historyByClass
                                    .getOrDefault(e.getClassroomId(), Map.of())
                                    .get(e.getChildId()),
                            teacher && aiEnabled);
                })
                .sorted(Comparator.comparing(EvaluationRow::periodStart)
                        .reversed()
                        .thenComparing(r -> r.childName() == null ? "" : r.childName()))
                .toList();
    }

    private boolean teachesCached(Map<Long, Boolean> cache, CurrentUser user, ClassroomInfoResponse cls) {
        return cls != null && cache.computeIfAbsent(cls.id(), id -> teaches(user, cls));
    }

    // Lịch sử kỳ cũ vẫn có tên trẻ dù trẻ đã chuyển lớp trong kỳ.
    private Map<String, String> childNames(Collection<ChildEvaluation> evaluations) {
        Map<String, String> names = new HashMap<>();
        evaluations.stream()
                .collect(Collectors.groupingBy(ChildEvaluation::getClassroomId))
                .forEach((classId, rows) -> {
                    LocalDate from = rows.stream()
                            .map(ChildEvaluation::getPeriodStart)
                            .min(LocalDate::compareTo)
                            .orElseThrow();
                    LocalDate to = rows.stream()
                            .map(ChildEvaluation::getPeriodEnd)
                            .max(LocalDate::compareTo)
                            .orElseThrow();
                    enrollmentService
                            .findChildrenInClassroomDuring(classId, from, to)
                            .forEach(c -> names.put(classId + "|" + c.id(), c.fullName()));
                });
        return names;
    }

    private ClassChildResponse childOf(ChildEvaluation ev) {
        return enrollmentService
                .findChildrenInClassroomDuring(ev.getClassroomId(), ev.getPeriodStart(), ev.getPeriodEnd())
                .stream()
                .filter(c -> c.id().equals(ev.getChildId()))
                .findFirst()
                .orElse(null);
    }

    // Ngày có cờ của từng trẻ (cờ chỉ ghi ở ngày trẻ có mặt)
    private boolean canReadChildHistory(CurrentUser user, Long childId) {
        return enrollmentService.findActiveClassroomIds(childId, rules.today()).stream()
                .map(classroomService::findClassroomInfo)
                .flatMap(java.util.Optional::stream)
                .anyMatch(c -> rules.canRecord(user, c));
    }

    private Map<String, Map<LocalDate, Boolean>> flagsOf(List<ChildEvaluation> evaluations) {
        LocalDate from = evaluations.stream()
                .map(ChildEvaluation::getPeriodStart)
                .min(LocalDate::compareTo)
                .orElseThrow();
        LocalDate to = evaluations.stream()
                .map(ChildEvaluation::getPeriodEnd)
                .max(LocalDate::compareTo)
                .orElseThrow();
        Set<Long> childIds =
                evaluations.stream().map(ChildEvaluation::getChildId).collect(Collectors.toSet());
        // Cờ chỉ lấy ở lớp của nhận xét: trẻ chuyển lớp không mang cờ của lớp kia
        Set<String> childClass = evaluations.stream()
                .map(e -> e.getChildId() + "|" + e.getClassroomId())
                .collect(Collectors.toSet());
        Map<String, Map<LocalDate, Boolean>> flags = new HashMap<>();
        for (DailyObservation o : observationRepository.findByChildIdInAndDateBetween(childIds, from, to)) {
            if (Boolean.TRUE.equals(o.getFlag()) && childClass.contains(o.getChildId() + "|" + o.getClassroomId())) {
                flags.computeIfAbsent(o.getChildId() + "|" + o.getClassroomId(), x -> new HashMap<>())
                        .put(o.getDate(), true);
            }
        }
        return flags;
    }

    private static LocalDate minDate(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    private static LocalDate maxDate(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
