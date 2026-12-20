package com.carenest.service.eduplan.impl;

import com.carenest.dto.common.PageResponse;
import com.carenest.dto.eduplan.BranchFilePreviewResponse;
import com.carenest.dto.eduplan.ClassCalendarPreviewRequest;
import com.carenest.dto.eduplan.ClassCalendarPreviewResponse;
import com.carenest.dto.eduplan.ClassDocActionRequest;
import com.carenest.dto.eduplan.ClassDocContextResponse;
import com.carenest.dto.eduplan.ClassDocSummaryFilter;
import com.carenest.dto.eduplan.ClassDocsResponse;
import com.carenest.dto.eduplan.YearPlanChangesResponse;
import com.carenest.dto.organization.AgeGroupResponse;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.dto.organization.SchoolYearDetailResponse;
import com.carenest.entity.eduplan.EduBreak;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduClassDocRelease;
import com.carenest.entity.eduplan.EduPlan;
import com.carenest.entity.eduplan.EduTheme;
import com.carenest.exception.GlobalException;
import com.carenest.repository.eduplan.EduBreakRepository;
import com.carenest.repository.eduplan.EduClassDocRepository;
import com.carenest.repository.eduplan.EduPlanRepository;
import com.carenest.repository.eduplan.EduSettingsRepository;
import com.carenest.repository.eduplan.EduThemeRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.EduPlanAccessPolicy;
import com.carenest.service.account.AccountService;
import com.carenest.service.eduplan.EduClassDocService;
import com.carenest.service.eduplan.EduConfigService;
import com.carenest.service.eduplan.EduWorkflowService;
import com.carenest.service.eduplan.EduYearPlanService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.SchoolStructureService;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.EduClassDocStatus;
import com.carenest.utils.enums.EduPlanLevel;
import com.carenest.utils.enums.EduPlanStatus;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@Slf4j
@Service
@RequiredArgsConstructor
public class EduClassDocServiceImpl implements EduClassDocService {
    private static final String LOG_PREFIX = "[EduClassDocServiceImpl]";

    // ponytail: như EduPlanTimeLock — cờ chỉ để bộ test cũ (lớp tạo sau hạn, đồng hồ cố định) tắt hạn; ứng dụng luôn
    // bật
    private boolean deadlineEnabled = true;

    @org.springframework.beans.factory.annotation.Value("${carenest.eduplan.plan-time-lock-enabled:true}")
    void setDeadlineEnabled(boolean deadlineEnabled) {
        this.deadlineEnabled = deadlineEnabled;
    }

    private record ClassListContext(
            Map<Long, ClassroomInfoResponse> classes,
            Map<String, EduWorkflowPolicy.RolePolicy> policies,
            long policyRevision,
            EduPlanAccessPolicy.ClassScopeSnapshot scope,
            Map<Long, Set<Long>> authors,
            Map<Long, EduPlan> plans,
            Set<Long> supersededPlanIds,
            Map<Long, EduClassDoc> docsById,
            Map<String, EduClassDoc> docsByKey,
            Map<Long, SchoolYearDetailResponse> years,
            Map<Long, LocalDate> opened,
            // EDU-90: vai trò người tạo theo (người tạo, ngày tạo), tránh truy vấn lặp cho cả danh sách
            Map<String, Optional<EduWorkflowPolicy.Role>> creatorRoles,
            // GV phụ trách chính hiện hành theo lớp, nạp một lần cho cả danh sách (tránh truy vấn mỗi hồ sơ)
            Map<Long, Long> homerooms,
            // Hiệu trưởng xem quá hạn: mọi hồ sơ hiện đủ nhưng chỉ đọc
            boolean viewOnly,
            // EDU-21: tên người soạn cuối, nạp một lần cho cả danh sách
            Map<Long, String> authorNames) {}

    private static final String ACTION_SUBMIT = "submit";
    private static final String ACTION_APPROVE = "approve";
    private static final String ACTION_REJECT = "reject";
    // EDU-110 BR6.2/(10): HT soạn, chuỗi duyệt rỗng ⇒ ban hành thẳng
    private static final String ACTION_PUBLISH = "principal_publish";
    // Spec 003: HT/PHT mở hạn gói/hồ sơ quá hạn
    private static final String ACTION_EXTEND = "extend";
    private static final String ACTION_REQUEST_EXTENSION = "request_extension";
    private static final String ACTION_REOPEN_REVIEW_DEADLINE = "reopen_review_deadline";
    // Spec 004 (Q2, Q3): tạo phiên bản điều chỉnh của gói/hồ sơ đã ban hành, trước ngày bắt đầu
    private static final String ACTION_REVISE = "revise";
    private static final String ACTION_DISCARD_REVISION = "discard_revision";
    private static final String EVENT_REVISE = "revise_future";
    private static final String ROLE_TEAM_LEADER = "TEAM_LEADER";
    private static final String ROLE_VICE_PRINCIPAL = "VICE_PRINCIPAL";
    private static final String ROLE_PRINCIPAL = "PRINCIPAL";
    private static final String TONE_NONE = "";
    private static final String TONE_OK = "ok";
    private static final String TONE_ERR = "err";
    // Lịch sử hiển thị theo giờ trường (Web hiện nguyên chuỗi)
    private static final ZoneId SCHOOL_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter HISTORY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    // Trường do hệ thống quản lý: không lấy từ nội dung client gửi
    private static final Set<String> META_FIELDS = Set.of(
            "version",
            "dossierVersion",
            "review",
            "permissions",
            "creationCapabilities",
            "isDayAuthor",
            "id",
            "kind",
            "classId",
            "yearPlanId",
            "themeId",
            "weekStart",
            "status",
            "approvals",
            "history",
            "returned",
            "sourceDocKey",
            "adjustments",
            "yearPlanVersion",
            "superseded",
            "durationPolicySnapshot",
            "calendarRevision",
            "effectiveCalendar",
            "orderedThemeIds");
    private static final String CHECK_GOAL = "goal:";
    private static final String CHECK_THEME = "theme:";
    private static final Map<String, String> SIGN_ROLE_LABELS = Map.of(
            ROLE_TEAM_LEADER, "Tổ trưởng",
            ROLE_VICE_PRINCIPAL, "Phó hiệu trưởng",
            ROLE_PRINCIPAL, "Hiệu trưởng");
    private static final Map<String, String> ROLE_LABELS = Map.of(
            ROLE_PRINCIPAL,
            "Hiệu trưởng",
            ROLE_VICE_PRINCIPAL,
            "Phó hiệu trưởng",
            ROLE_TEAM_LEADER,
            "Tổ trưởng nhóm tuổi",
            "TEACHER",
            "Giáo viên");

    private final EduClassDocRepository classDocRepository;
    private final com.carenest.repository.eduplan.EduClassDocReleaseRepository releaseRepository;
    private final EduPlanRepository yearPlanRepository;
    private final EduThemeRepository themeRepository;
    private final com.carenest.repository.eduplan.EduPlanBranchTemplateRepository templateRepository;
    private final EduBranchCalendarStore branchStore;
    private final EduBreakRepository breakRepository;
    private final EduConfigService eduConfigService;
    private final EduWorkflowService eduWorkflowService;
    private final EduSettingsRepository settingsRepository;
    private final EduYearPlanService yearPlanService;
    private final EduPlanAccessPolicy accessPolicy;
    private final ClassroomService classroomService;
    private final StaffAssignmentService staffAssignmentService;
    private final SchoolStructureService schoolStructureService;
    private final AccountService accountService;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final SchoolYearService schoolYearService;
    private final com.carenest.service.notification.NotificationService notificationService;
    private final EduThemeGoals themeGoals;
    private final EduExtendRequestNotifier extendRequestNotifier;

    /** Tuần học của kế hoạch năm: số thứ tự cả năm, thứ Hai đầu tuần, chủ đề. */
    public record TeachingWeek(int no, LocalDate start, Long themeId) {}

    @Override
    @Transactional(readOnly = true)
    public ClassCalendarPreviewResponse previewClassCalendar(
            CurrentUser currentUser, ClassCalendarPreviewRequest request) {
        String logPrefix =
                LOG_PREFIX + "|previewClassCalendar|userId=" + currentUser.userId() + "|classId=" + request.classId();
        log.info("{}|START", logPrefix);
        try {
            requireView(currentUser);
            Long classId = request.classId();
            ClassroomInfoResponse cls = requireClass(classId);
            requireClassDocAuthor(currentUser, cls, EduClassDoc.BRANCH);
            EduPlan plan = requireIssuedPlan(request.yearPlanId(), cls);
            if (isSuperseded(plan.getId())) throw GlobalException.of(ApiCode.YEAR_PLAN_SUPERSEDED);
            var currentBranch =
                    classDocRepository.findByDocKey(expectedKey(EduClassDoc.BRANCH, classId, plan, null, null));
            long actualVersion = currentBranch.map(EduClassDoc::getVersion).orElse(-1L);
            if (request.expectedBranchVersion() == null || request.expectedBranchVersion() != actualVersion)
                throw GlobalException.of(ApiCode.CONCURRENT_UPDATE);
            if (currentBranch.isPresent() && currentBranch.get().getStatus() == EduClassDocStatus.REVIEW)
                throw GlobalException.of(ApiCode.CLASS_DOC_LOCKED);
            List<EduTheme> themes = themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(plan.getId());
            List<EduBreak> breaks = breakRepository.findAllByYearPlanIdOrderBySortOrderAsc(plan.getId());
            List<EduTeachingCalendar.BreakRange> breakRanges = breaks.stream()
                    .map(b -> new EduTeachingCalendar.BreakRange(b.getStartDate(), b.getEndDate()))
                    .toList();

            EduTeachingCalendar.DurationLimits limits = EduTeachingCalendar.FIXED_LIMITS;

            ClassCalendarPreviewRequest.CalendarDraft baseDraft = request.draftCalendar();
            if (baseDraft == null
                    || baseDraft.themeSchedules() == null
                    || baseDraft.themeSchedules().isEmpty()) {
                List<ClassCalendarPreviewRequest.ThemeSchedule> themeSchedules = themes.stream()
                        .map(t -> new ClassCalendarPreviewRequest.ThemeSchedule(
                                t.getId(), t.getStartDate(), t.getEndDate()))
                        .toList();
                baseDraft = new ClassCalendarPreviewRequest.CalendarDraft(themeSchedules, List.of());
            }

            var sourceThemeIds = themes.stream().map(EduTheme::getId).collect(java.util.stream.Collectors.toSet());
            if (baseDraft.themeSchedules().size() != sourceThemeIds.size()
                    || !baseDraft.themeSchedules().stream()
                            .map(ClassCalendarPreviewRequest.ThemeSchedule::themeId)
                            .collect(java.util.stream.Collectors.toSet())
                            .equals(sourceThemeIds)) throw GlobalException.of(ApiCode.THEME_NOT_IN_PLAN);
            validateBranchIdentity(plan.getId(), baseDraft, currentBranch.orElse(null), cls);
            List<Long> orderedThemeIds = request.orderedThemeIds();
            if (orderedThemeIds == null || orderedThemeIds.isEmpty()) {
                orderedThemeIds = baseDraft.themeSchedules().stream()
                        .map(ClassCalendarPreviewRequest.ThemeSchedule::themeId)
                        .toList();
            }

            EduTeachingCalendar.ReorderResult reorderResult =
                    EduTeachingCalendar.reorderThemeBlocks(baseDraft, orderedThemeIds, breakRanges, limits);
            validateBranchIdentity(
                    plan.getId(),
                    calendarDraft(objectMapper.valueToTree(reorderResult.calendar())),
                    currentBranch.orElse(null),
                    cls);

            log.info("{}|END", logPrefix);
            return new ClassCalendarPreviewResponse(
                    reorderResult.calendar(), reorderResult.countsBefore(), reorderResult.countsAfter(), actualVersion);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    /** Nội dung JSON của hồ sơ lớp; lịch nhánh dựng từ bảng edu_branches (V267). */
    private ObjectNode docContent(EduClassDoc doc) {
        return EduClassDoc.BRANCH.equals(doc.getKind()) ? branchStore.contentOf(doc) : readObject(doc.getContent());
    }

    private ClassCalendarPreviewRequest.CalendarDraft calendarDraft(ObjectNode doc) {
        return new ClassCalendarPreviewRequest.CalendarDraft(
                objectMapper.convertValue(
                        doc.path("themeSchedules"),
                        new tools.jackson.core.type.TypeReference<
                                List<ClassCalendarPreviewRequest.ThemeSchedule>>() {}),
                objectMapper.convertValue(
                        doc.path("branches"),
                        new tools.jackson.core.type.TypeReference<
                                List<ClassCalendarPreviewRequest.BranchSchedule>>() {}));
    }

    private void validateBranchIdentity(
            Long planId,
            ClassCalendarPreviewRequest.CalendarDraft draft,
            EduClassDoc current,
            ClassroomInfoResponse cls) {
        var sourceThemes = themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(planId);
        var themesById = sourceThemes.stream().collect(Collectors.toMap(EduTheme::getId, Function.identity()));
        var themeIds = themesById.keySet();
        if (draft.themeSchedules() == null
                || draft.themeSchedules().size() != themeIds.size()
                || !draft.themeSchedules().stream()
                        .map(ClassCalendarPreviewRequest.ThemeSchedule::themeId)
                        .collect(Collectors.toSet())
                        .equals(themeIds)) throw GlobalException.of(ApiCode.THEME_NOT_IN_PLAN);
        if (!draft.themeSchedules().stream()
                .map(ClassCalendarPreviewRequest.ThemeSchedule::themeId)
                .toList()
                .equals(sourceThemes.stream().map(EduTheme::getId).toList())) {
            throw GlobalException.of(ApiCode.EDUCATION_CALENDAR_INVALID, "thứ tự chủ đề lớn chỉ đọc");
        }
        for (var theme : draft.themeSchedules()) {
            EduTheme source = themesById.get(theme.themeId());
            if (!Objects.equals(theme.startDate(), source.getStartDate())
                    || !Objects.equals(theme.endDate(), source.getEndDate())) {
                throw GlobalException.of(ApiCode.EDUCATION_CALENDAR_INVALID, "chủ đề lớn chỉ đọc");
            }
            if (theme.startDate() != null && theme.startDate().isBefore(cls.yearStart())
                    || theme.endDate() != null && theme.endDate().isAfter(cls.yearEnd()))
                throw GlobalException.of(ApiCode.EDUCATION_CALENDAR_INVALID, "chủ đề phải nằm trong năm học");
        }
        var templates = templateRepository.findAllByYearPlanIdOrderBySortOrderAsc(planId).stream()
                .collect(Collectors.toMap(
                        com.carenest.entity.eduplan.EduPlanBranchTemplate::getId, Function.identity()));
        Map<String, JsonNode> previous = new java.util.HashMap<>();
        if (current != null)
            branchStore
                    .rawContent(current)
                    .path("branches")
                    .forEach(b -> previous.put(b.path("key").asText(), b));
        Set<String> keys = new HashSet<>();
        for (var branch :
                draft.branches() == null ? List.<ClassCalendarPreviewRequest.BranchSchedule>of() : draft.branches()) {
            try {
                if (!java.util.UUID.fromString(branch.key()).toString().equalsIgnoreCase(branch.key()))
                    throw new IllegalArgumentException();
            } catch (RuntimeException ex) {
                throw GlobalException.of(ApiCode.EDUCATION_CALENDAR_INVALID, "mã nhánh phải là UUID");
            }
            if (!keys.add(branch.key())
                    || !themeIds.contains(branch.themeId())
                    || branch.name() != null && branch.name().length() > 150)
                throw GlobalException.of(ApiCode.EDUCATION_CALENDAR_INVALID, "nhánh trùng mã hoặc sai chủ đề");
            if (branch.sourceTemplateId() != null
                    && (!templates.containsKey(branch.sourceTemplateId())
                            || !templates
                                    .get(branch.sourceTemplateId())
                                    .getThemeId()
                                    .equals(branch.themeId())))
                throw GlobalException.of(ApiCode.CURRICULUM_SOURCE_INVALID);
            JsonNode old = previous.get(branch.key());
            if (old != null
                    && (old.path("themeId").asLong() != branch.themeId()
                            || !java.util.Objects.equals(
                                    old.hasNonNull("sourceTemplateId")
                                            ? old.path("sourceTemplateId").asLong()
                                            : null,
                                    branch.sourceTemplateId())))
                throw GlobalException.of(ApiCode.CURRICULUM_SOURCE_INVALID);
        }
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public BranchFilePreviewResponse previewBranchFile(
            CurrentUser currentUser, Long classId, Long yearPlanId, MultipartFile file) {
        String logPrefix = LOG_PREFIX + "|previewBranchFile|userId=" + currentUser.userId() + "|classId=" + classId
                + "|yearPlanId=" + yearPlanId;
        log.info("{}|START", logPrefix);
        try {
            LocalDate today = LocalDate.now(clock);
            ClassroomInfoResponse authorClass = requireClass(classId);
            requireClassDocAuthor(currentUser, authorClass, EduClassDoc.BRANCH);
            ClassroomInfoResponse cls = requireClass(classId);
            EduPlan plan = requireIssuedPlan(yearPlanId, cls);
            if (isSuperseded(plan.getId())) throw GlobalException.of(ApiCode.YEAR_PLAN_SUPERSEDED);
            // Spec 003: lịch nhánh khóa khi có kế hoạch giáo dục chủ đề đang Chờ duyệt
            if (semesterInReview(classId, plan.getId())) throw GlobalException.of(ApiCode.CLASS_DOC_SUBMITTED);
            if (file == null || file.isEmpty()) throw GlobalException.of(ApiCode.BRANCH_FILE_UNSUPPORTED);
            if (file.getSize() > 2L * 1024 * 1024) throw GlobalException.of(ApiCode.BRANCH_FILE_TOO_LARGE);
            BranchFileTable.Parsed parsed;
            try {
                parsed = BranchFileTable.interpret(GoalFileGrid.read(file.getOriginalFilename(), file.getBytes()));
            } catch (java.io.IOException ex) {
                throw GlobalException.withCause(ApiCode.BRANCH_FILE_UNSUPPORTED, ex);
            } catch (GlobalException ex) {
                if (ex.getApiCode() == ApiCode.GOAL_FILE_TOO_LARGE)
                    throw GlobalException.withCause(ApiCode.BRANCH_FILE_TOO_LARGE, ex);
                if (ex.getApiCode() == ApiCode.GOAL_FILE_UNSUPPORTED)
                    throw GlobalException.withCause(ApiCode.BRANCH_FILE_UNSUPPORTED, ex);
                throw ex;
            }
            List<EduTheme> themes = themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(plan.getId());
            Map<String, List<EduTheme>> byName =
                    themes.stream().collect(Collectors.groupingBy(t -> BranchFileTable.normalized(t.getName())));
            Map<Long, List<TeachingWeek>> weeks = teachingWeeks(classId, plan.getId(), true).stream()
                    .collect(Collectors.groupingBy(TeachingWeek::themeId));
            Map<Long, Integer> positions = new java.util.HashMap<>();
            List<BranchFilePreviewResponse.Match> matches = new ArrayList<>();
            List<BranchFilePreviewResponse.Warning> warnings = new ArrayList<>(parsed.warnings());
            for (var entry : parsed.entries()) {
                List<EduTheme> candidates =
                        byName.getOrDefault(BranchFileTable.normalized(entry.themeName()), List.of());
                if (candidates.size() != 1) {
                    warnings.add(new BranchFilePreviewResponse.Warning(
                            entry.row(),
                            candidates.isEmpty()
                                    ? "Chủ đề không khớp với kế hoạch năm"
                                    : "Có nhiều chủ đề trùng tên, chưa thể ghép tên nhánh"));
                    continue;
                }
                EduTheme theme = candidates.getFirst();
                List<TeachingWeek> slots = weeks.getOrDefault(theme.getId(), List.of());
                int position = positions.getOrDefault(theme.getId(), 0);
                if (position >= slots.size()) {
                    warnings.add(new BranchFilePreviewResponse.Warning(
                            entry.row(), "Tên nhánh thừa so với số tuần học của chủ đề"));
                    continue;
                }
                matches.add(new BranchFilePreviewResponse.Match(
                        entry.row(),
                        theme.getId(),
                        theme.getName(),
                        slots.get(position).start(),
                        entry.name()));
                positions.put(theme.getId(), position + 1);
            }
            log.info("{}|END", logPrefix);
            return new BranchFilePreviewResponse(List.copyOf(matches), List.copyOf(warnings));
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void requireThemeAuthor(CurrentUser currentUser, Long classroomId) {
        String logPrefix =
                LOG_PREFIX + "|requireThemeAuthor|userId=" + currentUser.userId() + "|classId=" + classroomId;
        log.info("{}|START", logPrefix);
        try {
            requireView(currentUser);
            ClassroomInfoResponse cls = requireClass(classroomId);
            LocalDate today = LocalDate.now(clock);
            if (visibleClasses(currentUser, cls.schoolYearId(), today).stream().noneMatch(c -> c.id().equals(cls.id())))
                throw GlobalException.of(ApiCode.CLASS_ACCESS_DENIED);
            schoolYearService.checkPlanYearWritable(cls.schoolYearId()); // EDU-89
            requireClassDocAuthor(currentUser, cls, EduClassDoc.THEME);
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional
    public EduClassDoc requireDayAccess(CurrentUser currentUser, String docKey, boolean write) {
        String logPrefix = LOG_PREFIX + "|requireDayAccess|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            requireView(currentUser);
            EduClassDoc found = classDocRepository
                    .findByDocKey(docKey)
                    .orElseThrow(() -> GlobalException.of(ApiCode.THEME_PLAN_NOT_FOUND));
            if (write) {
                settingsRepository.findForShare().orElseThrow(() -> GlobalException.of(ApiCode.CONFIG_MISSING));
                yearPlanRepository.findForUpdateById(found.getYearPlanId()).orElseThrow();
            }
            EduClassDoc doc =
                    write ? classDocRepository.findForUpdateById(found.getId()).orElseThrow() : found;
            // EDU-81: học liệu chỉ thuộc kế hoạch giáo dục ngày
            if (!EduClassDoc.DAY.equals(doc.getKind())) throw GlobalException.of(ApiCode.RESOURCE_DAY_ONLY);
            ClassroomInfoResponse cls = requireClass(doc.getClassroomId());
            LocalDate today = LocalDate.now(clock);
            if (visibleClasses(currentUser, cls.schoolYearId(), today).stream().noneMatch(c -> c.id().equals(cls.id())))
                throw GlobalException.of(ApiCode.CLASS_ACCESS_DENIED);
            if (!write && !isClassDocAuthor(currentUser, cls, EduClassDoc.DOSSIER)) {
                EduClassDoc root = dossierOf(doc).orElse(null);
                if (root == null || !canReadLiveRoot(currentUser, cls, root))
                    throw GlobalException.of(ApiCode.EDU_PLAN_NOT_RELEASED);
            }
            if (write) {
                schoolYearService.checkPlanYearWritable(cls.schoolYearId()); // EDU-89
                requireClassDocAuthor(currentUser, cls, doc.getKind());
                // Như lưu giáo án ngày: kế hoạch giáo dục ngày chứa nó phải còn Nháp (chờ duyệt/ban hành ⇒ khóa)
                boolean dossierDraft =
                        dossierOf(doc).map(r -> r.getStatus().editable()).orElse(false);
                if (doc.getStatus() == EduClassDocStatus.REVIEW || !dossierDraft)
                    throw GlobalException.of(ApiCode.CLASS_DOC_LOCKED);
                // EDU-26: học liệu của tài liệu trên phiên bản đã thay thế cũng chỉ xem
                if (isSuperseded(doc.getYearPlanId())) throw GlobalException.of(ApiCode.YEAR_PLAN_SUPERSEDED);
            }
            log.info("{}|END", logPrefix);
            return doc;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public EduClassDocStatus dayStatus(EduClassDoc day) {
        if (day.getStatus() == EduClassDocStatus.REVIEW) return EduClassDocStatus.REVIEW;
        return dossierOf(day).map(EduClassDoc::getStatus).orElse(day.getStatus());
    }

    private Optional<EduClassDoc> dossierOf(EduClassDoc day) {
        return classDocRepository.findByDocKey(dossierKey(day.getClassroomId(), day.getThemeId()));
    }

    private boolean canReadLiveRoot(CurrentUser user, ClassroomInfoResponse cls, EduClassDoc root) {
        if (isClassDocAuthor(user, cls, root.getKind()) || root.getStatus() == EduClassDocStatus.APPROVED) return true;
        return root.getStatus() == EduClassDocStatus.REVIEW
                && eduWorkflowService.loadPolicy(EduClassDoc.policyType(root.getKind())).reviewers().stream()
                        .anyMatch(role -> accessPolicy.canReviewClassDoc(
                                user,
                                EduClassDoc.policyType(root.getKind()),
                                role,
                                cls.schoolYearId(),
                                cls.ageGroupId(),
                                cls.id()));
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ClassDocsResponse getClassDocs(CurrentUser currentUser, Long schoolYearId) {
        return getClassDocs(currentUser, schoolYearId, false, false);
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ClassDocsResponse getClassDocsForReview(CurrentUser currentUser, Long schoolYearId) {
        return getClassDocs(currentUser, schoolYearId, false, true);
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ClassDocsResponse getClassDocsOverdueView(CurrentUser currentUser, Long schoolYearId, Long classId) {
        String logPrefix =
                LOG_PREFIX + "|getClassDocsOverdueView|userId=" + currentUser.userId() + "|classId=" + classId;
        log.info("{}|START", logPrefix);
        try {
            requireOverdueRead(currentUser, schoolYearId);
            ClassDocsResponse docs = getClassDocs(currentUser, schoolYearId, false, false, classId, null, null, true);
            log.info("{}|END", logPrefix);
            return docs;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ClassDocsResponse getClassDocsOfClass(
            CurrentUser currentUser, Long schoolYearId, boolean reviewView, Long classId) {
        String logPrefix = LOG_PREFIX + "|getClassDocsOfClass|userId=" + currentUser.userId() + "|classId=" + classId;
        log.info("{}|START", logPrefix);
        try {
            // Trang của một lớp chỉ cần tài liệu lớp đó (Tiền 25/11/2026); danh sách lớp, nhân sự giữ đủ cho ô chọn lớp
            ClassDocsResponse docs = getClassDocs(currentUser, schoolYearId, false, reviewView, classId);
            ClassDocsResponse all =
                    getClassDocs(currentUser, schoolYearId, false, false, null, ids -> List.of(), Set.of());
            var result = new ClassDocsResponse(
                    docs.branchPlans(),
                    docs.classThemePlans(),
                    docs.weekPlans(),
                    all.classes(),
                    all.staff(),
                    docs.creationCapabilities(),
                    docs.semesterPackages(),
                    docs.themeDossiers(),
                    docs.dayPlans(),
                    docs.semesterConfigMissing());
            log.info("{}|END", logPrefix);
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ClassDocsResponse getBranchView(CurrentUser user, Long schoolYearId, Long classId) {
        ClassDocsResponse choices =
                getClassDocs(user, schoolYearId, false, false, null, ids -> List.of(), Set.of(), false, true);
        if (classId == null
                || choices.classes().stream().noneMatch(cls -> cls.id().equals(classId.toString()))) {
            return choices;
        }
        ClassDocsResponse docs = getClassDocs(user, schoolYearId, false, false, classId, null, null, false, true);
        return new ClassDocsResponse(
                docs.branchPlans(),
                List.of(),
                List.of(),
                choices.classes(),
                choices.staff(),
                docs.creationCapabilities(),
                docs.semesterPackages(),
                docs.themeDossiers(),
                List.of(),
                docs.semesterConfigMissing(),
                choices.fixedBranchAgeGroups());
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ClassDocsResponse getOverdueClassDocs(CurrentUser currentUser, Long schoolYearId) {
        requireOverdueRead(currentUser, schoolYearId);
        // edu-list-paging: bảng quá hạn chỉ cần gói/hồ sơ chưa ban hành ⇒ nạp chúng + thành phần, không nạp cả trường
        return getClassDocs(currentUser, schoolYearId, true, false, null, this::unreleasedRootsWithMembers, null);
    }

    private List<EduClassDoc> unreleasedRootsWithMembers(List<Long> classIds) {
        List<EduClassDoc> roots = classDocRepository.findSummaryCandidates(
                classIds,
                false,
                List.of(EduClassDoc.SEMESTER, EduClassDoc.DOSSIER),
                false,
                List.of(EduClassDocStatus.DRAFT, EduClassDocStatus.REVIEW),
                null,
                null);
        // EDU-109 (Tiền 06/12/2026, cùng EDU-26): bản tổ đã có phiên bản mới ⇒ hồ sơ Nháp/Trả lại không gửi được nữa,
        // bỏ khỏi màn quá hạn; hồ sơ Chờ duyệt vẫn giữ để Hiệu trưởng mở hạn duyệt
        Map<Long, Boolean> superseded = new HashMap<>();
        roots = roots.stream()
                .filter(r -> r.getStatus() == EduClassDocStatus.REVIEW
                        || !superseded.computeIfAbsent(r.getYearPlanId(), this::isSuperseded))
                .toList();
        return withMembers(roots, null);
    }

    private static final Set<String> SUMMARY_MEMBER_KINDS =
            Set.of(EduClassDoc.SEMESTER, EduClassDoc.DOSSIER, EduClassDoc.BRANCH);

    /**
     * Hồ sơ + thành phần cùng lớp và cùng kế hoạch tổ (để hạn, mục thiếu, khóa tính đúng như danh sách đầy đủ).
     * memberKinds: chỉ nạp các loại này (null = mọi loại).
     */
    private List<EduClassDoc> withMembers(List<EduClassDoc> roots, Set<String> memberKinds) {
        if (roots.isEmpty()) return List.of();
        Set<String> pairs = roots.stream()
                .map(d -> d.getClassroomId() + ":" + d.getYearPlanId())
                .collect(Collectors.toSet());
        Map<Long, EduClassDoc> loaded = new LinkedHashMap<>();
        roots.forEach(d -> loaded.put(d.getId(), d));
        Set<Long> classIds = roots.stream().map(EduClassDoc::getClassroomId).collect(Collectors.toSet());
        Set<Long> planIds = roots.stream()
                .map(EduClassDoc::getYearPlanId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        (planIds.isEmpty()
                        ? List.<EduClassDoc>of()
                        : memberKinds == null
                                ? classDocRepository.findAllByClassroomIdInAndYearPlanIdIn(classIds, planIds)
                                : classDocRepository.findAllByClassroomIdInAndYearPlanIdInAndKindIn(
                                        classIds, planIds, memberKinds))
                .stream()
                        .filter(d -> pairs.contains(d.getClassroomId() + ":" + d.getYearPlanId()))
                        .forEach(d -> loaded.putIfAbsent(d.getId(), d));
        return loaded.values().stream()
                .sorted(java.util.Comparator.comparing(EduClassDoc::getId))
                .toList();
    }

    // Danh sách gọn (edu-list-paging, Tiền 25/11/2026): chỉ giữ trường nhận diện, trạng thái, hạn, quyền; bỏ nội dung
    // soạn
    private static final List<String> SUMMARY_FIELDS = List.of(
            "id",
            "kind",
            "classId",
            "yearPlanId",
            "themeId",
            "themeIds",
            "semesterNo",
            "weekStart",
            "date",
            "status",
            "waitingRole",
            "version",
            "dossierVersion",
            "yearPlanVersion",
            "superseded",
            "returned",
            "unreleased",
            "canRevise",
            "canDiscardRevision",
            "containerKey",
            "containerStatus",
            "deadline",
            "deadlineState",
            "daysLeft",
            "reviewDeadline",
            "extendedTo",
            "blockedReason",
            "dayComposeBlocked",
            "themeSemesterNo",
            "semesterVersion",
            // "missing" (mục còn thiếu) cần kế hoạch tuần/giáo án ngày ⇒ không có ở bản gọn, trang soạn tự tính
            "completedAt",
            // EDU-112 (4)–(5): các lần ban hành (bản cũ, mới) cho trang danh sách phiên bản
            "releases",
            "everReleased",
            "review",
            "approvals",
            "permissions",
            // Tên nhánh theo tuần của chủ đề nhánh (nhỏ): trang toàn trường đếm tuần đã đặt tên
            "names");
    // Lịch sử chỉ giữ vài mục cuối (người gửi, ghi chú gửi, trả lại)
    private static final int SUMMARY_HISTORY = 5;

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public PageResponse<ObjectNode> getClassDocSummaries(
            CurrentUser currentUser, Long schoolYearId, boolean reviewView, ClassDocSummaryFilter filter) {
        String logPrefix = LOG_PREFIX + "|getClassDocSummaries|userId=" + currentUser.userId() + "|schoolYearId="
                + schoolYearId + "|classId=" + filter.classId();
        log.info("{}|START", logPrefix);
        try {
            requireView(currentUser);
            int size = Math.max(1, Math.min(filter.size(), 100));
            int page = Math.max(0, filter.page());
            // Lớp trong phạm vi người xem (rẻ), lọc theo lớp/nhóm lớp yêu cầu; tài liệu lọc + phân trang ở truy vấn DB
            List<ClassroomInfoResponse> classes =
                    visibleClasses(currentUser, schoolYearId, LocalDate.now(clock)).stream()
                            .filter(c ->
                                    filter.classId() == null || filter.classId().equals(c.id()))
                            .filter(c -> filter.classIds() == null
                                    || filter.classIds().isEmpty()
                                    || filter.classIds().contains(String.valueOf(c.id())))
                            .toList();
            List<Long> classIds =
                    classes.stream().map(ClassroomInfoResponse::id).toList();
            if (classIds.isEmpty()) {
                log.info("{}|END", logPrefix);
                return new PageResponse<>(List.of(), page, size, 0, 0);
            }
            boolean allKinds = filter.kinds() == null || filter.kinds().isEmpty();
            List<EduClassDocStatus> statuses = filter.myTurn()
                    ? List.of(EduClassDocStatus.REVIEW)
                    : filter.statuses() == null
                            ? List.of()
                            : filter.statuses().stream()
                                    .map(s -> {
                                        try {
                                            return EduClassDocStatus.valueOf(s);
                                        } catch (IllegalArgumentException ex) {
                                            throw GlobalException.of(ApiCode.INVALID_VALUE, "trạng thái");
                                        }
                                    })
                                    .toList();
            // Danh sách rỗng trong IN không hợp lệ ⇒ giá trị giả khi không lọc trường đó
            List<String> kinds = allKinds ? List.of("-") : List.copyOf(filter.kinds());
            List<EduClassDocStatus> statusArg = statuses.isEmpty() ? List.of(EduClassDocStatus.DRAFT) : statuses;
            Long themeId = filter.themeId() == null ? null : Long.valueOf(filter.themeId());

            List<EduClassDoc> pageDocs;
            long total;
            if (filter.myTurn()) {
                // Hồ sơ Chờ duyệt (ít) trong phạm vi; dựng node gọn chỉ cho chúng để giữ đúng luật hàng chờ cũ (EDU-93)
                List<EduClassDoc> candidates = classDocRepository.findSummaryCandidates(
                        classIds, allKinds, kinds, false, statusArg, filter.semesterNo(), themeId);
                Set<Long> candidateIds =
                        candidates.stream().map(EduClassDoc::getId).collect(Collectors.toSet());
                ClassDocsResponse first =
                        getClassDocs(currentUser, schoolYearId, false, true, null, ids -> candidates, candidateIds);
                Map<Long, ClassroomInfoResponse> byId =
                        classes.stream().collect(Collectors.toMap(ClassroomInfoResponse::id, c -> c, (a, b) -> a));
                var scope = accessPolicy.classScopeSnapshot(currentUser, schoolYearId);
                Set<String> inQueue = nodesOf(first)
                        .filter(n -> inReviewQueue(n, scope, byId))
                        .map(n -> n.path("id").asString(""))
                        .collect(Collectors.toSet());
                List<EduClassDoc> eligible = candidates.stream()
                        .filter(d -> inQueue.contains(d.getDocKey()))
                        .toList();
                total = eligible.size();
                int from = Math.min(page * size, eligible.size());
                pageDocs = eligible.subList(from, Math.min(from + size, eligible.size()));
            } else {
                var found = classDocRepository.findSummaryPage(
                        classIds,
                        allKinds,
                        kinds,
                        statuses.isEmpty(),
                        statusArg,
                        filter.semesterNo(),
                        themeId,
                        !filter.currentOnly(),
                        supersededTeamPlanIds(classIds),
                        reviewView,
                        authorClassIds(currentUser, classes, kinds),
                        org.springframework.data.domain.PageRequest.of(
                                page, size, org.springframework.data.domain.Sort.by("id")));
                total = found.getTotalElements();
                pageDocs = found.getContent();
            }
            List<ObjectNode> items = List.of();
            if (!pageDocs.isEmpty()) {
                // Chỉ dựng node cho hồ sơ của trang; nạp kèm thành phần (cùng lớp + kế hoạch tổ) để hạn, mục thiếu đúng
                Set<Long> pageIds = pageDocs.stream().map(EduClassDoc::getId).collect(Collectors.toSet());
                // Danh sách chỉ hiện tiêu đề/trạng thái/hạn (Tiền 25/11/2026): nạp kèm lịch nhánh (cho hạn theo ngày
                // chủ
                // đề), không nạp kế hoạch tuần/giáo án ngày
                List<EduClassDoc> loaded = withMembers(pageDocs, SUMMARY_MEMBER_KINDS);
                ClassDocsResponse built = getClassDocs(
                        currentUser, schoolYearId, false, reviewView || filter.myTurn(), null, ids -> loaded, pageIds);
                Map<String, ObjectNode> byKey = nodesOf(built)
                        .collect(Collectors.toMap(n -> n.path("id").asString(""), n -> n, (a, b) -> a));
                // EDU-112: tra gói theo đúng lớp, nguồn tổ và học kỳ, kể cả khi gói nằm ngoài trang.
                Map<String, EduClassDoc> semesters = loaded.stream()
                        .filter(d -> EduClassDoc.SEMESTER.equals(d.getKind()))
                        .collect(Collectors.toMap(EduClassDoc::getDocKey, d -> d));
                for (EduClassDoc doc : pageDocs) {
                    if (!EduClassDoc.DOSSIER.equals(doc.getKind())) continue;
                    ObjectNode node = byKey.get(doc.getDocKey());
                    if (node == null || !node.has("themeSemesterNo")) continue;
                    String key = semesterKey(
                            doc.getClassroomId(),
                            doc.getYearPlanId(),
                            node.path("themeSemesterNo").asInt());
                    EduClassDoc semester = semesters.get(key);
                    if (semester != null) putSemesterVersions(node, releasesOfRoot(semester));
                }
                items = pageDocs.stream()
                        .map(d -> byKey.get(d.getDocKey()))
                        .filter(Objects::nonNull)
                        .map(EduClassDocServiceImpl::summaryOf)
                        .toList();
                putThemeNames(items);
            }
            var result = new PageResponse<>(items, page, size, total, (int) ((total + size - 1) / size));
            log.info("{}|END", logPrefix);
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ObjectNode getClassDoc(CurrentUser currentUser, String kind, String docKey) {
        String logPrefix = LOG_PREFIX + "|getClassDoc|userId=" + currentUser.userId() + "|kind=" + kind;
        log.info("{}|START", logPrefix);
        try {
            EduClassDoc doc = classDocRepository
                    .findByDocKey(docKey)
                    .filter(d -> kind.equals(d.getKind()))
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_DOC_NOT_FOUND));
            ClassroomInfoResponse cls = requireClass(doc.getClassroomId());
            // Cùng đường dựng như danh sách (một lớp) ⇒ cùng luật xem EDU-73, G94-442 và cờ can*
            ClassDocsResponse one = getClassDocs(currentUser, cls.schoolYearId(), false, false, cls.id());
            ObjectNode node = java.util.stream.Stream.of(
                            one.semesterPackages(),
                            one.themeDossiers(),
                            one.branchPlans(),
                            one.classThemePlans(),
                            one.weekPlans(),
                            one.dayPlans())
                    .flatMap(List::stream)
                    .filter(n -> docKey.equals(n.path("id").asString(""))
                            && kind.equals(n.path("kind").asString("")))
                    .findFirst()
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_DOC_NOT_FOUND));
            // EDU-73/80: tiến độ chỉ cho người soạn bản nháp hiện tại, không lộ nội dung qua bản ban hành.
            if (EduClassDoc.SEMESTER.equals(kind)
                    && doc.getStatus() == EduClassDocStatus.DRAFT
                    && !node.path("releasedView").asBoolean(false)
                    && isClassDocAuthor(currentUser, cls, kind)) {
                var year = schoolYearService
                        .findSchoolYearDetail(cls.schoolYearId())
                        .orElse(null);
                if (year != null && EduSemesters.configured(year)) {
                    var docs = classDocRepository.findAllByClassroomIdAndYearPlanId(cls.id(), doc.getYearPlanId());
                    var gaps = semesterGaps(
                            doc,
                            docs,
                            year,
                            teachingWeeks(cls.id(), doc.getYearPlanId(), true),
                            eduConfigService.getEduConfig().weekRows(),
                            breakRepository.findAllByYearPlanIdOrderBySortOrderAsc(doc.getYearPlanId()));
                    node.put("unplacedCount", EduThemeGaps.count(gaps));
                }
            }
            log.info("{}|END", logPrefix);
            return node;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ClassDocContextResponse getClassDocContext(CurrentUser currentUser, Long schoolYearId) {
        String logPrefix = LOG_PREFIX + "|getClassDocContext|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            // Không nạp tài liệu: trang danh sách chỉ cần lớp, nhân sự (quyền tạo hồ sơ cần tài liệu ⇒ để trang soạn
            // tải)
            ClassDocsResponse all =
                    getClassDocs(currentUser, schoolYearId, false, false, null, ids -> List.of(), Set.of());
            var result =
                    new ClassDocContextResponse(all.classes(), all.staff(), List.of(), all.semesterConfigMissing());
            log.info("{}|END", logPrefix);
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private static java.util.stream.Stream<ObjectNode> nodesOf(ClassDocsResponse docs) {
        return java.util.stream.Stream.of(
                        docs.semesterPackages(),
                        docs.themeDossiers(),
                        docs.branchPlans(),
                        docs.classThemePlans(),
                        docs.weekPlans(),
                        docs.dayPlans())
                .flatMap(List::stream);
    }

    /**
     * Cùng điều kiện hàng chờ cũ của Web (EDU-93): hồ sơ Chờ duyệt mà người xem đúng lượt (có quyền duyệt/trả lại) hoặc
     * giữ một vai trò trong chuỗi duyệt; Tổ trưởng chỉ nhóm tuổi mình phụ trách.
     */
    private static boolean inReviewQueue(
            ObjectNode node, EduPlanAccessPolicy.ClassScopeSnapshot scope, Map<Long, ClassroomInfoResponse> classes) {
        if (!EduClassDocStatus.REVIEW.name().equals(node.path("status").asString(""))) return false;
        JsonNode p = node.path("permissions");
        if (p.path("canApprove").asBoolean(false)
                || p.path("canIssue").asBoolean(false)
                || p.path("canReject").asBoolean(false)
                || p.path("canReturn").asBoolean(false)) return true;
        ClassroomInfoResponse cls =
                classes.get(Long.valueOf(node.path("classId").asString("0")));
        if (cls == null) return false;
        for (JsonNode role : node.path("review").path("roles")) {
            EduWorkflowPolicy.Role r;
            try {
                r = EduWorkflowPolicy.Role.valueOf(role.asString(""));
            } catch (IllegalArgumentException ex) {
                continue;
            }
            if (!scope.roles().contains(r)) continue;
            if (r != EduWorkflowPolicy.Role.TEAM_LEADER || scope.leaderAges().contains(cls.ageGroupId())) return true;
        }
        return false;
    }

    /**
     * Bản gọn kèm tên + số thứ tự chủ đề (thứ tự theo ngày bắt đầu, chủ đề chưa có ngày không đánh số) để trang danh
     * sách không phải tải chi tiết kế hoạch tổ chỉ để lấy tên.
     */
    void putThemeNames(List<ObjectNode> items) {
        Map<String, List<EduTheme>> themesByPlan = new HashMap<>();
        for (ObjectNode item : items) {
            String themeId = item.path("themeId").asString("");
            String planId = item.path("yearPlanId").asString("");
            if (themeId.isEmpty() || planId.isEmpty() || "null".equals(planId)) continue;
            List<EduTheme> themes = themesByPlan.computeIfAbsent(
                    planId,
                    id -> themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(Long.valueOf(id)).stream()
                            .filter(t -> t.getStartDate() != null && t.getEndDate() != null)
                            .sorted(Comparator.comparing(EduTheme::getStartDate))
                            .toList());
            for (int i = 0; i < themes.size(); i++) {
                if (!themeId.equals(String.valueOf(themes.get(i).getId()))) continue;
                item.put("themeName", themes.get(i).getName());
                item.put("themeNo", i + 1);
            }
        }
    }

    // Các lần ban hành được nạp sẵn theo thời điểm tăng dần. Bản ngày đã ban hành giữ
    // phiên bản chủ đề có hiệu lực lúc đó, ngay cả khi học kỳ đã được điều chỉnh sau này.
    static void putSemesterVersions(ObjectNode dossier, List<EduClassDocRelease> versions) {
        // Chỉ gọi khi đã tìm đúng gói. Trước lần ban hành đầu, gói đang ở phiên bản 1
        // như workingVersionOf trên danh sách chủ đề (hồ sơ ngày cũ trước EDU-118).
        long current = versions.isEmpty() ? 1L : versions.getLast().getDossierVersion();
        dossier.put("semesterVersion", current);
        for (JsonNode release : dossier.path("releases")) {
            Instant at = Instant.parse(release.path("releasedAt").asString());
            long effective = 1L;
            for (EduClassDocRelease version : versions.reversed()) {
                if (version.getReleasedAt().isAfter(at)) continue;
                effective = version.getDossierVersion();
                break;
            }
            ((ObjectNode) release).put("semesterVersion", effective);
        }
    }

    static ObjectNode summaryOf(ObjectNode node) {
        ObjectNode summary = node.objectNode();
        for (String field : SUMMARY_FIELDS) if (node.has(field)) summary.set(field, node.get(field));
        JsonNode history = node.path("history");
        if (history.isArray()) {
            ArrayNode tail = summary.putArray("history");
            for (int i = Math.max(0, history.size() - SUMMARY_HISTORY); i < history.size(); i++)
                tail.add(history.get(i));
        }
        return summary;
    }

    private ClassDocsResponse getClassDocs(
            CurrentUser currentUser, Long schoolYearId, boolean deadlineBoard, boolean reviewView) {
        return getClassDocs(currentUser, schoolYearId, deadlineBoard, reviewView, null);
    }

    private ClassDocsResponse getClassDocs(
            CurrentUser currentUser, Long schoolYearId, boolean deadlineBoard, boolean reviewView, Long onlyClassId) {
        return getClassDocs(currentUser, schoolYearId, deadlineBoard, reviewView, onlyClassId, null, null);
    }

    /**
     * onlyClassId: chỉ dựng tài liệu của một lớp (chi tiết, lọc theo lớp) để không phải đọc cả trường.
     * loadDocs: thay cách nạp tài liệu (theo id lớp trong phạm vi) để chỉ nạp hồ sơ của một trang + thành phần của chúng;
     * outputIds: chỉ dựng node cho các id này (null = mọi tài liệu đã nạp). Edu-list-paging, Tiền 25/11/2026.
     */
    private ClassDocsResponse getClassDocs(
            CurrentUser currentUser,
            Long schoolYearId,
            boolean deadlineBoard,
            boolean reviewView,
            Long onlyClassId,
            java.util.function.Function<List<Long>, List<EduClassDoc>> loadDocs,
            Set<Long> outputIds) {
        return getClassDocs(
                currentUser, schoolYearId, deadlineBoard, reviewView, onlyClassId, loadDocs, outputIds, false);
    }

    private ClassDocsResponse getClassDocs(
            CurrentUser currentUser,
            Long schoolYearId,
            boolean deadlineBoard,
            boolean reviewView,
            Long onlyClassId,
            java.util.function.Function<List<Long>, List<EduClassDoc>> loadDocs,
            Set<Long> outputIds,
            boolean viewOnly) {
        return getClassDocs(
                currentUser,
                schoolYearId,
                deadlineBoard,
                reviewView,
                onlyClassId,
                loadDocs,
                outputIds,
                viewOnly,
                false);
    }

    private ClassDocsResponse getClassDocs(
            CurrentUser currentUser,
            Long schoolYearId,
            boolean deadlineBoard,
            boolean reviewView,
            Long onlyClassId,
            Function<List<Long>, List<EduClassDoc>> loadDocs,
            Set<Long> outputIds,
            boolean viewOnly,
            boolean branchView) {
        String logPrefix =
                LOG_PREFIX + "|getClassDocs|userId=" + currentUser.userId() + "|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            requireView(currentUser);
            LocalDate today = LocalDate.now(clock);
            boolean schoolwideBranch = branchView
                    && (accessPolicy.isPrincipal(currentUser)
                            || (accessPolicy.isVicePrincipal(currentUser)
                                    && accessPolicy.hasPermission(
                                            currentUser, com.carenest.utils.enums.Permission.EDU_ACADEMIC_DUTY)));
            Set<Long> branchGroups = new LinkedHashSet<>(
                    branchView && !schoolwideBranch
                            ? staffAssignmentService.findScopedTeamLeaderAgeGroupIds(
                                    currentUser.userId(), schoolYearId, today)
                            : Set.of());
            // EDU-98 (Tiền 30/11/2026): Tổ trưởng dạy lớp ở nhóm tuổi khác vẫn thấy lớp mình, nhóm cố định gồm cả nhóm
            // lớp đó
            Set<Long> taughtClasses = branchGroups.isEmpty()
                    ? Set.of()
                    : staffAssignmentService.findCurrentTeacherClassroomIds(currentUser.userId(), today);
            List<ClassroomInfoResponse> visible = schoolwideBranch || !branchGroups.isEmpty()
                    ? classroomService.findYearClassrooms(schoolYearId).stream()
                            .filter(cls -> schoolwideBranch
                                    || taughtClasses.contains(cls.id())
                                    || (cls.ageGroupId() != null && branchGroups.contains(cls.ageGroupId())))
                            .toList()
                    : visibleClasses(currentUser, schoolYearId, today);
            if (!schoolwideBranch)
                visible.stream()
                        .filter(cls -> taughtClasses.contains(cls.id()) && cls.ageGroupId() != null)
                        .forEach(cls -> branchGroups.add(cls.ageGroupId()));
            List<ClassroomInfoResponse> classes = visible.stream()
                    .filter(c -> onlyClassId == null || onlyClassId.equals(c.id()))
                    .toList();
            List<Long> classIds =
                    classes.stream().map(ClassroomInfoResponse::id).toList();
            Map<Long, List<Long>> teachers = staffAssignmentService.findCurrentTeacherIds(classIds, today);
            Map<Long, Long> homerooms = staffAssignmentService.findHomeroomTeacherIds(classIds, today);
            boolean branchReadOnly = branchView
                    && onlyClassId != null
                    && (schoolwideBranch || !branchGroups.isEmpty())
                    && visibleClasses(currentUser, schoolYearId, today).stream()
                            .noneMatch(c -> onlyClassId.equals(c.id()));
            Map<Long, String> codes = ageGroupCodes();

            // Tổ trưởng của các nhóm tuổi có lớp đang xem (để hiện chuỗi duyệt, tên người duyệt)
            Map<Long, Set<Long>> leaders = new LinkedHashMap<>();
            classes.stream()
                    .map(ClassroomInfoResponse::ageGroupId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .forEach(ag ->
                            leaders.put(ag, staffAssignmentService.findActiveTeamLeaderIds(schoolYearId, ag, today)));
            Set<Long> staffIds = new HashSet<>();
            teachers.values().forEach(staffIds::addAll);
            leaders.values().forEach(staffIds::addAll);
            Map<Long, String> names = accountService.findFullNames(staffIds);

            Map<Long, ClassDocsResponse.StaffItem> staff = new LinkedHashMap<>();
            leaders.forEach((ag, ids) -> ids.forEach(id -> staff.put(
                    id, new ClassDocsResponse.StaffItem(id, names.get(id), ROLE_TEAM_LEADER, codes.get(ag)))));
            for (ClassroomInfoResponse cls : classes) {
                for (Long id : teachers.getOrDefault(cls.id(), List.of())) {
                    staff.putIfAbsent(
                            id,
                            new ClassDocsResponse.StaffItem(id, names.get(id), "TEACHER", codes.get(cls.ageGroupId())));
                }
            }
            List<ClassDocsResponse.ClassItem> classItems = classes.stream()
                    .map(c -> new ClassDocsResponse.ClassItem(
                            String.valueOf(c.id()),
                            c.name(),
                            codes.get(c.ageGroupId()),
                            c.campusId(),
                            teachers.getOrDefault(c.id(), List.of()).stream()
                                    .distinct()
                                    .toList(),
                            homerooms.get(c.id())))
                    .toList();

            List<EduClassDoc> docs = classIds.isEmpty()
                    ? List.of()
                    : loadDocs != null
                            ? loadDocs.apply(classIds)
                            : classDocRepository.findAllByClassroomIdInOrderByIdAsc(classIds);
            preloadReleases(docs);
            List<EduClassDoc> shownDocs = outputIds == null
                    ? docs
                    : docs.stream().filter(d -> outputIds.contains(d.getId())).toList();
            Map<Long, EduWorkflowPolicy.Evaluation> evaluations = eduWorkflowService.evaluateClassDocs(docs, today);
            Map<Long, ClassroomInfoResponse> classInfoById =
                    classes.stream().collect(Collectors.toMap(ClassroomInfoResponse::id, c -> c, (a, b) -> a));
            Map<String, EduWorkflowPolicy.RolePolicy> policies = eduWorkflowService.loadAllPolicies();
            List<EduPlan> referencedPlans = yearPlanRepository.findAllById(docs.stream()
                    .map(EduClassDoc::getYearPlanId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList());
            Set<Long> planSchoolYears = referencedPlans.stream()
                    .map(EduPlan::getSchoolYearId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Map<Long, EduPlan> plans = (planSchoolYears.isEmpty()
                            ? referencedPlans
                            : yearPlanRepository.findAllBySchoolYearIdIn(planSchoolYears))
                    .stream()
                            .filter(p -> p.getPlanLevel() == EduPlanLevel.TEAM)
                            .collect(Collectors.toMap(EduPlan::getId, p -> p));
            Map<String, Integer> latestApprovedVersions = new LinkedHashMap<>();
            plans.values().stream()
                    .filter(p -> p.getStatus() == EduPlanStatus.APPROVED)
                    .forEach(p -> latestApprovedVersions.merge(
                            p.getSchoolYearId() + ":" + p.getAgeGroupId(), p.getVersionNo(), Math::max));
            Set<Long> supersededPlanIds = plans.values().stream()
                    .filter(p -> p.getVersionNo()
                            < latestApprovedVersions.getOrDefault(
                                    p.getSchoolYearId() + ":" + p.getAgeGroupId(), p.getVersionNo()))
                    .map(EduPlan::getId)
                    .collect(Collectors.toSet());
            Map<Long, EduClassDoc> docsById = docs.stream().collect(Collectors.toMap(EduClassDoc::getId, d -> d));
            Map<String, EduClassDoc> docsByKey =
                    docs.stream().collect(Collectors.toMap(EduClassDoc::getDocKey, d -> d));
            Map<Long, SchoolYearDetailResponse> yearsById = new HashMap<>();
            Map<Long, SchoolYearDetailResponse> years = new HashMap<>();
            for (ClassroomInfoResponse c : classes)
                if (c.schoolYearId() != null)
                    years.put(
                            c.id(),
                            yearsById.computeIfAbsent(
                                    c.schoolYearId(),
                                    id -> schoolYearService
                                            .findSchoolYearDetail(id)
                                            .orElse(null)));
            ClassListContext context = new ClassListContext(
                    classInfoById,
                    policies,
                    eduWorkflowService.getPolicyRevision(),
                    accessPolicy.classScopeSnapshot(currentUser, schoolYearId),
                    eduWorkflowService.getUnionAuthorUserIdsForDossiers(docs),
                    plans,
                    supersededPlanIds,
                    docsById,
                    docsByKey,
                    years,
                    classroomService.findOpenedDates(classIds),
                    new HashMap<>(),
                    homerooms,
                    viewOnly,
                    accountService.findFullNames(docs.stream()
                            .map(EduClassDoc::lastAuthorOrCreator)
                            .filter(Objects::nonNull)
                            .collect(Collectors.toSet())));
            ClassDocsResponse response = new ClassDocsResponse(
                    deadlineBoard
                            ? List.of()
                            : branchReadOnly
                                    ? shownDocs.stream()
                                            .filter(d -> EduClassDoc.BRANCH.equals(d.getKind()))
                                            .map(d -> publishedOrFrame(currentUser, d, context))
                                            .toList()
                                    : toNodes(
                                            currentUser,
                                            shownDocs,
                                            EduClassDoc.BRANCH,
                                            evaluations,
                                            context,
                                            reviewView),
                    deadlineBoard || branchView
                            ? List.of()
                            : toNodes(currentUser, shownDocs, EduClassDoc.THEME, evaluations, context, reviewView),
                    deadlineBoard || branchView
                            ? List.of()
                            : toNodes(currentUser, shownDocs, EduClassDoc.WEEK, evaluations, context, reviewView),
                    classItems,
                    List.copyOf(staff.values()),
                    deadlineBoard || (branchView && onlyClassId == null)
                            ? List.of()
                            : branchReadOnly
                                    ? List.of()
                                    : viewOnly
                                            ? viewOnlyCapabilities(classItems)
                                            : buildCreationCapabilities(currentUser, classItems, context),
                    deadlineBoard
                            ? overdueNodes(currentUser, shownDocs, EduClassDoc.SEMESTER, context)
                            : branchReadOnly
                                    ? shownDocs.stream()
                                            .filter(d -> EduClassDoc.SEMESTER.equals(d.getKind()))
                                            .map(d -> semesterFrameNode(currentUser, d, context))
                                            .toList()
                                    : toNodes(
                                            currentUser,
                                            shownDocs,
                                            EduClassDoc.SEMESTER,
                                            evaluations,
                                            context,
                                            reviewView),
                    deadlineBoard
                            ? overdueNodes(currentUser, shownDocs, EduClassDoc.DOSSIER, context)
                            : branchReadOnly
                                    ? List.of()
                                    : toNodes(
                                            currentUser,
                                            shownDocs,
                                            EduClassDoc.DOSSIER,
                                            evaluations,
                                            context,
                                            reviewView),
                    deadlineBoard || branchView
                            ? List.of()
                            : toNodes(currentUser, shownDocs, EduClassDoc.DAY, evaluations, context, reviewView),
                    !classes.isEmpty() && yearsById.values().stream().anyMatch(y -> !EduSemesters.configured(y)),
                    branchGroups.isEmpty()
                            ? null
                            : branchGroups.stream()
                                    .map(codes::get)
                                    .filter(Objects::nonNull)
                                    .sorted()
                                    .toList());
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ObjectNode getOverdueClassDoc(CurrentUser user, Long schoolYearId, String kind, String docKey) {
        String logPrefix = LOG_PREFIX + "|getOverdueClassDoc|userId=" + user.userId() + "|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            requireOverdueRead(user, schoolYearId);
            if (!EduClassDoc.isRoot(kind)) throw GlobalException.of(ApiCode.INVALID_VALUE, "loại tài liệu");
            EduClassDoc doc = classDocRepository
                    .findByDocKey(docKey)
                    .filter(d -> kind.equals(d.getKind()))
                    .filter(d ->
                            schoolYearId.equals(requireClass(d.getClassroomId()).schoolYearId()))
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_DOC_NOT_FOUND));
            ObjectNode result = overdueNode(user, doc, null);
            if (result == null) throw GlobalException.of(ApiCode.CLASS_DOC_NOT_FOUND);
            var year = yearOf(requireClass(doc.getClassroomId()));
            var docs = classDocRepository.findAllByClassroomIdAndYearPlanId(doc.getClassroomId(), doc.getYearPlanId());
            ArrayNode members = result.putArray("members");
            for (EduClassDoc member : membersOf(doc, docs, year)) {
                if (member.getId().equals(doc.getId()) || EduClassDoc.BRANCH.equals(member.getKind())) continue;
                ObjectNode content = readObject(member.getContent());
                content.remove(META_FIELDS);
                content.put("id", member.getDocKey());
                content.put("kind", member.getKind());
                if (member.getWeekStart() != null)
                    content.put("weekStart", member.getWeekStart().toString());
                members.add(content);
            }
            log.info("{}|END", logPrefix);
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private void requireOverdueRead(CurrentUser user, Long schoolYearId) {
        if (schoolYearId == null) throw GlobalException.of(ApiCode.REQUIRED_FIELD_MISSING, "năm học");
        if (!accessPolicy.isPrincipal(user)) throw GlobalException.of(ApiCode.FORBIDDEN);
    }

    // EDU-89: năm đang hoạt động, hoặc năm sắp tới đã tới ngày mở chuẩn bị (CFG-YR-05)
    private static boolean planYearOpen(SchoolYearDetailResponse year) {
        return year == null || year.status() == SchoolYearStatus.ACTIVE || year.preparing();
    }

    // Xem quá hạn: không ai tạo được; mã khác AUTHOR_FORBIDDEN để Web hiện cả bản đang soạn (như năm chỉ xem)
    private static List<ClassDocsResponse.CreationCapability> viewOnlyCapabilities(
            List<ClassDocsResponse.ClassItem> classItems) {
        return classItems.stream()
                .flatMap(cls -> java.util.stream.Stream.of("branch", "theme", "week", "day")
                        .map(kind -> new ClassDocsResponse.CreationCapability(
                                Long.parseLong(cls.id()), kind, false, null, "OVERDUE_VIEW")))
                .toList();
    }

    private List<ClassDocsResponse.CreationCapability> buildCreationCapabilities(
            CurrentUser user, List<ClassDocsResponse.ClassItem> classItems, ClassListContext context) {
        List<ClassDocsResponse.CreationCapability> list = new ArrayList<>();
        for (ClassDocsResponse.ClassItem cls : classItems) {
            Long classId = Long.parseLong(cls.id());
            // EDU-89: năm của lớp chỉ xem ⇒ không tạo
            boolean yearOpen = planYearOpen(context.years().get(classId));
            ClassroomInfoResponse info = context.classes().get(classId);
            // EDU-110 (12): lịch nhánh theo người soạn gói học kỳ; chủ đề, tuần, ngày theo người soạn hồ sơ chủ đề
            boolean semesterAuthor = yearOpen && info != null && authorIn(user, info, EduClassDoc.SEMESTER, context);
            boolean dossierAuthor = yearOpen && info != null && authorIn(user, info, EduClassDoc.DOSSIER, context);
            String semesterReason = semesterAuthor ? null : yearOpen ? "AUTHOR_FORBIDDEN" : "YEAR_READ_ONLY";
            String dossierReason = dossierAuthor ? null : yearOpen ? "AUTHOR_FORBIDDEN" : "YEAR_READ_ONLY";
            list.add(new ClassDocsResponse.CreationCapability(
                    classId, "branch", semesterAuthor, "ISSUED_YEAR_PLAN", semesterReason));
            list.add(new ClassDocsResponse.CreationCapability(
                    classId, "theme", dossierAuthor, "ISSUED_TEAM_PLAN", dossierReason));
            list.add(new ClassDocsResponse.CreationCapability(
                    classId, "week", dossierAuthor, "THEME_DOSSIER", dossierReason));
            list.add(new ClassDocsResponse.CreationCapability(
                    classId, "day", dossierAuthor, "THEME_DOSSIER", dossierReason));
        }
        return list;
    }

    @Override
    @Transactional
    public ObjectNode saveClassDoc(
            CurrentUser currentUser,
            String kind,
            String docKey,
            ObjectNode doc,
            Long expectedVersion,
            Long expectedRootVersion) {
        String logPrefix =
                LOG_PREFIX + "|saveClassDoc|userId=" + currentUser.userId() + "|kind=" + kind + "|docKey=" + docKey;
        log.info("{}|START", logPrefix);
        try {
            settingsRepository.findForShare().orElseThrow(() -> GlobalException.of(ApiCode.CONFIG_MISSING));
            if (expectedVersion == null)
                throw GlobalException.of(ApiCode.REQUIRED_FIELD_MISSING, "X-Class-Doc-Version");
            requireKind(kind);
            if (EduClassDoc.isRoot(kind)) throw GlobalException.of(ApiCode.INVALID_VALUE, "loại tài liệu");
            Long classId = requireLong(doc, "classId");
            Long yearPlanId = requireLong(doc, "yearPlanId");
            Long themeId = EduClassDoc.BRANCH.equals(kind) ? null : requireLong(doc, "themeId");
            LocalDate weekStart = EduClassDoc.WEEK.equals(kind) || EduClassDoc.DAY.equals(kind)
                    ? requireDate(doc, "weekStart")
                    : null;

            ClassroomInfoResponse cls = requireClass(classId);
            schoolYearService.checkPlanYearWritable(cls.schoolYearId()); // EDU-89
            LocalDate today = LocalDate.now(clock);
            // EDU-12: author eligibility according to policy and reviewer precedence
            requireClassDocAuthor(currentUser, cls, kind);
            EduPlan plan = requireIssuedPlan(yearPlanId, cls);
            if (!expectedKey(kind, classId, plan, themeId, weekStart).equals(docKey)) {
                throw GlobalException.of(ApiCode.CLASS_DOC_KEY_MISMATCH);
            }
            // EDU-26: phiên bản kế hoạch năm đã bị thay thế thì tài liệu của nó chỉ xem
            if (isSuperseded(plan.getId())) {
                throw GlobalException.of(ApiCode.YEAR_PLAN_SUPERSEDED);
            }
            List<TeachingWeek> weeks = teachingWeeks(classId, plan.getId(), false);
            if (themeId != null
                    && themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(plan.getId()).stream()
                            .noneMatch(t -> t.getId().equals(themeId))) {
                throw GlobalException.of(ApiCode.THEME_NOT_IN_PLAN);
            }
            if (weekStart != null
                    && weeks.stream()
                            .noneMatch(w ->
                                    w.start().equals(weekStart) && w.themeId().equals(themeId))) {
                throw GlobalException.of(ApiCode.WEEK_NOT_IN_THEME);
            }

            yearPlanRepository.findForUpdateById(plan.getId()).orElseThrow();
            SchoolYearDetailResponse year = yearOf(cls);
            List<EduClassDoc> planDocs = classDocRepository.findAllByClassroomIdAndYearPlanId(classId, plan.getId());
            // Spec 003: tài liệu thuộc một gốc (kế hoạch giáo dục chủ đề / kế hoạch giáo dục ngày); gốc đang Chờ duyệt
            // thì khóa
            EduClassDoc root = null;
            if (!EduClassDoc.BRANCH.equals(kind)) {
                String rootKey = containerKey(kind, classId, plan.getId(), themeId, planDocs, year);
                root = rootKey == null
                        ? null
                        : classDocRepository.findForUpdateByDocKey(rootKey).orElse(null);
                if (EduClassDoc.DAY.equals(kind) && root == null) {
                    requireCanCreate(kind, classId, plan.getId(), themeId, weekStart);
                    requireReleasedSemesterForDay(classId, plan.getId(), themeId, planDocs, year, false);
                }
                if (!EduClassDoc.THEME.equals(kind) && rootKey != null) {
                    if (expectedRootVersion == null)
                        throw GlobalException.of(ApiCode.REQUIRED_FIELD_MISSING, "X-Dossier-Version");
                    if (root == null) throw GlobalException.of(ApiCode.THEME_PLAN_NOT_SAVED);
                    if (!expectedRootVersion.equals(root.getVersion()))
                        throw GlobalException.of(ApiCode.CONCURRENT_UPDATE);
                }
                if (root != null && root.getStatus() == EduClassDocStatus.REVIEW)
                    throw GlobalException.of(ApiCode.CLASS_DOC_LOCKED);
            }
            if (EduClassDoc.BRANCH.equals(kind) && !branchCalendarEditable(planDocs))
                throw GlobalException.of(ApiCode.CLASS_DOC_LOCKED);
            if (EduClassDoc.WEEK.equals(kind) && (doc.has("days") || doc.has("dayGoals")))
                throw GlobalException.of(
                        ApiCode.INVALID_VALUE, "kế hoạch giáo dục ngày lưu ở trang Kế hoạch giáo dục ngày");
            if (EduClassDoc.DAY.equals(kind)) {
                ObjectNode dayOnly = objectMapper.createObjectNode();
                contentOf(doc).properties().forEach(e -> {
                    // EDU-79: day.content.week = kế hoạch tuần sửa theo kế hoạch giáo dục ngày
                    if (!Set.of("days", "dayGoals", "week").contains(e.getKey()))
                        throw GlobalException.of(ApiCode.INVALID_VALUE, e.getKey());
                    dayOnly.set(e.getKey(), e.getValue());
                });
            }
            Optional<EduClassDoc> current = classDocRepository.findForUpdateByDocKey(docKey);
            EduClassDoc entity;
            if (current.isEmpty()) {
                if (expectedVersion != null && expectedVersion != -1L) {
                    throw GlobalException.of(ApiCode.CONCURRENT_UPDATE);
                }
                requireCanCreate(kind, cls.id(), plan.getId(), themeId, weekStart);
                if (EduClassDoc.DAY.equals(kind))
                    requireReleasedSemesterForDay(classId, plan.getId(), themeId, planDocs, year, true);
                entity = EduClassDoc.create(
                        docKey, kind, classId, plan.getId(), themeId, weekStart, currentUser.userId());
                String sourceKey = doc.path("sourceDocKey").asString("").trim();
                if (!sourceKey.isEmpty()) {
                    entity.linkSource(
                            requireCopySource(sourceKey, kind, classId, plan).getId());
                }
            } else {
                entity = current.get();
                if (expectedVersion != null && !expectedVersion.equals(entity.getVersion())) {
                    throw GlobalException.of(ApiCode.CONCURRENT_UPDATE);
                }
                // EDU-64: phần tương lai được sửa; REVIEW vẫn khóa.
                if (entity.getStatus() == EduClassDocStatus.REVIEW) {
                    throw GlobalException.of(ApiCode.CLASS_DOC_LOCKED);
                }
            }
            // Spec 004: bỏ lựa chọn cách gửi; Web cũ còn gửi thì bỏ qua
            if (EduClassDoc.THEME.equals(kind)) doc.remove("submitMode");
            if (EduClassDoc.BRANCH.equals(kind)) {
                if (current.isPresent() && doc.path("schemaVersion").asInt() != 2)
                    throw GlobalException.of(ApiCode.CONCURRENT_UPDATE);
                if (doc.path("schemaVersion").asInt() == 2) {
                    var draft = calendarDraft(doc);
                    validateBranchIdentity(plan.getId(), draft, current.orElse(null), cls);
                    if (draft.themeSchedules().stream().allMatch(t -> t.startDate() != null && t.endDate() != null)
                            && draft.branches().stream().allMatch(b -> b.startDate() != null && b.endDate() != null)) {
                        var projected = projectBranch(plan.getId(), draft, null).calendar();
                        if (doc.has("names") && !doc.path("names").equals(objectMapper.valueToTree(projected.names()))
                                || doc.has("notes")
                                        && !doc.path("notes").equals(objectMapper.valueToTree(projected.notes())))
                            throw GlobalException.of(
                                    ApiCode.EDUCATION_CALENDAR_INVALID, "dữ liệu tuần không khớp nhánh");
                        doc.set("names", objectMapper.valueToTree(projected.names()));
                        doc.set("notes", objectMapper.valueToTree(projected.notes()));
                    }
                }
                if (doc.has("orderedThemeIds") && !doc.path("orderedThemeIds").isEmpty()) {
                    List<Long> orderedThemeIds = new ArrayList<>();
                    doc.path("orderedThemeIds").forEach(n -> orderedThemeIds.add(n.asLong()));

                    List<ClassCalendarPreviewRequest.ThemeSchedule> themeSchedules = new ArrayList<>();
                    doc.path("themeSchedules").forEach(ts -> {
                        themeSchedules.add(new ClassCalendarPreviewRequest.ThemeSchedule(
                                ts.path("themeId").asLong(),
                                LocalDate.parse(ts.path("startDate").asText()),
                                LocalDate.parse(ts.path("endDate").asText())));
                    });

                    List<ClassCalendarPreviewRequest.BranchSchedule> branchSchedules = new ArrayList<>();
                    doc.path("branches").forEach(bs -> {
                        branchSchedules.add(new ClassCalendarPreviewRequest.BranchSchedule(
                                bs.path("key").asText(),
                                bs.path("themeId").asLong(),
                                bs.has("sourceTemplateId")
                                                && !bs.path("sourceTemplateId").isNull()
                                        ? bs.path("sourceTemplateId").asLong()
                                        : null,
                                bs.path("name").asText(),
                                LocalDate.parse(bs.path("startDate").asText()),
                                LocalDate.parse(bs.path("endDate").asText()),
                                bs.path("note").asString("")));
                    });

                    ClassCalendarPreviewRequest.CalendarDraft baseDraft =
                            new ClassCalendarPreviewRequest.CalendarDraft(themeSchedules, branchSchedules);

                    List<EduBreak> breaks = breakRepository.findAllByYearPlanIdOrderBySortOrderAsc(plan.getId());
                    List<EduTeachingCalendar.BreakRange> breakRanges = breaks.stream()
                            .map(b -> new EduTeachingCalendar.BreakRange(b.getStartDate(), b.getEndDate()))
                            .toList();

                    EduTeachingCalendar.DurationLimits limits = EduTeachingCalendar.FIXED_LIMITS;
                    EduTeachingCalendar.ReorderResult result =
                            EduTeachingCalendar.reorderThemeBlocks(baseDraft, orderedThemeIds, breakRanges, limits);

                    doc.set(
                            "themeSchedules",
                            objectMapper.valueToTree(result.calendar().themeSchedules()));
                    doc.set(
                            "branches",
                            objectMapper.valueToTree(result.calendar().branches()));
                    doc.set("names", objectMapper.valueToTree(result.calendar().names()));
                    doc.set("notes", objectMapper.valueToTree(result.calendar().notes()));
                    doc.put("calendarRevision", System.currentTimeMillis());
                    validateBranchIdentity(plan.getId(), calendarDraft(doc), current.orElse(null), cls);
                }
            }
            ObjectNode previousContent = docContent(entity);
            ObjectNode nextContent = contentOf(doc);
            // Spec 005: cấu trúc mẫu, độ dài và dòng Góc do server bảo đảm, không chỉ dựa vào giao diện
            if (EduClassDoc.WEEK.equals(kind)) EduDayTemplate.normalizeWeek(nextContent);
            if (EduClassDoc.DAY.equals(kind)) EduDayTemplate.validateDay(nextContent);
            if (EduClassDoc.THEME.equals(kind)) {
                EduDayTemplate.validateThemeShape(nextContent);
                normalizeThemeCards(previousContent, plan.getId(), themeId, false);
                normalizeThemeCards(nextContent, plan.getId(), themeId, true);
            }
            // EDU-79: kiểm cả trường hợp bỏ hẳn week khỏi yêu cầu.
            if (EduClassDoc.DAY.equals(kind)
                    && !previousContent.path("week").equals(nextContent.path("week"))
                    && !hasOpenExtension(root, today)) {
                EduClassDocFutureEdit.requireFuture(themeStart(themeId, planDocs), today);
            }
            if (EduClassDoc.DAY.equals(kind) && nextContent.has("week")) {
                if (!(nextContent.path("week") instanceof ObjectNode dayWeek))
                    throw GlobalException.of(ApiCode.INVALID_VALUE, "kế hoạch tuần");
                // EDU-79: chỉ sửa theo kế hoạch giáo dục ngày sau khi kế hoạch giáo dục chủ đề chứa chủ đề đã ban hành
                if (!previousContent.path("week").equals(dayWeek)
                        && !semesterReleased(classId, plan.getId(), themeId, planDocs, year, true))
                    throw GlobalException.of(ApiCode.SEMESTER_PACKAGE_NOT_RELEASED);
                EduDayTemplate.normalizeWeek(dayWeek);
                var themeDoc = planDocs.stream()
                        .filter(d -> EduClassDoc.THEME.equals(d.getKind()) && themeId.equals(d.getThemeId()))
                        .findFirst()
                        .map(d -> readObject(d.getContent()))
                        .orElse(objectMapper.createObjectNode());
                JsonNode dossierCards = dayWeek.path("cards");
                for (JsonNode card : dossierCards) if (card instanceof ObjectNode c) c.put("origin", "dossier");
                EduActivityCards.validate(
                        dossierCards,
                        goalIds(themeGoals.ofTheme(plan.getId(), themeId, themeDoc.path("customTicks"))),
                        slotKeys());
            }
            if (!previousContent.equals(nextContent)) {
                if (EduClassDoc.BRANCH.equals(kind)) {
                    Set<String> rootKeys = new LinkedHashSet<>();
                    // Tuần đổi tên/ghi chú ⇒ kiểm kế hoạch giáo dục chủ đề chứa tuần đó
                    Map<LocalDate, Long> weekThemes = weeks.stream()
                            .collect(Collectors.toMap(
                                    TeachingWeek::start, TeachingWeek::themeId, (first, second) -> first));
                    for (String field : List.of("names", "notes")) {
                        Set<String> keys = new HashSet<>();
                        previousContent.path(field).properties().forEach(e -> keys.add(e.getKey()));
                        nextContent.path(field).properties().forEach(e -> keys.add(e.getKey()));
                        for (String key : keys) {
                            if (previousContent
                                    .path(field)
                                    .path(key)
                                    .equals(nextContent.path(field).path(key))) continue;
                            LocalDate week = parseWeek(key);
                            Long t = week == null ? null : weekThemes.get(week);
                            if (t != null)
                                EduSemesters.of(year, themeStart(t, planDocs))
                                        .ifPresent(no -> rootKeys.add(semesterKey(classId, plan.getId(), no)));
                        }
                    }
                    Set<LocalDate> dropped = requireBranchesEditable(
                            previousContent,
                            nextContent,
                            rootKeys,
                            planDocs,
                            year,
                            classId,
                            plan.getId(),
                            LocalDate.now(clock.withZone(SCHOOL_ZONE)));
                    deleteDraftWeekDocs(dropped, planDocs);
                } else {
                    if (EduClassDoc.WEEK.equals(kind) || EduClassDoc.DAY.equals(kind))
                        EduClassDocFutureEdit.validateWeek(previousContent, nextContent, weekStart, today, false);
                    requireRootEditable(root);
                }
            }
            // Lịch nhánh không có dòng riêng: chỉ ghi nhánh vào edu_branches
            boolean branchDoc = EduClassDoc.BRANCH.equals(kind);
            if (!branchDoc) entity.changeContent(objectMapper.writeValueAsString(nextContent), currentUser.userId());
            if (EduClassDoc.THEME.equals(kind))
                renameWeekCards(planDocs, themeId, previousContent, nextContent, today, currentUser.userId());
            if (root != null) {
                root.touchDossier(clock.instant());
                // EDU-21: người soạn cuối của gói/hồ sơ = người lưu thành viên gần nhất
                root.recordAuthor(currentUser.userId());
            }
            EduClassDoc saved = branchDoc ? entity : classDocRepository.saveAndFlush(entity);
            if (branchDoc) branchStore.replace(entity, nextContent, currentUser.userId());
            ensureRoots(classId, plan.getId(), year, currentUser.userId(), planDocs);
            if (branchDoc) saved = classDocRepository.reload(docKey).orElse(entity);
            ObjectNode response = toNode(currentUser, saved);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional
    public ObjectNode actOnClassDoc(
            CurrentUser currentUser, String kind, String docKey, ClassDocActionRequest request, Long expectedVersion) {
        String logPrefix = LOG_PREFIX + "|actOnClassDoc|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            settingsRepository.findForShare().orElseThrow(() -> GlobalException.of(ApiCode.CONFIG_MISSING));
            requireKind(kind);
            // Spec 003: chỉ gửi/duyệt theo kế hoạch giáo dục chủ đề (lịch nhánh + chủ đề "theo kỳ") hoặc kế hoạch giáo
            // dục ngày
            if (EduClassDoc.BRANCH.equals(kind))
                throw GlobalException.of(ApiCode.INVALID_VALUE, "chủ đề nhánh gửi theo học kỳ");
            if (!EduClassDoc.isRoot(kind)) throw GlobalException.of(ApiCode.WEEKLY_LESSON_VIA_THEME);
            EduClassDoc found = classDocRepository
                    .findByDocKey(docKey)
                    .filter(d -> d.getKind().equals(kind))
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_DOC_NOT_FOUND));
            yearPlanRepository
                    .findForUpdateById(found.getYearPlanId())
                    .orElseThrow(() -> GlobalException.of(ApiCode.YEAR_PLAN_NOT_FOUND));
            EduClassDoc doc =
                    classDocRepository.findForUpdateById(found.getId()).orElseThrow();
            if (expectedVersion == null)
                throw GlobalException.of(ApiCode.REQUIRED_FIELD_MISSING, "X-Class-Doc-Version");
            if (!expectedVersion.equals(doc.getVersion())) throw GlobalException.of(ApiCode.CONCURRENT_UPDATE);
            ClassroomInfoResponse cls = requireClass(doc.getClassroomId());
            schoolYearService.checkPlanYearWritable(cls.schoolYearId()); // EDU-89
            Instant at = clock.instant();
            LocalDate today = LocalDate.now(clock);
            var policy = eduWorkflowService.loadPolicy(kind);
            var evaluation = eduWorkflowService.evaluateClassDoc(doc, cls.ageGroupId(), today);
            var approvals = new ArrayList<>(eduWorkflowService.parseApprovals(doc.getApprovals()));
            SchoolYearDetailResponse year = yearOf(cls);
            List<EduClassDoc> planDocs =
                    classDocRepository.findAllByClassroomIdAndYearPlanId(cls.id(), doc.getYearPlanId());
            var all = new ArrayList<EduClassDoc>();
            all.add(doc);
            all.addAll(classDocRepository.findAllByIdInForUpdateOrderByIdAsc(membersOf(doc, planDocs, year).stream()
                    .map(EduClassDoc::getId)
                    .toList()));
            RootInfo info = rootInfo(doc, planDocs, year, openedOn(cls.id()), today);
            String note = request.note() == null ? "" : request.note().trim();
            if (ACTION_REQUEST_EXTENSION.equals(request.action())) {
                ObjectNode response = requestExtension(currentUser, doc, cls, info, note, today);
                log.info("{}|END", logPrefix);
                return response;
            }
            if (ACTION_EXTEND.equals(request.action())) {
                ObjectNode response = extendDeadline(currentUser, doc, info, request, today, at);
                log.info("{}|END", logPrefix);
                return response;
            }
            if (ACTION_REOPEN_REVIEW_DEADLINE.equals(request.action())) {
                ObjectNode response =
                        reopenReviewDeadline(currentUser, doc, info, all, note, request.deadline(), today, at);
                log.info("{}|END", logPrefix);
                return response;
            }
            if (ACTION_REVISE.equals(request.action())) {
                // Spec 004 (Q2, Q3): bản đã ban hành giữ hiệu lực tới khi phiên bản mới ban hành (bảng releases)
                requireClassDocAuthor(currentUser, cls, kind);
                if (doc.getStatus() != EduClassDocStatus.APPROVED) throw GlobalException.of(ApiCode.CLASS_DOC_LOCKED);
                if (timeLocked(doc, info, today)) throw GlobalException.of(ApiCode.CLASS_DOC_TIME_LOCKED);
                reopenRoot(all, currentUser);
                ObjectNode response = toNode(currentUser, doc);
                log.info("{}|END", logPrefix);
                return response;
            }
            int round = doc.getReviewRound();
            EduWorkflowPolicy.Role actingRole = evaluation.waitingRole();
            EduClassDocStatus next = EduClassDocStatus.REVIEW;
            if (ACTION_DISCARD_REVISION.equals(request.action())) {
                discardRevision(currentUser, doc, all, at);
                ObjectNode response = toNode(currentUser, doc);
                log.info("{}|END", logPrefix);
                return response;
            }
            if (ACTION_PUBLISH.equals(request.action())) {
                if (!accessPolicy.isPrincipal(currentUser)
                        || !policy.creators().equals(List.of(EduWorkflowPolicy.Role.PRINCIPAL))
                        || !policy.reviewers().isEmpty()) {
                    throw GlobalException.of(ApiCode.NOT_YOUR_REVIEW_STEP, request.action());
                }
                if (doc.getStatus().editable()) {
                    // Nháp: HT là người soạn, qua cùng kiểm tra trước khi gửi
                    requireClassDocAuthor(currentUser, cls, kind);
                    if (isSuperseded(doc.getYearPlanId())) throw GlobalException.of(ApiCode.YEAR_PLAN_SUPERSEDED);
                    if (EduDeadline.OVERDUE.equals(info.deadline().state()))
                        throw GlobalException.of(ApiCode.CLASS_DOC_DEADLINE_PASSED);
                    requireCanSubmit(doc, planDocs, year);
                    long unresolved = unresolvedVersionFixes(all, today);
                    if (unresolved > 0) throw GlobalException.of(ApiCode.CLASS_DOC_VERSION_FIX_REQUIRED, unresolved);
                    round++;
                    approvals.clear();
                } else if (doc.getStatus() == EduClassDocStatus.REVIEW) {
                    // EDU-110 (10): hồ sơ chờ theo chuỗi cũ, chuỗi loại này nay rỗng ⇒ HT ban hành
                    if (reviewDeadlineOf(info).locked()) throw GlobalException.of(ApiCode.EDU_REVIEW_DEADLINE_PASSED);
                } else throw GlobalException.of(ApiCode.CLASS_DOC_LOCKED);
                actingRole = EduWorkflowPolicy.Role.PRINCIPAL;
                approvals.add(new EduWorkflowPolicy.Approval(
                        currentUser.userId(), currentUser.fullName(), actingRole, at, note, round));
                next = EduClassDocStatus.APPROVED;
            } else if (ACTION_SUBMIT.equals(request.action())) {
                requireClassDocAuthor(currentUser, cls, kind);
                if (!doc.getStatus().editable()) throw GlobalException.of(ApiCode.CLASS_DOC_LOCKED);
                if (isSuperseded(doc.getYearPlanId())) throw GlobalException.of(ApiCode.YEAR_PLAN_SUPERSEDED);
                if (EduDeadline.OVERDUE.equals(info.deadline().state()))
                    throw GlobalException.of(ApiCode.CLASS_DOC_DEADLINE_PASSED);
                requireCanSubmit(doc, planDocs, year);
                long unresolved = unresolvedVersionFixes(all, today);
                if (unresolved > 0) throw GlobalException.of(ApiCode.CLASS_DOC_VERSION_FIX_REQUIRED, unresolved);
                round++;
                approvals.clear();
                actingRole = null;
            } else {
                if (reviewDeadlineOf(info).locked()) throw GlobalException.of(ApiCode.EDU_REVIEW_DEADLINE_PASSED);
                if (doc.getStatus() != EduClassDocStatus.REVIEW
                        || actingRole == null
                        || eduWorkflowService
                                .getUnionAuthorUserIdsForDossier(doc)
                                .contains(currentUser.userId())
                        || !accessPolicy.canReviewClassDoc(
                                currentUser,
                                policy.docType(),
                                actingRole,
                                cls.schoolYearId(),
                                cls.ageGroupId(),
                                cls.id())) {
                    throw GlobalException.of(ApiCode.NOT_YOUR_REVIEW_STEP, request.action());
                }
                if (ACTION_APPROVE.equals(request.action())) {
                    approvals.add(new EduWorkflowPolicy.Approval(
                            currentUser.userId(), currentUser.fullName(), actingRole, at, note, round));
                    var after = new EduWorkflowPolicy()
                            .evaluate(
                                    policy,
                                    round,
                                    approvals,
                                    eduWorkflowService.getUnionAuthorUserIdsForDossier(doc),
                                    eduWorkflowService.resolveActiveCandidates(
                                            policy, cls.ageGroupId(), null, cls.id(), today));
                    if (after.complete()) next = EduClassDocStatus.APPROVED;
                } else if (ACTION_REJECT.equals(request.action())) {
                    if (note.isBlank()) throw GlobalException.of(ApiCode.RETURN_REASON_REQUIRED);
                    next = EduClassDocStatus.DRAFT;
                } else throw GlobalException.of(ApiCode.INVALID_VALUE, "hành động");
            }
            long revision = eduWorkflowService.getPolicyRevision();
            String approvalsJson = eduWorkflowService.serializeApprovals(approvals);
            String completionPolicy = objectMapper.writeValueAsString(policy);
            String snapshot = next == EduClassDocStatus.APPROVED
                    ? eduWorkflowService.buildPrintSnapshot(
                            kind, revision, approvals, policy, at, Set.of(doc.lastAuthorOrCreator()))
                    : null;
            for (EduClassDoc member : all) {
                ArrayNode history = readArray(member.getHistory());
                ObjectNode event = objectMapper.createObjectNode();
                event.put("action", request.action());
                event.put("by", currentUser.fullName());
                event.put("actorId", currentUser.userId());
                event.put("round", round);
                event.put("policyRevision", revision);
                event.put("at", at.toString());
                event.put("note", note);
                event.put("roleKey", actingRole == null ? "" : actingRole.name());
                event.put("role", actingRole == null ? "Người soạn" : SIGN_ROLE_LABELS.get(actingRole.name()));
                event.put(
                        "tone",
                        ACTION_REJECT.equals(request.action())
                                ? TONE_ERR
                                : next == EduClassDocStatus.APPROVED || ACTION_APPROVE.equals(request.action())
                                        ? TONE_OK
                                        : TONE_NONE);
                history.add(event);
                member.snapshotSignChain(objectMapper.writeValueAsString(policy.reviewers()));
                member.updateWorkflowState(
                        next,
                        round,
                        approvalsJson,
                        history.toString(),
                        revision,
                        next == EduClassDocStatus.APPROVED ? completionPolicy : null,
                        snapshot,
                        next == EduClassDocStatus.APPROVED ? at : null,
                        currentUser.userId());
                member.touchDossier(at);
            }
            List<EduClassDocRelease> previousReleases =
                    next == EduClassDocStatus.APPROVED ? releasesOfRoot(doc) : List.of();
            classDocRepository.saveAllAndFlush(all);
            if (next == EduClassDocStatus.APPROVED && EduClassDoc.SEMESTER.equals(kind) && !previousReleases.isEmpty())
                resetDaysOfChangedWeeks(previousReleases.getLast(), all, planDocs, cls, currentUser, at, today);
            // Có bản ban hành mới: bỏ danh sách nạp trước (preloadReleases) để lần đọc sau thấy bản mới
            if (next == EduClassDocStatus.APPROVED)
                TransactionSynchronizationManager.unbindResourceIfPossible(RELEASE_CACHE);
            if (next == EduClassDocStatus.APPROVED)
                releaseRepository.save(EduClassDocRelease.create(
                        doc,
                        // Phiên bản = lần ban hành thứ n (1, 2, …), không phải bộ đếm khóa lạc quan doc.getVersion()
                        (long) previousReleases.size() + 1,
                        releaseSnapshot(
                                snapshot,
                                all,
                                semesterBranchNames(doc, planDocs, year),
                                semesterCalendar(doc, planDocs, year)),
                        currentUser.userId(),
                        at));
            if (next == EduClassDocStatus.APPROVED && EduClassDoc.SEMESTER.equals(kind))
                createDossiersOfRelease(all, planDocs, today);
            notifyAfterAction(currentUser, doc, cls, request.action(), next, note, today);
            ObjectNode response = toNode(currentUser, doc);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional
    @org.springframework.scheduling.annotation.Scheduled(cron = "0 0 6 * * *", zone = "${carenest.time-zone}")
    public int remindNearDeadlines() {
        String logPrefix = LOG_PREFIX + "|remindNearDeadlines";
        log.info("{}|START", logPrefix);
        try {
            LocalDate today = LocalDate.now(clock);
            Map<String, List<EduClassDoc>> planDocs = new HashMap<>();
            Map<Long, Optional<ClassroomInfoResponse>> classes = new HashMap<>();
            int reminded = 0;
            List<String> overdue = new ArrayList<>();
            for (EduClassDoc root : classDocRepository.findAllByKindInAndStatusIn(
                    List.of(EduClassDoc.SEMESTER, EduClassDoc.DOSSIER),
                    List.of(EduClassDocStatus.DRAFT, EduClassDocStatus.REVIEW))) {
                if (root.getStatus() != EduClassDocStatus.REVIEW && isSuperseded(root.getYearPlanId())) continue;
                var cls = classes.computeIfAbsent(root.getClassroomId(), classroomService::findClassroomInfo);
                if (cls.isEmpty()) continue;
                List<EduClassDoc> docs = planDocs.computeIfAbsent(
                        root.getClassroomId() + ":" + root.getYearPlanId(),
                        k -> classDocRepository.findAllByClassroomIdAndYearPlanId(
                                root.getClassroomId(), root.getYearPlanId()));
                RootInfo info = rootInfo(root, docs, yearOf(cls.get()), openedOn(root.getClassroomId()), today);
                if (EduDeadline.OVERDUE.equals(info.deadline().state())) {
                    overdue.add(labelOf(root, cls.get()));
                    continue;
                }
                // EDU-109: còn 1–7 ngày ⇒ nhắc mỗi ngày một lần (mốc 7 ngày là lần đầu)
                if (!EduDeadline.NEAR.equals(info.deadline().state())) continue;
                boolean waiting = root.getStatus() == EduClassDocStatus.REVIEW;
                Set<Long> to = waiting ? waitingReviewers(root, cls.get(), today) : Set.of();
                String body = (waiting ? "Đang chờ duyệt" : "Chưa gửi duyệt") + ", còn "
                        + info.deadline().daysLeft() + " ngày tới hạn "
                        + info.deadline().effective().format(DAY_FORMAT);
                if (to.isEmpty()) {
                    // FR-013: chưa gửi ⇒ nhắc GV phụ trách chính; đang chờ mà thiếu người duyệt ⇒ vẫn nhắc GV phụ trách
                    // chính, ghi rõ
                    Long homeroom = homeroomOf(root.getClassroomId(), today);
                    to = homeroom == null ? Set.of() : Set.of(homeroom);
                    if (waiting) body += " (chưa có người duyệt)";
                }
                notificationService.notifyUsers(
                        to,
                        com.carenest.utils.enums.NotificationType.EDU_DEADLINE_NEAR,
                        "Gần đến hạn: " + labelOf(root, cls.get()),
                        body,
                        dailyLink(linkOf(root), today),
                        true,
                        scopeOf(cls.get()));
                reminded++;
            }
            overdue.addAll(yearPlanService.remindPlanDeadlines(today));
            if (!overdue.isEmpty()) {
                // EDU-109: báo Hiệu trưởng danh sách quá hạn mỗi ngày
                notificationService.notifyUsers(
                        staffAssignmentService.findPrincipalIds(today),
                        com.carenest.utils.enums.NotificationType.EDU_OVERDUE_DIGEST,
                        "Kế hoạch quá hạn: " + overdue.size() + " hồ sơ",
                        String.join("; ", overdue),
                        dailyLink(OVERDUE_LINK, today),
                        true,
                        null);
            }
            log.info("{}|reminded={}|overdue={}|END", logPrefix, reminded, overdue.size());
            return reminded;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    static final String OVERDUE_LINK = "/education/overdue";

    /** Thêm ngày vào đường dẫn: notifyUsers(once) chặn trùng theo người + loại + đường dẫn ⇒ mỗi ngày một lần (NFR2). */
    static String dailyLink(String link, LocalDate day) {
        return link + (link.contains("?") ? "&" : "?") + "d=" + day;
    }

    // Khóa Web: giáo án tuần phiên bản ≥2 thêm id kế hoạch để không trùng tuần của phiên bản cũ (spec 004 A4)
    private static String expectedKey(String kind, Long classId, EduPlan plan, Long themeId, LocalDate weekStart) {
        return switch (kind) {
            case EduClassDoc.BRANCH -> "bp_" + classId + "_" + plan.getId();
            case EduClassDoc.THEME -> "tp_" + classId + "_" + themeId;
            case EduClassDoc.DAY ->
                "dd_" + classId + "_" + weekStart + (plan.getVersionNo() > 1 ? "_" + plan.getId() : "");
            default -> "wp_" + classId + "_" + weekStart + (plan.getVersionNo() > 1 ? "_" + plan.getId() : "");
        };
    }

    /** Tài liệu nguồn của bản chép: cùng lớp, cùng loại, bản cũ hơn của cùng chuỗi kế hoạch tổ. */
    private EduClassDoc requireCopySource(String sourceKey, String kind, Long classId, EduPlan plan) {
        EduClassDoc source = classDocRepository
                .findByDocKey(sourceKey)
                .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_DOC_KEY_MISMATCH));
        EduPlan sourcePlan = yearPlanRepository
                .findById(source.getYearPlanId())
                .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_DOC_KEY_MISMATCH));
        if (!source.getKind().equals(kind)
                || !source.getClassroomId().equals(classId)
                || sourcePlan.getPlanLevel() != EduPlanLevel.TEAM
                || plan.getPlanLevel() != EduPlanLevel.TEAM
                || !sourcePlan.getSchoolYearId().equals(plan.getSchoolYearId())
                || !sourcePlan.getAgeGroupId().equals(plan.getAgeGroupId())
                || sourcePlan.getVersionNo() >= plan.getVersionNo()) {
            throw GlobalException.of(ApiCode.CLASS_DOC_KEY_MISMATCH);
        }
        return source;
    }

    /**
     * EDU-26 (research R5): số ô đỏ còn lại của bản chép. Tham chiếu MT/tuần không thuộc phiên bản của tài liệu, hoặc
     * MT/chủ đề đã đổi so với phiên bản nguồn mà chưa đánh dấu "Đã kiểm tra". Chủ đề đã kết thúc không tính.
     */
    private record PlanPair(Long source, Long target) {}

    // One submission can contain many documents copied from the same earlier team plan.
    long unresolvedVersionFixes(List<EduClassDoc> members, LocalDate today) {
        Map<PlanPair, YearPlanChangesResponse> comparisons = new HashMap<>();
        Map<Long, Map<Long, EduTheme>> themes = new HashMap<>();
        long total = 0;
        for (EduClassDoc doc : members) {
            total += unresolvedVersionFixes(doc, today, comparisons, themes);
        }
        return total;
    }

    private long unresolvedVersionFixes(
            EduClassDoc doc,
            LocalDate today,
            Map<PlanPair, YearPlanChangesResponse> comparisons,
            Map<Long, Map<Long, EduTheme>> themesByPlan) {
        if (doc.getSourceDocId() == null) {
            return 0;
        }
        Optional<EduClassDoc> source = classDocRepository.findById(doc.getSourceDocId());
        if (source.isEmpty() || source.get().getYearPlanId().equals(doc.getYearPlanId())) {
            return 0;
        }
        PlanPair pair = new PlanPair(source.get().getYearPlanId(), doc.getYearPlanId());
        YearPlanChangesResponse changes =
                comparisons.computeIfAbsent(pair, p -> yearPlanService.compareVersions(p.source(), p.target()));
        Set<Long> goalIds = changes.goals().stream()
                .map(YearPlanChangesResponse.Goal::id)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Set<Long> changedGoals = changes.goals().stream()
                .filter(g -> g.change() == YearPlanChangesResponse.Change.CHANGED)
                .map(YearPlanChangesResponse.Goal::id)
                .collect(Collectors.toSet());
        Set<Long> changedThemes = changes.themes().stream()
                .filter(t -> t.change() == YearPlanChangesResponse.Change.CHANGED)
                .map(YearPlanChangesResponse.Theme::id)
                .collect(Collectors.toSet());
        Map<Long, EduTheme> themes = themesByPlan.computeIfAbsent(
                doc.getYearPlanId(),
                id -> themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(id).stream()
                        .collect(Collectors.toMap(EduTheme::getId, t -> t)));
        ObjectNode content = readObject(doc.getContent());
        Set<String> checks = new HashSet<>();
        content.path("versionChecks").forEach(c -> checks.add(c.asString("")));

        if (EduClassDoc.BRANCH.equals(doc.getKind())) {
            List<TeachingWeek> weeks =
                    teachingWeeks(doc.getClassroomId(), doc.getYearPlanId(), EduClassDoc.BRANCH.equals(doc.getKind()));
            Set<String> starts = weeks.stream().map(w -> w.start().toString()).collect(Collectors.toSet());
            long dangling = content.path("names").properties().stream()
                    .filter(e -> !e.getValue().asString("").isBlank() && !starts.contains(e.getKey()))
                    .filter(e -> !LocalDate.parse(e.getKey()).plusDays(4).isBefore(today))
                    .count();
            long unchecked = changedThemes.stream()
                    .filter(id -> isOngoing(themes.get(id), today))
                    .filter(id -> !checks.contains(CHECK_THEME + id))
                    .count();
            return dangling + unchecked;
        }
        if (!isOngoing(themes.get(doc.getThemeId()), today)) {
            return 0;
        }
        Set<Long> referenced = new LinkedHashSet<>();
        if (EduClassDoc.THEME.equals(doc.getKind())) {
            content.path("rows").properties().forEach(e -> referenced.add(parseId(e.getKey())));
            content.path("activities")
                    .forEach(c -> c.path("goalIds").forEach(g -> referenced.add(EduActivityCards.longOf(g))));
        } else {
            // Lượt xếp mới mang goalIds (bản chụp MT của thẻ), bản cũ mang goalId; gõ tay không có MT
            content.path("picks")
                    .forEach(list -> list.forEach(p -> {
                        if (p.path("goalIds").isArray())
                            p.path("goalIds").forEach(g -> referenced.add(EduActivityCards.longOf(g)));
                        else if (p.has("goalId"))
                            referenced.add(parseId(p.path("goalId").asString("")));
                    }));
        }
        return referenced.stream()
                .filter(id -> !goalIds.contains(id) || (changedGoals.contains(id) && !checks.contains(CHECK_GOAL + id)))
                .count();
    }

    // EDU-26/62: chỉ tổ ban hành mới thay nguồn lớp; năm ban hành hoặc tổ nháp không khóa hồ sơ cũ.
    // EDU-73: lớp người xem được soạn (thấy mọi trạng thái); rỗng thì trả id giả để truy vấn "in" hợp lệ
    private List<Long> authorClassIds(CurrentUser user, List<ClassroomInfoResponse> classes, List<String> kinds) {
        List<String> rootKinds = kinds.contains("-") ? List.of(EduClassDoc.SEMESTER, EduClassDoc.DOSSIER) : kinds;
        List<Long> ids = classes.stream()
                .filter(c -> rootKinds.stream().anyMatch(k -> isClassDocAuthor(user, c, k)))
                .map(ClassroomInfoResponse::id)
                .toList();
        return ids.isEmpty() ? List.of(-1L) : ids;
    }

    /** EDU-112 (4): kế hoạch tổ (của các lớp) đã có bản ban hành mới hơn; rỗng thì trả id giả để truy vấn "not in" hợp lệ. */
    private List<Long> supersededTeamPlanIds(java.util.Collection<Long> classIds) {
        Set<Long> ids = classDocRepository.findDistinctYearPlanIds(classIds).stream()
                .filter(this::isSuperseded)
                .collect(Collectors.toSet());
        return ids.isEmpty() ? List.of(-1L) : List.copyOf(ids);
    }

    private boolean isSuperseded(Long yearPlanId) {
        return yearPlanRepository
                .findById(yearPlanId)
                .filter(plan -> plan.getPlanLevel() == EduPlanLevel.TEAM)
                .map(plan -> yearPlanRepository
                        .findAllByPlanLevelAndSchoolYearIdAndAgeGroupIdOrderByVersionNoAsc(
                                EduPlanLevel.TEAM, plan.getSchoolYearId(), plan.getAgeGroupId())
                        .stream()
                        .filter(p -> p.getPlanLevel() == EduPlanLevel.TEAM)
                        .anyMatch(
                                p -> p.getStatus() == EduPlanStatus.APPROVED && p.getVersionNo() > plan.getVersionNo()))
                .orElse(false);
    }

    private static boolean isOngoing(EduTheme theme, LocalDate today) {
        return theme != null
                && (theme.getEndDate() == null || !theme.getEndDate().isBefore(today));
    }

    // Id chuỗi không phải số (dữ liệu cũ, id tạm) coi là tham chiếu không thuộc phiên bản
    private static Long parseId(String value) {
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return -1L;
        }
    }

    /**
     * Lịch tuần cả năm (giống Web): tuần học đánh số liên tục theo các chủ đề; tuần chỉ bị bỏ khi đợt nghỉ phủ cả Thứ 2
     * → Thứ 6, nghỉ vài ngày thì vẫn là tuần học (EDU-41). Chủ đề bắt đầu Thứ 7 / Chủ nhật (dữ liệu trước EDU-40) thì
     * tuần đầu là Thứ Hai kế tiếp.
     */
    static List<TeachingWeek> teachingWeeks(List<EduTheme> themes, List<EduBreak> breaks) {
        List<TeachingWeek> weeks = new ArrayList<>();
        int no = 0;
        List<EduTheme> dated = themes.stream()
                .filter(t -> t.getStartDate() != null && t.getEndDate() != null)
                .sorted(Comparator.comparing(EduTheme::getStartDate))
                .toList();
        for (EduTheme theme : dated) {
            for (LocalDate monday = firstTeachingMonday(theme.getStartDate());
                    !monday.isAfter(theme.getEndDate());
                    monday = monday.plusDays(7)) {
                boolean wholeWeekOff = monday.datesUntil(monday.plusDays(5)).allMatch(day -> isBreakDay(breaks, day));
                if (!wholeWeekOff) {
                    weeks.add(new TeachingWeek(++no, monday, theme.getId()));
                }
            }
        }
        return weeks;
    }

    private static boolean isBreakDay(List<EduBreak> breaks, LocalDate day) {
        return breaks.stream()
                .filter(b -> b.getStartDate() != null)
                .anyMatch(b -> !day.isBefore(b.getStartDate())
                        && !day.isAfter(b.getEndDate() == null ? b.getStartDate() : b.getEndDate()));
    }

    private static LocalDate firstTeachingMonday(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        if (day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) {
            return date.with(TemporalAdjusters.next(DayOfWeek.MONDAY));
        }
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private List<TeachingWeek> teachingWeeks(Long yearPlanId) {
        return teachingWeeks(
                themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(yearPlanId),
                breakRepository.findAllByYearPlanIdOrderBySortOrderAsc(yearPlanId));
    }

    // Lịch chủ đề lớn của lớp luôn bằng chủ đề của kế hoạch tổ (chỉ đọc), nên tuần học tính từ kế hoạch
    private List<TeachingWeek> teachingWeeks(Long classId, Long planId, boolean includeDraft) {
        return teachingWeeks(planId);
    }

    private EduTeachingCalendar.ReorderResult projectBranch(
            Long planId, ClassCalendarPreviewRequest.CalendarDraft draft, EduTeachingCalendar.DurationLimits limits) {
        var breaks = breakRepository.findAllByYearPlanIdOrderBySortOrderAsc(planId).stream()
                .map(b -> new EduTeachingCalendar.BreakRange(b.getStartDate(), b.getEndDate()))
                .toList();
        var order = draft.themeSchedules().stream()
                .sorted(Comparator.comparing(ClassCalendarPreviewRequest.ThemeSchedule::startDate))
                .map(ClassCalendarPreviewRequest.ThemeSchedule::themeId)
                .toList();
        return EduTeachingCalendar.reorderThemeBlocks(draft, order, breaks, limits);
    }

    private void requireView(CurrentUser user) {
        if (!accessPolicy.canView(user)) {
            throw GlobalException.of(ApiCode.YEAR_PLAN_ACCESS_DENIED);
        }
    }

    // Phạm vi tác vụ theo campus, lớp và nhóm tuổi được phân công còn hiệu lực.
    private List<ClassroomInfoResponse> visibleClasses(CurrentUser user, Long schoolYearId, LocalDate today) {
        List<ClassroomInfoResponse> classes = classroomService.findYearClassrooms(schoolYearId);
        if (accessPolicy.isPrincipal(user) || accessPolicy.hasSchoolwideClassDocScope(user)) {
            return classes;
        }
        Set<Long> campuses = user.hasRole(CareNestRole.VICE_PRINCIPAL)
                ? staffAssignmentService.findActiveCampusIds(
                        user.userId(), com.carenest.utils.enums.StaffRole.VICE_PRINCIPAL, today)
                : Set.of();
        Set<Long> taught = staffAssignmentService.findCurrentTeacherClassroomIds(user.userId(), today);
        Set<Long> led = staffAssignmentService.findActiveTeamLeaderAgeGroupIds(user.userId(), schoolYearId, today);
        return classes.stream()
                .filter(c -> campuses.contains(c.campusId())
                        || taught.contains(c.id())
                        || (c.ageGroupId() != null && led.contains(c.ageGroupId())))
                .toList();
    }

    private Map<Long, String> ageGroupCodes() {
        return schoolStructureService.findAgeGroups().stream()
                .collect(Collectors.toMap(AgeGroupResponse::id, AgeGroupResponse::code));
    }

    private ClassroomInfoResponse requireClass(Long classId) {
        return classroomService
                .findClassroomInfo(classId)
                .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_NOT_FOUND));
    }

    /** EDU-64: hai giáo viên cùng xem, nhưng chỉ GV phụ trách chính đang hiệu lực được ghi hồ sơ lớp. */
    private boolean isHomeroomAuthor(CurrentUser user, ClassroomInfoResponse classroom) {
        if (!user.hasRole(CareNestRole.TEACHER)) return false;
        Long homeroomId = staffAssignmentService
                .findHomeroomTeacherIds(List.of(classroom.id()), LocalDate.now(clock))
                .get(classroom.id());
        return Objects.equals(homeroomId, user.userId());
    }

    private void requireClassDocAuthor(CurrentUser user, ClassroomInfoResponse classroom, String kind) {
        if (!isClassDocAuthor(user, classroom, kind)) throw GlobalException.of(ApiCode.CLASS_DOC_TEACHER_ONLY);
    }

    /**
     * EDU-110 (11): loại hồ sơ có HT là người soạn ⇒ chỉ HT có phân công hiệu lực (có mã soạn) soạn hồ sơ của mọi
     * lớp, GV phụ trách chính không soạn; loại khác giữ luật cũ (GV phụ trách chính của lớp).
     */
    /** Người soạn theo chính sách đã nạp sẵn của danh sách. */
    private boolean authorIn(CurrentUser user, ClassroomInfoResponse cls, String kind, ClassListContext context) {
        var policy = context.policies().get(EduClassDoc.policyType(kind));
        return policy == null
                ? isClassDocAuthor(user, cls, kind)
                : isClassDocAuthor(user, cls, kind, policy, context.homerooms());
    }

    private boolean isClassDocAuthor(CurrentUser user, ClassroomInfoResponse classroom, String kind) {
        return isClassDocAuthor(user, classroom, kind, eduWorkflowService.loadPolicy(kind), null);
    }

    /** homerooms: GV phụ trách chính theo lớp đã nạp sẵn của danh sách; null ⇒ tra riêng lớp này. */
    private boolean isClassDocAuthor(
            CurrentUser user,
            ClassroomInfoResponse classroom,
            String kind,
            EduWorkflowPolicy.RolePolicy policy,
            Map<Long, Long> homerooms) {
        // EDU-110 (12): mỗi loại hồ sơ đúng một vai trò soạn; người soạn theo vai trò đó, kèm phạm vi
        String docKey = EduClassDoc.policyType(kind);
        EduWorkflowPolicy.Role creator = policy.creators().isEmpty()
                ? EduWorkflowPolicy.Role.TEACHER
                : policy.creators().getFirst();
        return switch (creator) {
            case PRINCIPAL -> accessPolicy.isPrincipal(user) && accessPolicy.canAuthorDoc(user, docKey);
            // PHT chuyên môn có mã soạn, mọi điểm trường
            case VICE_PRINCIPAL -> accessPolicy.isVicePrincipal(user) && accessPolicy.canAuthorDoc(user, docKey);
            case TEAM_LEADER ->
                accessPolicy.isTeamLeaderOf(user, classroom.schoolYearId(), classroom.ageGroupId())
                        && accessPolicy.canAuthorDoc(user, docKey);
            case TEACHER ->
                homerooms == null
                        ? isHomeroomAuthor(user, classroom)
                        : user.hasRole(CareNestRole.TEACHER)
                                && Objects.equals(homerooms.get(classroom.id()), user.userId());
        };
    }

    /** EDU-12: tài liệu lớp chỉ nhận tổ đã ban hành đúng nhóm tuổi, năm học của lớp. */
    private EduPlan requireIssuedPlan(Long yearPlanId, ClassroomInfoResponse cls) {
        EduPlan plan = yearPlanRepository
                .findById(yearPlanId)
                .orElseThrow(() -> GlobalException.of(ApiCode.YEAR_PLAN_NOT_FOUND));
        if (plan.getPlanLevel() != EduPlanLevel.TEAM
                || !plan.getSchoolYearId().equals(cls.schoolYearId())
                || !plan.getAgeGroupId().equals(cls.ageGroupId())) {
            throw GlobalException.of(ApiCode.YEAR_PLAN_CLASS_MISMATCH);
        }
        if (plan.getStatus() != EduPlanStatus.APPROVED) {
            throw GlobalException.of(ApiCode.YEAR_PLAN_NOT_ISSUED);
        }
        return plan;
    }

    /** EDU-64: nhánh và kế hoạch giáo dục ngày được soạn song song; giáo án cần kế hoạch giáo dục ngày đã lưu. */
    private void requireCanCreate(String kind, Long classId, Long yearPlanId, Long themeId, LocalDate weekStart) {
        if (EduClassDoc.BRANCH.equals(kind)) {
            return;
        }
        List<EduClassDoc> docs = classDocRepository.findAllByClassroomIdAndYearPlanId(classId, yearPlanId);
        if ((EduClassDoc.WEEK.equals(kind) || EduClassDoc.DAY.equals(kind))
                && docs.stream()
                        .noneMatch(d -> EduClassDoc.THEME.equals(d.getKind()) && themeId.equals(d.getThemeId()))) {
            throw GlobalException.of(ApiCode.THEME_PLAN_NOT_SAVED);
        }
        // EDU-14 (Tiền 13/11/2026): tuần chưa có tên chủ đề nhánh thì chưa tạo kế hoạch tuần/ngày; bản đã tạo vẫn sửa
        // được
        if ((EduClassDoc.WEEK.equals(kind) || EduClassDoc.DAY.equals(kind)) && weekStart != null) {
            boolean named = !branchNames(yearPlanId, docs)
                    .path(weekStart.toString())
                    .asString("")
                    .isBlank();
            if (!named) throw GlobalException.of(ApiCode.BRANCH_WEEKS_UNNAMED, 1);
        }
    }

    /**
     * Spec 003 FR-002/005: kế hoạch giáo dục chủ đề cần tên nhánh mọi tuần của kỳ + kế hoạch chủ đề/tuần của chủ đề "theo kỳ"; hồ sơ
     * chủ đề cần kế hoạch giáo dục chủ đề đã từng ban hành, giáo án ngày mọi tuần (+ kế hoạch chủ đề/tuần nếu "theo chủ đề").
     */
    private void requireCanSubmit(EduClassDoc root, List<EduClassDoc> docs, SchoolYearDetailResponse year) {
        submitChecks(root, docs, year).forEach(c -> c.run().run());
    }

    /** Một tiêu chí gửi duyệt: chạy ném GlobalException khi chưa đạt. */
    private record SubmitCheck(String key, String label, Runnable run) {}

    /**
     * Spec 004 FR-003, EDU-75, EDU-80, EDU-95: tiêu chí gửi theo thứ tự; gửi duyệt dừng ở tiêu chí đầu tiên chưa đạt, khung
     * Kiểm tra chạy hết.
     */
    private List<SubmitCheck> submitChecks(EduClassDoc root, List<EduClassDoc> docs, SchoolYearDetailResponse year) {
        Long classId = root.getClassroomId();
        Long planId = root.getYearPlanId();
        if (EduClassDoc.SEMESTER.equals(root.getKind())) {
            return List.of(
                    new SubmitCheck("semesterConfigured", "Năm học đã cấu hình học kỳ", () -> {
                        if (!EduSemesters.configured(year))
                            throw GlobalException.of(ApiCode.INVALID_VALUE, "năm học chưa cấu hình học kỳ");
                    }),
                    // Spec 004 FR-003: đủ tên nhánh, kế hoạch chủ đề, kế hoạch tuần của mọi chủ đề trong kỳ
                    new SubmitCheck(
                            "semesterParts", "Đủ tên nhánh, kế hoạch chủ đề và kế hoạch tuần của học kỳ", () -> {
                                if (!EduSemesters.configured(year)) return;
                                ArrayNode missing = missingParts(root, docs, year);
                                if (!missing.isEmpty())
                                    throw GlobalException.withData(
                                            ApiCode.SEMESTER_PACKAGE_INCOMPLETE,
                                            objectMapper.createObjectNode().set("details", missing));
                            }),
                    new SubmitCheck(
                            "goalsCovered",
                            "Mọi mục tiêu được xếp trong kế hoạch tuần",
                            () -> requireGoalsCovered(root, docs, year)));
        }
        Long themeId = root.getThemeId();
        java.util.function.Supplier<List<TeachingWeek>> weeks = () -> teachingWeeks(classId, planId, true).stream()
                .filter(w -> themeId.equals(w.themeId()))
                .toList();
        return List.of(
                new SubmitCheck("semesterReleased", "Kế hoạch giáo dục chủ đề chứa chủ đề đã ban hành", () -> {
                    if (!semesterReleased(classId, planId, themeId, docs, year, true))
                        throw GlobalException.of(ApiCode.SEMESTER_PACKAGE_NOT_RELEASED);
                }),
                new SubmitCheck("branchNames", "Mọi tuần của chủ đề đã đặt tên chủ đề nhánh", () -> {
                    JsonNode names = branchNames(planId, docs);
                    long empty = weeks.get().stream()
                            .filter(w -> names.path(w.start().toString())
                                    .asString("")
                                    .isBlank())
                            .count();
                    if (empty > 0) throw GlobalException.of(ApiCode.BRANCH_WEEKS_UNNAMED, empty);
                }),
                new SubmitCheck("weeklyLessons", "Đủ giáo án ngày cho mọi tuần của chủ đề", () -> {
                    List<TeachingWeek> themeWeeks = weeks.get();
                    List<String> missing = new ArrayList<>();
                    for (int i = 0; i < themeWeeks.size(); i++) {
                        LocalDate start = themeWeeks.get(i).start();
                        boolean hasDay = docs.stream()
                                .anyMatch(d -> EduClassDoc.DAY.equals(d.getKind()) && start.equals(d.getWeekStart()));
                        if (!hasDay) missing.add("nhánh " + (i + 1));
                    }
                    if (!missing.isEmpty())
                        throw GlobalException.of(ApiCode.WEEKLY_LESSONS_MISSING, String.join(", ", missing));
                }),
                new SubmitCheck(
                        "daySections",
                        "Mỗi ngày học đủ 4 mục có nội dung",
                        () -> requireDaySections(planId, weeks.get(), docs)),
                new SubmitCheck(
                        "goalsCovered",
                        "Mọi mục tiêu của chủ đề được xếp vào ngày học",
                        () -> requireGoalsCovered(root, docs, year)),
                new SubmitCheck("aiSettled", "Không còn phần AI gợi ý chưa Giữ / Bỏ", () -> {
                    Set<LocalDate> starts =
                            weeks.get().stream().map(TeachingWeek::start).collect(Collectors.toSet());
                    long pending = docs.stream()
                            .filter(d -> EduClassDoc.DAY.equals(d.getKind()) && starts.contains(d.getWeekStart()))
                            .flatMap(d -> {
                                List<JsonNode> days = new ArrayList<>();
                                readObject(d.getContent()).path("days").forEach(days::add);
                                return days.stream();
                            })
                            .filter(day -> !day.path("aiSteps").isEmpty())
                            .count();
                    if (pending > 0) throw GlobalException.of(ApiCode.AI_DRAFT_PENDING, pending);
                }));
    }

    /**
     * EDU-80: gửi gói học kỳ hoặc kế hoạch giáo dục ngày thiếu MT của chủ đề ⇒ 7396; gửi kế hoạch giáo dục chủ đề cuối hoặc hồ sơ của chủ đề bắt đầu muộn nhất thiếu MT
     * của năm ⇒ 7397. MT đã dạy = MT của thẻ xếp vào ngày dạy (bỏ ngày nghỉ); hoạt động gõ tay không tính (FR-030, FR-031).
     */
    private void requireGoalsCovered(EduClassDoc root, List<EduClassDoc> docs, SchoolYearDetailResponse year) {
        Long planId = root.getYearPlanId();
        boolean semester = EduClassDoc.SEMESTER.equals(root.getKind());
        Long draftTheme = semester ? null : root.getThemeId();
        var rows = eduConfigService.getEduConfig().weekRows();
        List<EduBreak> breaks = breakRepository.findAllByYearPlanIdOrderBySortOrderAsc(planId);
        List<TeachingWeek> weeks = teachingWeeks(root.getClassroomId(), planId, true);
        if (semester) requireSemesterThemesPlaced(semesterGaps(root, docs, year, weeks, rows, breaks));
        if (!semester) {
            ObjectNode themeContent = themeContentOf(draftTheme, docs);
            Set<Long> taught = taughtGoals(
                    weeks.stream().filter(w -> draftTheme.equals(w.themeId())).toList(),
                    docs,
                    rows,
                    breaks,
                    draftTheme);
            requireCovered(
                    themeGoals.ofTheme(planId, draftTheme, themeContent.path("customTicks")),
                    taught,
                    ApiCode.THEME_GOALS_NOT_COVERED);
        }
        boolean yearEnd;
        if (semester) yearEnd = root.getSemesterNo() != null && root.getSemesterNo() == 2;
        else {
            LocalDate own = themeStart(draftTheme, docs);
            yearEnd = own != null
                    && themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(planId).stream()
                            .map(t -> themeStart(t.getId(), docs))
                            .filter(Objects::nonNull)
                            .noneMatch(own::isBefore);
        }
        if (yearEnd)
            requireCovered(
                    themeGoals.ofYear(planId),
                    taughtGoals(weeks, docs, rows, breaks, draftTheme),
                    ApiCode.YEAR_GOALS_NOT_COVERED);
    }

    /**
     * EDU-80 (Tiền 19/12/2026): gói học kỳ còn MT của một chủ đề trong kỳ chưa được xếp vào ngày nào ⇒ 7396, chi tiết theo chủ
     * đề (themeId, themeName, goalId, goalNo, label). Tính theo bản kế hoạch tuần theo kỳ; hoạt động gõ tay không MT không tính.
     */
    private List<EduThemeGaps.Gap> semesterGaps(
            EduClassDoc root,
            List<EduClassDoc> docs,
            SchoolYearDetailResponse year,
            List<TeachingWeek> weeks,
            List<com.carenest.dto.eduplan.EduConfigResponse.WeekRow> rows,
            List<EduBreak> breaks) {
        Long planId = root.getYearPlanId();
        // Hồ sơ ngày có thể đã có tuần hiệu lực riêng (EDU-79), chỉ kiểm tuần của gói đang gửi.
        List<EduClassDoc> semesterDocs =
                docs.stream().filter(d -> !EduClassDoc.DAY.equals(d.getKind())).toList();
        return EduThemeGaps.of(
                semesterThemes(planId, root.getSemesterNo(), docs, year),
                id -> themeRepository.findById(id).map(EduTheme::getName).orElse(""),
                id -> themeGoals.ofTheme(planId, id, themeContentOf(id, docs).path("customTicks")),
                id -> taughtGoals(
                        weeks.stream().filter(w -> id.equals(w.themeId())).toList(), semesterDocs, rows, breaks, null));
    }

    private void requireSemesterThemesPlaced(List<EduThemeGaps.Gap> gaps) {
        if (gaps.isEmpty()) return;
        ArrayNode details = objectMapper.createArrayNode();
        for (EduThemeGaps.Gap gap : gaps)
            for (EduThemeGoals.GoalRef g : gap.goals())
                details.addObject()
                        .put("themeId", gap.themeId())
                        .put("themeName", gap.themeName())
                        .put("goalId", g.goalId())
                        .put("goalNo", g.goalNo())
                        .put("label", g.label());
        ObjectNode data = objectMapper.createObjectNode();
        data.set("details", details);
        throw GlobalException.withData(ApiCode.THEME_GOALS_NOT_COVERED, data, EduThemeGaps.message(gaps));
    }

    private void requireCovered(List<EduThemeGoals.GoalRef> goals, Set<Long> taught, ApiCode code) {
        List<EduThemeGoals.GoalRef> missing =
                goals.stream().filter(g -> !taught.contains(g.goalId())).toList();
        if (missing.isEmpty()) return;
        ArrayNode details = objectMapper.createArrayNode();
        missing.forEach(g -> details.addObject().put("goalId", g.goalId()).put("goalNo", g.goalNo()));
        ObjectNode data = objectMapper.createObjectNode();
        data.set("details", details);
        throw GlobalException.withData(
                // EDU-58: câu lỗi dùng nhãn MT của kế hoạch (vd. "TC1.1"), chưa đặt nhãn thì "MT" + số
                code, data, missing.stream().map(EduThemeGoals.GoalRef::label).collect(Collectors.joining(", ")));
    }

    private ObjectNode themeContentOf(Long themeId, List<EduClassDoc> docs) {
        return docs.stream()
                .filter(d -> EduClassDoc.THEME.equals(d.getKind()) && themeId.equals(d.getThemeId()))
                .findFirst()
                .map(d -> readObject(d.getContent()))
                .orElse(objectMapper.createObjectNode());
    }

    /**
     * MT đã dạy qua các tuần. Bản tuần (R7): chủ đề đang gửi hồ sơ dùng bản sửa trong hồ sơ nếu có; chủ đề khác dùng bản hiệu
     * lực (bản hồ sơ đã ban hành, không thì bản theo kỳ).
     */
    private Set<Long> taughtGoals(
            List<TeachingWeek> weeks,
            List<EduClassDoc> docs,
            List<com.carenest.dto.eduplan.EduConfigResponse.WeekRow> rows,
            List<EduBreak> breaks,
            Long draftTheme) {
        Map<Long, JsonNode> themeCards = new HashMap<>();
        Set<Long> taught = new HashSet<>();
        for (TeachingWeek w : weeks) {
            EduClassDoc dayDoc = docs.stream()
                    .filter(d ->
                            EduClassDoc.DAY.equals(d.getKind()) && w.start().equals(d.getWeekStart()))
                    .findFirst()
                    .orElse(null);
            ObjectNode dayContent = dayDoc == null ? objectMapper.createObjectNode() : readObject(dayDoc.getContent());
            boolean dossierWeek = dayContent.path("week").isObject()
                    && (w.themeId().equals(draftTheme) || dossierWeekEffective(dayDoc, dayContent));
            JsonNode content = dossierWeek
                    ? dayContent.path("week")
                    : docs.stream()
                            .filter(d -> EduClassDoc.WEEK.equals(d.getKind())
                                    && w.start().equals(d.getWeekStart()))
                            .findFirst()
                            .map(d -> (JsonNode) readObject(d.getContent()))
                            .orElse(objectMapper.createObjectNode());
            JsonNode cards = themeCards.computeIfAbsent(
                    w.themeId(), id -> EduActivityCards.normalizeTheme(themeContentOf(id, docs), rows, null));
            Map<String, JsonNode> byId = EduActivityCards.cards(cards, dossierWeek ? content : null);
            for (int day = 0; day < 5; day++) {
                if (isBreakDay(breaks, w.start().plusDays(day))) continue;
                for (var row : rows) {
                    JsonNode cell = content.path("grid").path(row.key());
                    boolean merged = row.canMerge() && cell.path("allWeek").asBoolean(row.allWeek());
                    List<String> keys =
                            merged ? List.of(row.key() + ".all") : List.of(row.key() + "." + day, row.key() + ".extra");
                    for (String key : keys)
                        content.path("picks")
                                .path(key)
                                .forEach(p -> taught.addAll(EduActivityCards.resolveGoals(p, byId)));
                }
            }
        }
        return taught;
    }

    /**
     * EDU-78: thẻ hoạt động của kế hoạch chủ đề. Bản cũ dựng thẻ từ ô chữ (giữ id "goalId#i"), MT đã rời chủ đề bị gỡ khỏi thẻ,
     * rồi kiểm R8; chữ cũ của MT đã thành thẻ thì bỏ. {@code validate=false}: chỉ chuẩn hóa bản trước để so khác.
     */
    private void normalizeThemeCards(ObjectNode content, Long planId, Long themeId, boolean validate) {
        boolean legacy = !content.has("activities");
        if (legacy && !hasLegacyActivities(content)) return;
        Set<Long> themeGoalIds = goalIds(themeGoals.ofTheme(planId, themeId, content.path("customTicks")));
        var rows = eduConfigService.getEduConfig().weekRows();
        ArrayNode cards = EduActivityCards.normalizeTheme(content, rows, themeGoalIds);
        content.set("activities", cards);
        EduActivityCards.dropGoalsOutside(cards, themeGoalIds, goalIds(themeGoals.ofYear(planId)));
        if (validate) EduActivityCards.validate(cards, themeGoalIds, slotKeys());
        content.path("rows").properties().forEach(e -> {
            if (e.getValue() instanceof ObjectNode row && themeGoalIds.contains(parseId(e.getKey())))
                row.remove("activities");
        });
    }

    private static boolean hasLegacyActivities(JsonNode content) {
        return content.path("rows")
                .valueStream()
                .anyMatch(r -> !r.path("activities").asString("").isBlank());
    }

    private static Set<Long> goalIds(List<EduThemeGoals.GoalRef> goals) {
        return goals.stream().map(EduThemeGoals.GoalRef::goalId).collect(Collectors.toSet());
    }

    private Set<String> slotKeys() {
        return eduConfigService.getEduConfig().weekRows().stream()
                .map(com.carenest.dto.eduplan.EduConfigResponse.WeekRow::key)
                .collect(Collectors.toSet());
    }

    /** R4/FR-018: bản tuần hiệu lực = bản sửa theo kế hoạch giáo dục ngày khi giáo án ngày đã ban hành, không thì bản theo kỳ. */
    private static boolean dossierWeekEffective(EduClassDoc dayDoc, JsonNode dayContent) {
        return dayDoc != null
                && dayContent.path("week").isObject()
                && (dayDoc.getStatus() == EduClassDocStatus.APPROVED
                        || dayDoc.getHistory() != null && dayDoc.getHistory().contains("\"revise_future\""));
    }

    private static final Map<String, String> DAY_SECTION_LABELS = Map.of(
            "hoc", "Hoạt động học",
            "ngoai_troi", "Hoạt động ngoài trời",
            "goc", "Hoạt động góc",
            "chieu", "Hoạt động chiều");
    private static final List<String> DAY_SECTIONS = List.of("hoc", "ngoai_troi", "goc", "chieu");
    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("dd/MM");

    /**
     * Spec 005 FR-007a: mỗi ngày dạy (bỏ ngày nghỉ) mỗi mục phải có chữ ở mục đích, chuẩn bị hoặc cô/trẻ/ghi chú của
     * một dòng; tên dòng không tính. Ngày bố cục cũ (chưa có {@code sections}) bỏ qua tới khi Web chuẩn hóa lúc lưu.
     */
    private void requireDaySections(Long planId, List<TeachingWeek> weeks, List<EduClassDoc> docs) {
        Set<LocalDate> starts = weeks.stream().map(TeachingWeek::start).collect(Collectors.toSet());
        List<EduBreak> breaks = breakRepository.findAllByYearPlanIdOrderBySortOrderAsc(planId);
        List<String> labels = new ArrayList<>();
        ArrayNode details = objectMapper.createArrayNode();
        docs.stream()
                .filter(d -> EduClassDoc.DAY.equals(d.getKind()) && starts.contains(d.getWeekStart()))
                .flatMap(d -> {
                    List<JsonNode> days = new ArrayList<>();
                    readObject(d.getContent()).path("days").forEach(days::add);
                    return days.stream();
                })
                .filter(day -> day.path("sections").isObject())
                .sorted(Comparator.comparing(day -> day.path("date").asString("")))
                .forEach(day -> {
                    LocalDate date;
                    try {
                        date = LocalDate.parse(day.path("date").asString(""));
                    } catch (DateTimeParseException ex) {
                        return;
                    }
                    if (isBreakDay(breaks, date)) return;
                    for (String key : DAY_SECTIONS) {
                        if (sectionHasText(day.path("sections").path(key))) continue;
                        labels.add("Thứ " + (date.getDayOfWeek().getValue() + 1) + " " + DAY_MONTH.format(date) + ": "
                                + DAY_SECTION_LABELS.get(key));
                        details.addObject().put("date", date.toString()).put("section", key);
                    }
                });
        if (!labels.isEmpty()) {
            ObjectNode data = objectMapper.createObjectNode();
            data.set("details", details);
            throw GlobalException.withData(ApiCode.DAY_PLAN_SECTION_EMPTY, data, String.join(", ", labels));
        }
    }

    private static boolean sectionHasText(JsonNode section) {
        if (!section.path("aims").asString("").isBlank()
                || !section.path("prep").asString("").isBlank()) return true;
        for (JsonNode row : section.path("rows")) {
            for (String field : List.of("teacher", "child", "note"))
                if (!row.path(field).asString("").isBlank()) return true;
        }
        return false;
    }

    /** Spec 004 FR-003: phần còn thiếu của kế hoạch giáo dục chủ đề; tuần nghỉ cả tuần không nằm trong danh sách tuần học. */
    private ArrayNode missingParts(EduClassDoc root, List<EduClassDoc> docs, SchoolYearDetailResponse year) {
        ArrayNode out = objectMapper.createArrayNode();
        if (!EduSemesters.configured(year)) return out;
        List<Long> themes = semesterThemes(root.getYearPlanId(), root.getSemesterNo(), docs, year);
        JsonNode names = branchNames(root.getYearPlanId(), docs);
        List<TeachingWeek> weeks = teachingWeeks(root.getClassroomId(), root.getYearPlanId(), true);
        for (Long themeId : themes) {
            if (docs.stream().noneMatch(d -> EduClassDoc.THEME.equals(d.getKind()) && themeId.equals(d.getThemeId())))
                out.addObject().put("kind", EduClassDoc.THEME).put("themeId", String.valueOf(themeId));
            for (TeachingWeek w : weeks) {
                if (!themeId.equals(w.themeId())) continue;
                if (names.path(w.start().toString()).asString("").isBlank())
                    out.addObject()
                            .put("kind", EduClassDoc.BRANCH)
                            .put("themeId", String.valueOf(themeId))
                            .put("weekStart", w.start().toString());
                if (docs.stream()
                        .noneMatch(d -> EduClassDoc.WEEK.equals(d.getKind())
                                && w.start().equals(d.getWeekStart())))
                    out.addObject()
                            .put("kind", EduClassDoc.WEEK)
                            .put("themeId", String.valueOf(themeId))
                            .put("weekStart", w.start().toString());
            }
        }
        return out;
    }

    private static void requireKind(String kind) {
        if (!Set.of(
                        EduClassDoc.BRANCH,
                        EduClassDoc.THEME,
                        EduClassDoc.WEEK,
                        EduClassDoc.DAY,
                        EduClassDoc.SEMESTER,
                        EduClassDoc.DOSSIER)
                .contains(kind)) {
            throw GlobalException.of(ApiCode.INVALID_VALUE, "loại tài liệu");
        }
    }

    private static Long requireLong(ObjectNode doc, String field) {
        try {
            return Long.valueOf(doc.path(field).asString("").trim());
        } catch (NumberFormatException ex) {
            throw GlobalException.withCause(ApiCode.REQUIRED_FIELD_MISSING, ex, field);
        }
    }

    private static LocalDate requireDate(ObjectNode doc, String field) {
        try {
            return LocalDate.parse(doc.path(field).asString("").trim());
        } catch (DateTimeParseException ex) {
            throw GlobalException.withCause(ApiCode.INVALID_DATE_FORMAT, ex, field);
        }
    }

    private static ObjectNode contentOf(ObjectNode doc) {
        ObjectNode content = doc.deepCopy();
        content.remove(META_FIELDS);
        return content;
    }

    private String now() {
        return LocalDateTime.now(clock.withZone(SCHOOL_ZONE)).format(HISTORY_TIME);
    }

    private List<ObjectNode> toNodes(
            CurrentUser currentUser,
            List<EduClassDoc> docs,
            String kind,
            Map<Long, EduWorkflowPolicy.Evaluation> evaluations,
            ClassListContext context,
            boolean reviewView) {
        return docs.stream()
                .filter(d -> kind.equals(d.getKind()))
                .map(d -> context.viewOnly()
                        ? viewOnlyNode(currentUser, d, evaluations.get(d.getId()), context)
                        : visibleInList(currentUser, d, context, reviewView)
                                ? toNode(currentUser, d, evaluations.get(d.getId()), context)
                                : publishedOrFrame(currentUser, d, context))
                .filter(Objects::nonNull)
                .toList();
    }

    /** Bản đầy đủ nhưng không quyền thao tác nào (Hiệu trưởng xem hồ sơ quá hạn). */
    private ObjectNode viewOnlyNode(
            CurrentUser currentUser,
            EduClassDoc doc,
            EduWorkflowPolicy.Evaluation evaluation,
            ClassListContext context) {
        ObjectNode node = toNode(currentUser, doc, evaluation, context);
        node.putObject("permissions");
        return node;
    }

    /**
     * Người chỉ xem gặp hồ sơ đang mở lại sửa phần tương lai: hiện nội dung bản ban hành gần nhất (FR-009);
     * chưa từng ban hành thì ẩn.
     */
    private ObjectNode releasedNode(CurrentUser currentUser, EduClassDoc doc, ClassListContext context) {
        EduClassDoc root = EduClassDoc.isRoot(doc.getKind())
                ? doc
                : context.docsByKey()
                        .get(containerKey(
                                doc, planDocsOf(doc, context), context.years().get(doc.getClassroomId())));
        if (root == null) return null;
        var releases = releasesOf(root.getId());
        if (releases.isEmpty()) {
            if (doc.getStatus() != EduClassDocStatus.APPROVED || root.getStatus() != EduClassDocStatus.APPROVED)
                return null;
            ObjectNode legacy = toNode(currentUser, doc, null, context);
            // Bản ban hành cũ chưa lưu lịch: người chỉ xem dùng lịch hiện hành (Tiền chốt 23/11)
            legacy.remove("branchNames");
            return publishedMetadata(legacy);
        }
        ObjectNode snapshot = readObject(releases.getLast().getPrintSnapshot());
        JsonNode member = null;
        for (JsonNode m : snapshot.path("members"))
            if (doc.getDocKey().equals(m.path("docKey").asString(""))) member = m.path("content");
        // Bản chụp chỉ chứa tài liệu con; chính gói/hồ sơ gốc đã ban hành thì giữ nội dung hiện hành
        boolean isRootDoc = root.getId().equals(doc.getId());
        if (!isRootDoc && (member == null || !member.isObject())) return null;
        ObjectNode node = toNode(currentUser, doc, null, context);
        node.remove("effectiveCalendar");
        if (member != null && member.isObject()) {
            JsonNode content = member;
            readObject(doc.getContent()).propertyNames().forEach(key -> {
                if (!META_FIELDS.contains(key)) node.remove(key);
            });
            content.properties().forEach(e -> {
                if (!META_FIELDS.contains(e.getKey())) node.set(e.getKey(), e.getValue());
            });
        }
        if (EduClassDoc.THEME.equals(doc.getKind()) && !member.has("activities")) {
            node.remove("activities");
            if (hasLegacyActivities(node))
                node.set(
                        "activities",
                        EduActivityCards.normalizeTheme(
                                node, eduConfigService.getEduConfig().weekRows(), null));
        }
        if (EduClassDoc.DAY.equals(doc.getKind()))
            node.put("effectiveWeek", member.path("week").isObject() ? "dossier" : "semester");
        if (EduClassDoc.SEMESTER.equals(doc.getKind())) {
            node.remove("branchNames");
            for (JsonNode m : snapshot.path("members")) {
                if (EduClassDoc.BRANCH.equals(m.path("kind").asString(""))) {
                    node.set("branchNames", m.path("names"));
                    // Snapshot cũ không có lịch nhánh ⇒ dùng lịch hiện hành (Tiền chốt 23/11)
                    // EDU-111 (8): gói đã duyệt bất biến; snapshot cũ thiếu lịch thì chỉ còn tên nhánh lúc ban hành
                    JsonNode calendar = m.path("content").isObject() ? m.path("content") : null;
                    if (calendar != null) node.set("effectiveCalendar", calendar);
                }
            }
        }
        // EDU-11: bản ban hành giữ tên lĩnh vực đã chốt
        if (snapshot.has("domainLabels")) node.set("domainLabels", snapshot.get("domainLabels"));
        node.put("status", EduClassDocStatus.APPROVED.name());
        if (node.has("containerStatus")) node.put("containerStatus", EduClassDocStatus.APPROVED.name());
        // dossierVersion là token khóa lạc quan của X-Dossier-Version (so với root.version), không phải số phiên bản
        // ban hành
        long lockVersion = root.getVersion() == null ? 0L : root.getVersion();
        node.put("version", lockVersion);
        node.put("dossierVersion", lockVersion);
        return publishedMetadata(node);
    }

    private ObjectNode publishedMetadata(ObjectNode node) {
        node.put("returned", false);
        node.put("releasedView", true);
        boolean canExport = node.path("permissions").path("canExport").asBoolean(false);
        node.putObject("permissions").put("canExport", canExport);
        node.remove(List.of(
                "approvals",
                "history",
                "review",
                "reviewDeadline",
                "canExtend",
                "canRequestExtension",
                "canRevise",
                "canDiscardRevision",
                "missing",
                "blockedReason",
                "deadlineState",
                "extendedTo",
                "daysLeft",
                "timeLocked"));
        return node;
    }

    private ObjectNode publishedOrFrame(CurrentUser currentUser, EduClassDoc doc, ClassListContext context) {
        // EDU-111 (5): người xem được lớp đọc lịch nhánh hiện tại ở mọi trạng thái, chỉ xem
        if (EduClassDoc.BRANCH.equals(doc.getKind())) return publishedMetadata(toNode(currentUser, doc, null, context));
        ObjectNode released = releasedNode(currentUser, doc, context);
        return released == null && EduClassDoc.SEMESTER.equals(doc.getKind())
                ? semesterFrameNode(currentUser, doc, context)
                : released;
    }

    private List<ObjectNode> overdueNodes(
            CurrentUser user, List<EduClassDoc> docs, String kind, ClassListContext context) {
        return docs.stream()
                .filter(d -> kind.equals(d.getKind()))
                .map(d -> overdueNode(user, d, context))
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * Tiền 11/11/2026: người chỉ xem vẫn thấy khung học kỳ (số học kỳ, các chủ đề) dù gói chưa ban hành; không kèm nội dung,
     * trạng thái, hạn, lịch sử, tên nhánh đang soạn.
     */
    private ObjectNode semesterFrameNode(CurrentUser currentUser, EduClassDoc doc, ClassListContext context) {
        ObjectNode full = toNode(currentUser, doc, null, context);
        ObjectNode node = objectMapper.createObjectNode();
        for (String field : List.of("id", "kind", "classId", "yearPlanId", "semesterNo", "themeIds"))
            if (full.has(field)) node.set(field, full.get(field));
        node.put("unreleased", true);
        node.put("releasedView", true);
        node.putObject("permissions");
        return node;
    }

    /**
     * Hiệu trưởng xem trạng thái, hạn và lịch sử mở của hồ sơ đủ điều kiện trên màn Kế hoạch quá hạn.
     */
    private ObjectNode overdueNode(CurrentUser currentUser, EduClassDoc root, ClassListContext context) {
        if (root.getStatus() == EduClassDocStatus.APPROVED) return null;
        ObjectNode node = toNode(currentUser, root, null, context);
        ArrayNode kept = objectMapper.createArrayNode();
        for (JsonNode e : readArray(root.getHistory())) {
            String action = e.path("action").asString("");
            if (ACTION_EXTEND.equals(action) || ACTION_REOPEN_REVIEW_DEADLINE.equals(action)) kept.add(e);
        }
        if (!node.path("canExtend").asBoolean(false)
                && !node.path("reviewDeadline").path("canReopen").asBoolean(false)
                && kept.isEmpty()) return null;
        node.set("history", kept);
        node.remove(List.of("approvals", "blockedReason", "effectiveCalendar", "branchNames", "missing", "review"));
        node.putObject("permissions");
        return node;
    }

    /**
     * GV phụ trách chính thấy mọi trạng thái hồ sơ lớp mình; người duyệt của lớp thấy bản Chờ duyệt; người khác chỉ thấy bản đã ban
     * hành (spec 002 FR-007, FR-016c).
     */
    private boolean visibleInList(CurrentUser user, EduClassDoc doc, ClassListContext context, boolean reviewView) {
        ClassroomInfoResponse owner = context.classes().get(doc.getClassroomId());
        if (owner != null && authorIn(user, owner, doc.getKind(), context)) return true;
        if (!reviewView || doc.getStatus() != EduClassDocStatus.REVIEW || EduClassDoc.BRANCH.equals(doc.getKind()))
            return false;
        ClassroomInfoResponse cls = context.classes().get(doc.getClassroomId());
        String type =
                policyTypeOf(doc, planDocsOf(doc, context), context.years().get(doc.getClassroomId()));
        var policy = context.policies().get(type);
        return cls != null
                && policy != null
                && policy.reviewers().stream()
                        .anyMatch(role -> context.scope().canReview(type, role, cls.ageGroupId(), cls.campusId()));
    }

    /** Dạng tài liệu của Web: nội dung soạn + id, lớp, kế hoạch năm, chủ đề, tuần, trạng thái, người duyệt, lịch sử. */
    private static boolean lastClassReviewWasReturned(ArrayNode history) {
        for (int i = history.size() - 1; i >= 0; i--) {
            String action = history.get(i).path("action").asString("");
            if (ACTION_REJECT.equals(action)) return true;
            if (ACTION_SUBMIT.equals(action) || ACTION_APPROVE.equals(action)) return false;
        }
        return false;
    }

    private ObjectNode toNode(CurrentUser currentUser, EduClassDoc doc) {
        var cls = requireClass(doc.getClassroomId());
        var evaluation = doc.getStatus() == EduClassDocStatus.REVIEW
                ? eduWorkflowService.evaluateClassDoc(doc, cls.ageGroupId(), LocalDate.now(clock))
                : null;
        return toNode(currentUser, doc, evaluation);
    }

    private ObjectNode toNode(CurrentUser currentUser, EduClassDoc doc, EduWorkflowPolicy.Evaluation evaluation) {
        return toNode(currentUser, doc, evaluation, null);
    }

    private ObjectNode toNode(
            CurrentUser currentUser,
            EduClassDoc doc,
            EduWorkflowPolicy.Evaluation evaluation,
            ClassListContext context) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("id", doc.getDocKey());
        node.put("kind", doc.getKind());
        node.put("classId", String.valueOf(doc.getClassroomId()));
        node.put("yearPlanId", String.valueOf(doc.getYearPlanId()));
        if (doc.getThemeId() != null) {
            node.put("themeId", String.valueOf(doc.getThemeId()));
        }
        if (doc.getWeekStart() != null) {
            node.put("weekStart", doc.getWeekStart().toString());
        }
        docContent(doc).properties().forEach(e -> {
            if (!META_FIELDS.contains(e.getKey())) {
                node.set(e.getKey(), e.getValue());
            }
        });
        // EDU-78: kế hoạch chủ đề luôn trả thẻ; bản cũ dựng từ ô chữ khi đọc (không ghi DB, research R2)
        if (EduClassDoc.THEME.equals(doc.getKind()) && !node.has("activities") && hasLegacyActivities(node))
            node.set(
                    "activities",
                    EduActivityCards.normalizeTheme(
                            node, eduConfigService.getEduConfig().weekRows(), null));
        // FR-018: bản tuần nào đang hiệu lực cho trang ngày, đánh giá trẻ (server quyết định)
        if (EduClassDoc.DAY.equals(doc.getKind()))
            node.put("effectiveWeek", dossierWeekEffective(doc, node) ? "dossier" : "semester");
        node.put("status", doc.publicStatus().name());
        node.put("version", doc.getVersion() != null ? doc.getVersion() : 0L);
        List<EduClassDoc> planDocs = context == null
                ? classDocRepository.findAllByClassroomIdAndYearPlanId(doc.getClassroomId(), doc.getYearPlanId())
                : planDocsOf(doc, context);
        EduClassDoc calendarDoc = EduClassDoc.BRANCH.equals(doc.getKind())
                ? doc
                : planDocs.stream()
                        .filter(d -> EduClassDoc.BRANCH.equals(d.getKind())
                                && d.getClassroomId().equals(doc.getClassroomId())
                                && d.getYearPlanId().equals(doc.getYearPlanId())
                                && d.getStatus() == EduClassDocStatus.APPROVED)
                        .findFirst()
                        .orElse(null);
        node.put("calendarRevision", calendarDoc == null ? -1L : calendarDoc.getVersion());
        if (calendarDoc != null) {
            ObjectNode calendar = branchStore.rawContent(calendarDoc);
            node.set(
                    "effectiveCalendar",
                    objectMapper.createObjectNode().set("themeSchedules", calendar.path("themeSchedules")));
            ((ObjectNode) node.path("effectiveCalendar")).set("branches", calendar.path("branches"));
        }
        node.set("approvals", readArray(doc.getApprovals()));
        node.set("history", readArray(doc.getHistory()));
        Long lastAuthor = doc.lastAuthorOrCreator();
        if (lastAuthor != null)
            node.put(
                    "lastAuthorName",
                    (context == null ? accountService.findFullNames(List.of(lastAuthor)) : context.authorNames())
                            .get(lastAuthor));
        EduPlan cachedPlan = context == null ? null : context.plans().get(doc.getYearPlanId());
        if (context == null) {
            yearPlanRepository
                    .findById(doc.getYearPlanId())
                    .ifPresent(plan -> node.put("yearPlanVersion", plan.getVersionNo()));
        } else if (cachedPlan != null) {
            node.put("yearPlanVersion", cachedPlan.getVersionNo());
        }
        node.put(
                "superseded",
                context == null
                        ? isSuperseded(doc.getYearPlanId())
                        : context.supersededPlanIds().contains(doc.getYearPlanId()));
        if (doc.getSourceDocId() != null) {
            EduClassDoc source = context == null
                    ? classDocRepository.findById(doc.getSourceDocId()).orElse(null)
                    : context.docsById().get(doc.getSourceDocId());
            if (source != null) node.put("sourceDocKey", source.getDocKey());
        }
        ClassroomInfoResponse cls = context == null
                ? requireClass(doc.getClassroomId())
                : context.classes().get(doc.getClassroomId());
        SchoolYearDetailResponse year =
                context == null ? yearOf(cls) : context.years().get(doc.getClassroomId());
        String type = policyTypeOf(doc, planDocs, year);
        var policy = context == null
                ? eduWorkflowService.loadPolicy(type)
                : context.policies().get(type);
        node.set(
                "review",
                objectMapper.valueToTree(eduWorkflowService.toReviewStateResponse(
                        context == null ? eduWorkflowService.getPolicyRevision() : context.policyRevision(),
                        doc.getReviewRound(),
                        policy,
                        evaluation,
                        doc.getApprovals(),
                        doc.getCompletedAt(),
                        doc.getCompletionPolicy(),
                        doc.getPrintSnapshot())));
        EduClassDoc root = doc;
        String containerKey = containerKey(doc, planDocs, year);
        if (containerKey != null) {
            root = planDocs.stream()
                    .filter(d -> containerKey.equals(d.getDocKey()))
                    .findFirst()
                    .orElse(doc);
            node.put("containerKey", containerKey);
            node.put("containerStatus", root.getStatus().name());
        }
        node.put(
                "returned",
                doc.publicStatus() == EduClassDocStatus.DRAFT
                        && lastClassReviewWasReturned(readArray(root.getHistory())));
        node.put("dossierVersion", root.getVersion() == null ? 0L : root.getVersion());
        // Danh sách dùng policy đã nạp một lần trong context, không đọc lại cài đặt cho từng hồ sơ
        EduWorkflowPolicy.RolePolicy authorPolicy =
                context == null ? null : context.policies().get(EduClassDoc.policyType(doc.getKind()));
        boolean author = authorPolicy == null
                ? isClassDocAuthor(currentUser, cls, doc.getKind())
                : isClassDocAuthor(currentUser, cls, doc.getKind(), authorPolicy, context.homerooms());
        // EDU-81: trình chiếu chỉ đọc, giữ thông tin người soạn cả khi các quyền ghi bị khóa.
        if (EduClassDoc.DAY.equals(doc.getKind())) node.put("isDayAuthor", author);
        // EDU-89: năm đã kết thúc / năm sắp tới chưa tới ngày mở chuẩn bị ⇒ chỉ xem
        boolean yearOpen = planYearOpen(year);
        boolean activeVersion = context == null
                ? !isSuperseded(doc.getYearPlanId())
                : !context.supersededPlanIds().contains(doc.getYearPlanId());
        boolean reviewable = evaluation != null
                && evaluation.waitingRole() != null
                && !(context == null
                                ? eduWorkflowService.getUnionAuthorUserIdsForDossier(doc)
                                : context.authors().getOrDefault(doc.getId(), Set.of()))
                        .contains(currentUser.userId())
                && (context == null
                        ? accessPolicy.canReviewClassDoc(
                                currentUser,
                                type,
                                evaluation.waitingRole(),
                                cls.schoolYearId(),
                                cls.ageGroupId(),
                                cls.id())
                        : context.scope().canReview(type, evaluation.waitingRole(), cls.ageGroupId(), cls.campusId()));
        // Lịch sử duyệt (ghi chú gửi, lý do trả lại) chỉ cho người soạn và người duyệt (FR-019)
        boolean seesHistory = author
                || reviewable
                || readArray(doc.getHistory())
                        .valueStream()
                        .anyMatch(e -> e.path("actorId").asLong(-1) == currentUser.userId());
        if (!seesHistory) node.set("history", objectMapper.createArrayNode());
        node.set("releases", releasesOf(doc));
        String blocked = null;
        boolean reviewDeadlineLocked = false;
        if (EduClassDoc.isRoot(doc.getKind())) {
            RootInfo info = rootInfo(
                    doc,
                    planDocs,
                    year,
                    context == null
                            ? openedOn(doc.getClassroomId())
                            : context.opened().get(doc.getClassroomId()),
                    LocalDate.now(clock));
            node.put(
                    "deadline",
                    info.deadline().deadline() == null
                            ? null
                            : info.deadline().deadline().toString());
            node.put(
                    "extendedTo",
                    info.deadline().extendedTo() == null
                            ? null
                            : info.deadline().extendedTo().toString());
            if (info.deadline().daysLeft() != null)
                node.put("daysLeft", info.deadline().daysLeft());
            node.put("deadlineState", info.deadline().state());
            node.put("everReleased", info.everReleased());
            ArrayNode themeIds = node.putArray("themeIds");
            info.themeIds().forEach(id -> themeIds.add(String.valueOf(id)));
            if (doc.getSemesterNo() != null) node.put("semesterNo", doc.getSemesterNo());
            if (EduClassDoc.SEMESTER.equals(doc.getKind())) {
                node.set("branchNames", semesterBranchNames(doc, planDocs, year));
                if (doc.getStatus() == EduClassDocStatus.APPROVED) applyReleasedBranches(doc, node);
            }
            blocked = !doc.getStatus().editable()
                    ? "NOT_DRAFT"
                    : EduDeadline.OVERDUE.equals(info.deadline().state())
                            ? "DEADLINE_PASSED"
                            : EduClassDoc.DOSSIER.equals(doc.getKind())
                                            && !semesterReleased(
                                                    doc.getClassroomId(),
                                                    doc.getYearPlanId(),
                                                    doc.getThemeId(),
                                                    planDocs,
                                                    year,
                                                    true)
                                    ? "SEMESTER_NOT_RELEASED"
                                    : null;
            node.put("blockedReason", blocked);
            if (EduClassDoc.DOSSIER.equals(doc.getKind())) {
                EduSemesters.of(year, themeStart(doc.getThemeId(), planDocs))
                        .ifPresent(no -> node.put("themeSemesterNo", no));
                node.put(
                        "dayComposeBlocked",
                        dayComposeBlocked(doc.getClassroomId(), doc.getYearPlanId(), doc.getThemeId(), planDocs, year));
            }
            boolean locked = timeLocked(doc, info, LocalDate.now(clock));
            node.put("timeLocked", locked);
            EduReviewDeadline.Info reviewDeadline = reviewDeadlineOf(info);
            reviewDeadlineLocked = reviewDeadline.locked();
            ObjectNode reviewDeadlineNode = node.putObject("reviewDeadline");
            reviewDeadlineNode.put(
                    "lockFrom",
                    reviewDeadline.lockFrom() == null
                            ? null
                            : reviewDeadline.lockFrom().toString());
            reviewDeadlineNode.put(
                    "reopenUntil",
                    reviewDeadline.reopenUntil() == null
                            ? null
                            : reviewDeadline.reopenUntil().toString());
            reviewDeadlineNode.put("locked", reviewDeadline.locked());
            reviewDeadlineNode.put("isCurrentReviewer", reviewable);
            boolean canExtend = yearOpen
                    && accessPolicy.isPrincipal(currentUser)
                    && info.deadline().canExtend(doc.getStatus(), activeVersion);
            reviewDeadlineNode.put("canReopen", canExtend);
            reviewDeadlineNode.put("reason", reviewDeadlineReasonOf(doc));
            node.put("canExtend", canExtend);
            // EDU-109 (10): người soạn (Nháp/Trả lại) hoặc người duyệt đang tới lượt nhắn Hiệu trưởng mở hạn
            node.put(
                    "canRequestExtension",
                    yearOpen
                            && !accessPolicy.isPrincipal(currentUser)
                            && info.deadline().canExtend(doc.getStatus(), activeVersion)
                            && (doc.getStatus() == EduClassDocStatus.REVIEW ? reviewable : author));
            if (accessPolicy.isPrincipal(currentUser) && info.extensionBefore() != null) {
                node.put("extensionBefore", info.extensionBefore().toString());
            }
            node.put(
                    "canRevise",
                    yearOpen && author && activeVersion && doc.getStatus() == EduClassDocStatus.APPROVED && !locked);
            node.put("canDiscardRevision", yearOpen && canDiscardRevision(currentUser, doc));
            if (EduClassDoc.SEMESTER.equals(doc.getKind()) && author)
                node.set("missing", missingParts(doc, planDocs, year));
            if (!author) {
                node.putNull("blockedReason");
                node.remove("dayComposeBlocked");
            }
        }
        boolean rootKind = EduClassDoc.isRoot(doc.getKind());
        ObjectNode permissions = node.putObject("permissions");
        permissions.put(
                "canEdit",
                yearOpen
                        && author
                        && activeVersion
                        && !rootKind
                        && doc.getStatus() != EduClassDocStatus.REVIEW
                        && root.getStatus() != EduClassDocStatus.REVIEW
                        && memberEditable(doc, root, planDocs));
        permissions.put(
                "canSubmit",
                yearOpen && author && activeVersion && doc.getStatus().editable() && rootKind && blocked == null);
        permissions.put("canApprove", yearOpen && reviewable && rootKind && !reviewDeadlineLocked);
        permissions.put("canReturn", yearOpen && reviewable && rootKind && !reviewDeadlineLocked);
        permissions.put("canReject", yearOpen && reviewable && rootKind && !reviewDeadlineLocked);
        // EDU-90: mỗi tài liệu (cả gói/hồ sơ) xét theo người tạo của chính nó
        permissions.put(
                "canExport",
                EduPlanAccessPolicy.canExport(
                        currentUser.userId(),
                        context == null
                                ? accessPolicy.effectiveRoles(currentUser, cls.schoolYearId())
                                : context.scope().roles(),
                        doc.getCreatedBy(),
                        creatorRole(doc, cls.schoolYearId(), context)));
        return node;
    }

    private EduWorkflowPolicy.Role creatorRole(EduClassDoc doc, Long schoolYearId, ClassListContext context) {
        if (context == null) return accessPolicy.creatorRole(doc.getCreatedBy(), schoolYearId, doc.getCreatedAt());
        String key = doc.getCreatedBy() + ":" + schoolYearId + ":"
                + (doc.getCreatedAt() == null ? null : LocalDate.ofInstant(doc.getCreatedAt(), clock.getZone()));
        return context.creatorRoles()
                .computeIfAbsent(
                        key,
                        k -> Optional.ofNullable(
                                accessPolicy.creatorRole(doc.getCreatedBy(), schoolYearId, doc.getCreatedAt())))
                .orElse(null);
    }

    // Nội dung kế hoạch chủ đề + giáo án tuần lúc ban hành, kèm chuỗi ký
    private String releaseSnapshot(
            String signatures, List<EduClassDoc> members, ObjectNode branchNames, ObjectNode calendar) {
        ObjectNode root = objectMapper.createObjectNode();
        root.set("signatures", signatures == null ? objectMapper.nullNode() : readObject(signatures));
        ArrayNode list = root.putArray("members");
        if (branchNames != null) {
            ObjectNode branch = list.addObject().put("kind", EduClassDoc.BRANCH);
            branch.set("names", branchNames);
            if (calendar != null) branch.set("content", calendar);
        }
        members.stream()
                .sorted(java.util.Comparator.comparing(EduClassDoc::getId))
                .forEach(m -> {
                    ObjectNode item = list.addObject();
                    item.put("kind", m.getKind());
                    item.put("docKey", m.getDocKey());
                    if (m.getWeekStart() != null)
                        item.put("weekStart", m.getWeekStart().toString());
                    item.set("content", readObject(m.getContent()));
                    // EDU-116: hủy phiên bản điều chỉnh khôi phục lượt duyệt và bản chụp ký từ đây (V275 bỏ detail lịch
                    // sử)
                    item.set("approvals", readArray(m.getApprovals()));
                    if (m.getPrintSnapshot() != null) item.set("printSnapshot", readObject(m.getPrintSnapshot()));
                });
        return root.toString();
    }

    private ArrayNode releasesOf(EduClassDoc doc) {
        ArrayNode list = objectMapper.createArrayNode();
        if (!EduClassDoc.isRoot(doc.getKind())) return list;
        var releases = releasesOf(doc.getId());
        Map<Long, String> names = accountService.findFullNames(
                releases.stream().map(EduClassDocRelease::getApprovedBy).collect(Collectors.toSet()));
        releases.forEach(r -> list.addObject()
                .put("id", r.getId())
                .put("version", r.getDossierVersion())
                .put("releasedAt", r.getReleasedAt().toString())
                .put("approvedBy", names.get(r.getApprovedBy())));
        return list;
    }

    @Override
    @Transactional(readOnly = true)
    public ObjectNode getClassDocRelease(CurrentUser currentUser, Long releaseId) {
        String logPrefix =
                LOG_PREFIX + "|getClassDocRelease|userId=" + currentUser.userId() + "|releaseId=" + releaseId;
        log.info("{}|START", logPrefix);
        try {
            requireView(currentUser);
            EduClassDocRelease release = releaseRepository
                    .findById(releaseId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_DOC_NOT_FOUND));
            EduClassDoc doc = classDocRepository
                    .findById(release.getClassDocId())
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_DOC_NOT_FOUND));
            // Bản đã ban hành: ai xem được lớp thì xem được (như bản APPROVED trong danh sách)
            ClassroomInfoResponse cls = requireClass(doc.getClassroomId());
            if (visibleClasses(currentUser, cls.schoolYearId(), LocalDate.now(clock)).stream()
                    .noneMatch(c -> c.id().equals(cls.id()))) throw GlobalException.of(ApiCode.CLASS_ACCESS_DENIED);
            ObjectNode response = readObject(release.getPrintSnapshot());
            response.put("id", release.getId());
            response.put("version", release.getDossierVersion());
            response.put("releasedAt", release.getReleasedAt().toString());
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    /** EDU-109: hồ sơ Nháp/Trả lại vẫn sửa được khi quá hạn gửi. */
    private static boolean memberEditable(EduClassDoc doc, EduClassDoc root, List<EduClassDoc> docs) {
        if (EduClassDoc.BRANCH.equals(doc.getKind())) return branchCalendarEditable(docs);
        return root == doc || root.getStatus().editable();
    }

    // EDU-111: lịch lớp độc lập với bản đã ban hành. Khi lưu, requireBranchesEditable
    // kiểm riêng từng học kỳ và hồ sơ ngày có nhánh thay đổi.
    private static boolean branchCalendarEditable(List<EduClassDoc> docs) {
        boolean hasSemester = false;
        for (EduClassDoc doc : docs) {
            if (!EduClassDoc.SEMESTER.equals(doc.getKind())) continue;
            hasSemester = true;
            if (doc.getStatus() != EduClassDocStatus.REVIEW) return true;
        }
        return !hasSemester;
    }

    // ===== Spec 003: kế hoạch giáo dục chủ đề / kế hoạch giáo dục ngày =====

    private record RootInfo(
            EduDeadline.Info deadline,
            List<Long> themeIds,
            boolean everReleased,
            LocalDate opened,
            LocalDate extensionBefore) {}

    private static String dossierKey(Long classId, Long themeId) {
        return "ds_" + classId + "_" + themeId;
    }

    private static String semesterKey(Long classId, Long planId, int no) {
        return "sp_" + classId + "_" + planId + "_" + no;
    }

    private SchoolYearDetailResponse yearOf(ClassroomInfoResponse cls) {
        return cls == null || cls.schoolYearId() == null
                ? null
                : schoolYearService.findSchoolYearDetail(cls.schoolYearId()).orElse(null);
    }

    private LocalDate openedOn(Long classId) {
        return classroomService.findOpenedDates(List.of(classId)).get(classId);
    }

    private List<EduClassDoc> planDocsOf(EduClassDoc doc, ClassListContext context) {
        return context.docsByKey().values().stream()
                .filter(d -> d.getClassroomId().equals(doc.getClassroomId())
                        && d.getYearPlanId().equals(doc.getYearPlanId()))
                .toList();
    }

    /** Ngày bắt đầu chủ đề của lớp: lịch lớp (bản soạn) nếu có, không thì ngày của kế hoạch tổ. */
    private LocalDate themeStart(Long themeId, List<EduClassDoc> docs) {
        return themeDate(themeId, docs, "startDate", EduTheme::getStartDate);
    }

    private LocalDate themeDate(
            Long themeId, List<EduClassDoc> docs, String field, Function<EduTheme, LocalDate> sourceDate) {
        // Chủ đề lớn của lớp chỉ đọc, bằng ngày của kế hoạch tổ
        return themeRepository.findById(themeId).map(sourceDate).orElse(null);
    }

    private static final String THEME_CACHE = "classDocService:themesByPlan";

    @SuppressWarnings("unchecked")
    private List<EduTheme> themesOfPlan(Long planId) {
        var cache = TransactionSynchronizationManager.isSynchronizationActive()
                ? (Map<Long, List<EduTheme>>) TransactionSynchronizationManager.getResource(THEME_CACHE)
                : null;
        return cache == null
                ? themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(planId)
                : cache.computeIfAbsent(planId, themeRepository::findAllByYearPlanIdOrderBySortOrderAsc);
    }

    private List<Long> semesterThemes(Long planId, int no, List<EduClassDoc> docs, SchoolYearDetailResponse year) {
        return themesOfPlan(planId).stream()
                .map(EduTheme::getId)
                .filter(id -> EduSemesters.of(year, themeStart(id, docs))
                        .filter(n -> n == no)
                        .isPresent())
                .toList();
    }

    /**
     * Spec 004 (cố định): giáo án ngày ⇒ kế hoạch giáo dục ngày; kế hoạch chủ đề/tuần ⇒ kế hoạch giáo dục chủ đề của chủ đề.
     * Năm chưa cấu hình học kỳ thì kế hoạch chủ đề/tuần chưa có gói để gửi duyệt.
     */
    String containerKey(
            String kind,
            Long classId,
            Long planId,
            Long themeId,
            List<EduClassDoc> docs,
            SchoolYearDetailResponse year) {
        if (themeId == null || EduClassDoc.isRoot(kind) || EduClassDoc.BRANCH.equals(kind)) return null;
        // EDU-98 (09/12/2026): KH chủ đề/tuần chỉ thuộc gói học kỳ; năm chưa cấu hình học kỳ ⇒ không có gói
        if (!EduClassDoc.DAY.equals(kind))
            return EduSemesters.of(year, themeStart(themeId, docs))
                    .map(no -> semesterKey(classId, planId, no))
                    .orElse(null);
        return dossierKey(classId, themeId);
    }

    private String containerKey(EduClassDoc doc, List<EduClassDoc> docs, SchoolYearDetailResponse year) {
        return containerKey(doc.getKind(), doc.getClassroomId(), doc.getYearPlanId(), doc.getThemeId(), docs, year);
    }

    private String policyTypeOf(EduClassDoc doc, List<EduClassDoc> docs, SchoolYearDetailResponse year) {
        String key = containerKey(doc, docs, year);
        return EduClassDoc.policyType(key != null && key.startsWith("sp_") ? EduClassDoc.SEMESTER : doc.getKind());
    }

    // ponytail: quét danh sách tài liệu của lớp cho mỗi gốc (~vài chục dòng/lớp); gom theo themeId nếu lớp lớn
    private List<EduClassDoc> membersOf(EduClassDoc root, List<EduClassDoc> docs, SchoolYearDetailResponse year) {
        return docs.stream()
                .filter(d -> root.getDocKey().equals(containerKey(d, docs, year)))
                .toList();
    }

    private boolean semesterInReview(Long classId, Long planId) {
        return semesterInReview(classDocRepository.findAllByClassroomIdAndYearPlanId(classId, planId));
    }

    private static boolean semesterInReview(List<EduClassDoc> docs) {
        return docs.stream()
                .anyMatch(d -> EduClassDoc.SEMESTER.equals(d.getKind()) && d.getStatus() == EduClassDocStatus.REVIEW);
    }

    private List<EduClassDocRelease> releasesOfRoot(EduClassDoc root) {
        return root.getId() == null ? List.of() : releasesOf(root.getId());
    }

    private static final String RELEASE_CACHE = "classDocService:releases";

    /** Bản ban hành của một hồ sơ; danh sách nạp trước cho cả trang (preloadReleases) để không truy vấn mỗi hồ sơ. */
    @SuppressWarnings("unchecked")
    private List<EduClassDocRelease> releasesOf(Long rootId) {
        var cache = TransactionSynchronizationManager.isSynchronizationActive()
                ? (Map<Long, List<EduClassDocRelease>>) TransactionSynchronizationManager.getResource(RELEASE_CACHE)
                : null;
        if (cache != null && cache.containsKey(rootId)) return cache.get(rootId);
        return releaseRepository.findAllByClassDocIdInOrderByReleasedAtAscIdAsc(List.of(rootId));
    }

    /** Nạp một lần bản ban hành của mọi gói học kỳ / hồ sơ chủ đề trong trang; hết giao dịch thì bỏ. */
    private void preloadReleases(List<EduClassDoc> docs) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        List<Long> roots = docs.stream()
                .filter(d -> EduClassDoc.isRoot(d.getKind()))
                .map(EduClassDoc::getId)
                .toList();
        if (roots.isEmpty()) return;
        Map<Long, List<EduClassDocRelease>> byRoot = new HashMap<>();
        roots.forEach(id -> byRoot.put(id, new ArrayList<>()));
        releaseRepository
                .findAllByClassDocIdInOrderByReleasedAtAscIdAsc(roots)
                .forEach(r -> byRoot.get(r.getClassDocId()).add(r));
        TransactionSynchronizationManager.unbindResourceIfPossible(RELEASE_CACHE);
        TransactionSynchronizationManager.bindResource(RELEASE_CACHE, byRoot);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                TransactionSynchronizationManager.unbindResourceIfPossible(RELEASE_CACHE);
            }
        });
    }

    /** Kế hoạch giáo dục chủ đề chứa chủ đề: đã từng ban hành? Năm chưa cấu hình học kỳ thì không có gói để chờ. */
    private boolean semesterReleased(
            Long classId,
            Long planId,
            Long themeId,
            List<EduClassDoc> docs,
            SchoolYearDetailResponse year,
            boolean whenNoSemester) {
        var no = EduSemesters.of(year, themeStart(themeId, docs));
        if (no.isEmpty()) return whenNoSemester;
        String key = semesterKey(classId, planId, no.get());
        return docs.stream()
                .filter(d -> key.equals(d.getDocKey()))
                .findFirst()
                .map(sp -> !releasesOfRoot(sp).isEmpty())
                .orElse(false);
    }

    private void requireReleasedSemesterForDay(
            Long classId,
            Long planId,
            Long themeId,
            List<EduClassDoc> docs,
            SchoolYearDetailResponse year,
            boolean hasDossier) {
        int semester = EduSemesters.of(year, themeStart(themeId, docs))
                .orElseThrow(() -> GlobalException.of(ApiCode.THEME_SEMESTER_UNKNOWN));
        if (!hasDossier || !semesterReleased(classId, planId, themeId, docs, year, false))
            throw GlobalException.of(ApiCode.DAY_PLAN_SEMESTER_NOT_RELEASED, semester);
    }

    /** EDU-118: lý do chưa soạn được giáo án ngày mới của chủ đề (null = soạn được). */
    private String dayComposeBlocked(
            Long classId, Long planId, Long themeId, List<EduClassDoc> docs, SchoolYearDetailResponse year) {
        if (EduSemesters.of(year, themeStart(themeId, docs)).isEmpty()) return "SEMESTER_UNKNOWN";
        return semesterReleased(classId, planId, themeId, docs, year, false) ? null : "SEMESTER_NOT_RELEASED";
    }

    private static EduReviewDeadline.Info reviewDeadlineOf(RootInfo info) {
        return EduReviewDeadline.of(info.deadline());
    }

    /** EDU-109 (9): dùng cho reconcile (EduWorkflowServiceImpl) — cùng phép tính Quá hạn với màn hình. */
    /**
     * Hồ sơ đang khóa duyệt vì quá hạn, tính cho cả lô (tính lại người duyệt khi đổi cấu hình): nạp lớp, hồ sơ cùng
     * kế hoạch, bản ban hành và chủ đề một lần thay vì mỗi hồ sơ.
     */
    Set<Long> reviewDeadlineLockedIds(List<EduClassDoc> docs, Map<Long, ClassroomInfoResponse> classes) {
        List<EduClassDoc> roots =
                docs.stream().filter(d -> EduClassDoc.isRoot(d.getKind())).toList();
        if (roots.isEmpty()) return Set.of();
        preloadReleases(roots);
        // Hạn duyệt chỉ cần hồ sơ thật (không nạp lịch nhánh)
        Map<String, List<EduClassDoc>> byPlan = classDocRepository
                .findDocsByClassroomsAndPlans(
                        roots.stream().map(EduClassDoc::getClassroomId).collect(Collectors.toSet()),
                        roots.stream().map(EduClassDoc::getYearPlanId).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.groupingBy(d -> d.getClassroomId() + ":" + d.getYearPlanId()));
        Map<Long, Optional<SchoolYearDetailResponse>> years = new HashMap<>();
        boolean bound = TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.getResource(THEME_CACHE) == null;
        if (bound) TransactionSynchronizationManager.bindResource(THEME_CACHE, new HashMap<Long, List<EduTheme>>());
        try {
            LocalDate today = LocalDate.now(clock);
            Set<Long> locked = new HashSet<>();
            for (EduClassDoc root : roots) {
                ClassroomInfoResponse cls = classes.get(root.getClassroomId());
                if (cls == null)
                    cls = classroomService
                            .findClassroomInfo(root.getClassroomId())
                            .orElse(null);
                if (cls == null) continue;
                SchoolYearDetailResponse year = cls.schoolYearId() == null
                        ? null
                        : years.computeIfAbsent(cls.schoolYearId(), schoolYearService::findSchoolYearDetail)
                                .orElse(null);
                RootInfo info = rootInfo(
                        root,
                        byPlan.getOrDefault(root.getClassroomId() + ":" + root.getYearPlanId(), List.of()),
                        year,
                        null,
                        today);
                if (reviewDeadlineOf(info).locked()) locked.add(root.getId());
            }
            return locked;
        } finally {
            if (bound) TransactionSynchronizationManager.unbindResourceIfPossible(THEME_CACHE);
        }
    }

    boolean reviewDeadlineLocked(EduClassDoc root) {
        // Hồ sơ cũ không phải gốc (vd. chủ đề nhánh) không có hạn duyệt riêng, không có chủ đề ⇒ không khóa
        if (!EduClassDoc.isRoot(root.getKind())) return false;
        var cls = classroomService.findClassroomInfo(root.getClassroomId());
        if (cls.isEmpty()) return false;
        RootInfo info = rootInfo(
                root,
                classDocRepository.findAllByClassroomIdAndYearPlanId(root.getClassroomId(), root.getYearPlanId()),
                yearOf(cls.get()),
                null,
                LocalDate.now(clock));
        return reviewDeadlineOf(info).locked();
    }

    private void requireExtendable(EduClassDoc root, RootInfo info) {
        if (root.getStatus() == EduClassDocStatus.APPROVED)
            throw GlobalException.of(ApiCode.INVALID_VALUE, "tài liệu đã ban hành không mở khóa");
        if (!info.deadline().canExtend(root.getStatus(), !isSuperseded(root.getYearPlanId())))
            throw GlobalException.of(ApiCode.INVALID_VALUE, "chỉ mở hạn khi đã quá hạn");
    }

    private String reviewDeadlineReasonOf(EduClassDoc root) {
        JsonNode latest = null;
        for (JsonNode event : readArray(root.getHistory())) {
            String action = event.path("action").asString("");
            if (ACTION_EXTEND.equals(action) || ACTION_REOPEN_REVIEW_DEADLINE.equals(action)) latest = event;
        }
        return latest == null ? null : latest.path("note").asText(null);
    }

    private ObjectNode reopenReviewDeadline(
            CurrentUser user,
            EduClassDoc root,
            RootInfo info,
            List<EduClassDoc> members,
            String note,
            LocalDate deadline,
            LocalDate today,
            Instant at) {
        if (!accessPolicy.isPrincipal(user)) throw GlobalException.of(ApiCode.EDU_CONFIG_FORBIDDEN);
        if (note.isBlank()) throw GlobalException.of(ApiCode.INVALID_VALUE, "lý do hoặc hạn mở lại");
        EduDeadline.requireExtensionDate(deadline, today, info.extensionBefore());
        // EDU-109 (9): giữ action cũ cho tương thích; cùng điều kiện và cùng tác dụng (lùi hạn chung) với extend
        requireExtendable(root, info);
        for (EduClassDoc member : members) {
            ArrayNode history = readArray(member.getHistory());
            ObjectNode event = history.addObject();
            event.put("action", ACTION_REOPEN_REVIEW_DEADLINE);
            event.put("deadline", deadline.toString());
            event.put("note", note);
            event.put("by", user.fullName());
            event.put("actorId", user.userId());
            event.put("at", at.toString());
            event.put("round", member.getReviewRound());
            member.updateWorkflowState(
                    member.getStatus(),
                    member.getReviewRound(),
                    member.getApprovals(),
                    history.toString(),
                    member.getAppliedPolicyRevision(),
                    member.getCompletionPolicy(),
                    member.getPrintSnapshot(),
                    member.getCompletedAt(),
                    user.userId());
        }
        classDocRepository.saveAllAndFlush(members);
        return toNode(user, root);
    }

    private LocalDate latestExtension(EduClassDoc root) {
        LocalDate extended = null;
        for (JsonNode e : readArray(root.getHistory())) {
            // EDU-109 (9): một hạn hiệu lực = lần HT mở gần nhất, mở hạn gửi (extend) hay mở hạn duyệt
            String action = e.path("action").asString("");
            if ((ACTION_EXTEND.equals(action) || ACTION_REOPEN_REVIEW_DEADLINE.equals(action))
                    && !e.path("deadline").asString("").isBlank())
                extended = LocalDate.parse(e.path("deadline").asString(""));
        }
        return extended;
    }

    // EDU-79/111: chỉ hạn mở của hồ sơ ngày cùng chủ đề cho phép sửa sau ngày bắt đầu.
    private boolean hasOpenExtension(EduClassDoc dossier, LocalDate today) {
        if (dossier == null
                || !EduClassDoc.DOSSIER.equals(dossier.getKind())
                || !dossier.getStatus().editable()) return false;
        LocalDate extended = latestExtension(dossier);
        return extended != null && today.isBefore(extended);
    }

    private static EduClassDoc dossierForTheme(List<EduClassDoc> docs, Long themeId) {
        return docs.stream()
                .filter(d -> EduClassDoc.DOSSIER.equals(d.getKind()) && themeId.equals(d.getThemeId()))
                .findFirst()
                .orElse(null);
    }

    private RootInfo rootInfo(
            EduClassDoc root,
            List<EduClassDoc> docs,
            SchoolYearDetailResponse year,
            LocalDate opened,
            LocalDate today) {
        var releases = releasesOfRoot(root);
        boolean semester = EduClassDoc.SEMESTER.equals(root.getKind());
        LocalDate deadline =
                semester ? EduSemesters.start(year, root.getSemesterNo()) : themeStart(root.getThemeId(), docs);
        LocalDate extensionBefore = semester
                ? EduSemesters.end(year, root.getSemesterNo())
                : themeDate(root.getThemeId(), docs, "endDate", EduTheme::getEndDate);
        if (!deadlineEnabled) deadline = null;
        List<Long> themeIds = semester
                ? semesterThemes(root.getYearPlanId(), root.getSemesterNo(), docs, year)
                : List.of(root.getThemeId());
        LocalDate extended = latestExtension(root);
        LocalDate firstRelease = releases.isEmpty()
                ? null
                : LocalDate.ofInstant(releases.getFirst().getReleasedAt(), SCHOOL_ZONE);
        return new RootInfo(
                EduDeadline.of(deadline, extended, today, root.getStatus() == EduClassDocStatus.APPROVED, firstRelease),
                themeIds,
                !releases.isEmpty(),
                opened,
                extensionBefore);
    }

    /** Tên nhánh các tuần thuộc học kỳ của gói (chụp vào bản ban hành, FR-015). */
    /** EDU-111 (8): gói học kỳ đã duyệt giữ tên nhánh, lịch như lúc ban hành; sửa nhánh sau đó không đổi gói. */
    private void applyReleasedBranches(EduClassDoc doc, ObjectNode node) {
        var releases = releasesOf(doc.getId());
        if (releases.isEmpty()) return;
        for (JsonNode m : readObject(releases.getLast().getPrintSnapshot()).path("members")) {
            if (!EduClassDoc.BRANCH.equals(m.path("kind").asString(""))) continue;
            node.set("branchNames", m.path("names"));
            if (m.path("content").isObject()) node.set("effectiveCalendar", m.path("content"));
            else node.remove("effectiveCalendar");
        }
    }

    private ObjectNode semesterBranchNames(EduClassDoc root, List<EduClassDoc> docs, SchoolYearDetailResponse year) {
        if (!EduClassDoc.SEMESTER.equals(root.getKind())) return null;
        ObjectNode names = objectMapper.createObjectNode();
        LocalDate from = EduSemesters.start(year, root.getSemesterNo());
        LocalDate to = EduSemesters.end(year, root.getSemesterNo());
        if (from == null) return names;
        branchNames(root.getYearPlanId(), docs).properties().forEach(e -> {
            try {
                LocalDate week = LocalDate.parse(e.getKey());
                if (!week.isBefore(from) && !week.isAfter(to)) names.set(e.getKey(), e.getValue());
            } catch (DateTimeParseException ignored) {
                // khóa không phải ngày tuần: bỏ qua
            }
        });
        return names;
    }

    /**
     * EDU-14 (Tiền 30/11/2026): lớp chưa lưu lịch chủ đề nhánh riêng dùng tên nhánh của kế hoạch tổ đã ban hành (mẫu có ngày,
     * phủ trọn tuần học); đã lưu thì chỉ theo lịch của lớp, kể cả tuần GV đã bỏ tên.
     */
    private JsonNode branchNames(Long planId, List<EduClassDoc> docs) {
        var saved = docs.stream()
                .filter(d -> EduClassDoc.BRANCH.equals(d.getKind()))
                .findFirst();
        if (saved.isPresent()) return branchStore.contentOf(saved.get()).path("names");
        ObjectNode names = objectMapper.createObjectNode();
        var templates = templateRepository.findAllByYearPlanIdOrderBySortOrderAsc(planId).stream()
                .filter(t -> t.getStartDate() != null
                        && t.getEndDate() != null
                        && t.getName() != null
                        && !t.getName().isBlank())
                .toList();
        for (TeachingWeek w : teachingWeeks(planId))
            templates.stream()
                    .filter(t -> t.getThemeId().equals(w.themeId())
                            && !w.start().isBefore(t.getStartDate())
                            && !w.start().plusDays(4).isAfter(t.getEndDate()))
                    .findFirst()
                    .ifPresent(t -> names.put(w.start().toString(), t.getName()));
        return names;
    }

    private ObjectNode semesterCalendar(EduClassDoc root, List<EduClassDoc> docs, SchoolYearDetailResponse year) {
        if (!EduClassDoc.SEMESTER.equals(root.getKind())) return null;
        LocalDate from = EduSemesters.start(year, root.getSemesterNo());
        LocalDate to = EduSemesters.end(year, root.getSemesterNo());
        if (from == null || to == null) return null;
        return docs.stream()
                .filter(d -> EduClassDoc.BRANCH.equals(d.getKind()))
                .findFirst()
                .map(branchStore::rawContent)
                .map(calendar -> {
                    ObjectNode scoped = objectMapper.createObjectNode().put("schemaVersion", 2);
                    for (String field : List.of("themeSchedules", "branches")) {
                        ArrayNode entries = scoped.putArray(field);
                        for (JsonNode entry : calendar.path(field)) {
                            String start = entry.path("startDate").asString("");
                            String end = entry.path("endDate").asString("");
                            if (!start.isBlank()
                                    && !end.isBlank()
                                    && start.compareTo(to.toString()) <= 0
                                    && end.compareTo(from.toString()) >= 0) {
                                entries.add(entry);
                            }
                        }
                    }
                    return scoped;
                })
                .orElse(null);
    }

    /**
     * EDU-98 (Tiền 09/12/2026): gói học kỳ ban hành ⇒ tạo hồ sơ chủ đề cho mỗi kế hoạch chủ đề trong gói chưa có hồ sơ.
     * Người tạo là GV phụ trách chính hiện hành, lớp chưa có thì người soạn cuối của kế hoạch chủ đề.
     */
    void createDossiersOfRelease(List<EduClassDoc> members, List<EduClassDoc> planDocs, LocalDate today) {
        Set<String> keys = planDocs.stream().map(EduClassDoc::getDocKey).collect(Collectors.toSet());
        List<EduClassDoc> themes = members.stream()
                .filter(d -> EduClassDoc.THEME.equals(d.getKind())
                        && !keys.contains(dossierKey(d.getClassroomId(), d.getThemeId())))
                .toList();
        if (themes.isEmpty()) return;
        Map<Long, Long> homerooms = staffAssignmentService.findHomeroomTeacherIds(
                themes.stream().map(EduClassDoc::getClassroomId).distinct().toList(), today);
        classDocRepository.saveAllAndFlush(themes.stream()
                .map(t -> EduClassDoc.create(
                        dossierKey(t.getClassroomId(), t.getThemeId()),
                        EduClassDoc.DOSSIER,
                        t.getClassroomId(),
                        t.getYearPlanId(),
                        t.getThemeId(),
                        null,
                        homerooms.getOrDefault(t.getClassroomId(), t.lastAuthorOrCreator())))
                .toList());
    }

    /** Tạo gói học kỳ còn thiếu khi năm đã cấu hình học kỳ; hồ sơ chủ đề tạo khi gói học kỳ ban hành (EDU-98, 09/12/2026). */
    private void ensureRoots(
            Long classId, Long planId, SchoolYearDetailResponse year, Long userId, List<EduClassDoc> planDocs) {
        // Saving a branch, theme, week or day does not add or remove semester roots.
        Set<String> keys = planDocs.stream().map(EduClassDoc::getDocKey).collect(Collectors.toSet());
        List<EduClassDoc> created = new ArrayList<>();
        if (EduSemesters.configured(year))
            for (int no = 1; no <= 2; no++)
                if (!keys.contains(semesterKey(classId, planId, no)))
                    created.add(EduClassDoc.createSemester(classId, planId, no, userId));
        if (!created.isEmpty()) classDocRepository.saveAllAndFlush(created);
    }

    // EDU-116: lịch sử theo id sự kiện. Giờ giả lập có thể lùi sau khi ban hành.
    static JsonNode openRevision(JsonNode history) {
        boolean returnedRound = false;
        for (int i = history.size() - 1; i >= 0; i--) {
            JsonNode event = history.get(i);
            switch (event.path("action").asString("")) {
                case EVENT_REVISE -> {
                    return event;
                }
                case ACTION_DISCARD_REVISION, ACTION_PUBLISH, "COMPLETED_BY_POLICY" -> {
                    return null;
                }
                // Duyệt một bước rồi bị trả lại trong cùng lượt chưa phải là ban hành.
                case ACTION_REJECT -> returnedRound = true;
                case ACTION_SUBMIT -> returnedRound = false;
                case ACTION_APPROVE -> {
                    if (!returnedRound) return null;
                }
                default -> {}
            }
        }
        return null;
    }

    // EDU-116: chỉ người tạo phiên bản điều chỉnh, khi gói/hồ sơ đang Nháp hoặc bị trả lại
    private boolean canDiscardRevision(CurrentUser user, EduClassDoc root) {
        if (!EduClassDoc.isRoot(root.getKind())
                || !root.getStatus().editable()
                || root.getHistory() == null
                || !root.getHistory().contains(EVENT_REVISE)) return false;
        JsonNode revision = openRevision(readArray(root.getHistory()));
        return revision != null
                && revision.path("actorId").asLong(-1) == user.userId()
                && !releasesOfRoot(root).isEmpty();
    }

    /**
     * EDU-116: bỏ phiên bản điều chỉnh: trả nội dung tài liệu về bản chụp ban hành gần nhất và trạng thái Đã ban hành; tài
     * liệu lập mới trong lúc điều chỉnh bị xóa.
     */
    private void discardRevision(CurrentUser user, EduClassDoc root, List<EduClassDoc> all, Instant at) {
        if (!canDiscardRevision(user, root)) throw GlobalException.of(ApiCode.FORBIDDEN);
        EduClassDocRelease release = releasesOfRoot(root).stream()
                .max(Comparator.comparing(EduClassDocRelease::getDossierVersion))
                .orElseThrow();
        Map<String, JsonNode> published = new HashMap<>();
        Map<String, JsonNode> releasedMembers = new HashMap<>();
        for (JsonNode m : readObject(release.getPrintSnapshot()).path("members")) {
            if (m.path("content").isObject()) published.put(m.path("docKey").asString(""), m.path("content"));
            releasedMembers.put(m.path("docKey").asString(""), m);
        }
        List<EduClassDoc> restored = new ArrayList<>();
        List<EduClassDoc> removed = new ArrayList<>();
        for (EduClassDoc member : all) {
            boolean isRoot = member.getId().equals(root.getId());
            JsonNode content = published.get(member.getDocKey());
            ArrayNode history = readArray(member.getHistory());
            JsonNode revision = openRevision(history);
            if (!isRoot && content == null && revision == null) {
                if (member.getCreatedAt() != null && member.getCreatedAt().isAfter(release.getReleasedAt()))
                    removed.add(member);
                continue;
            }
            if (content != null) member.changeContent(content.toString(), user.userId());
            ObjectNode event = history.addObject();
            event.put("action", ACTION_DISCARD_REVISION);
            event.put("actorId", user.userId());
            event.put("by", user.fullName());
            event.put("at", at.toString());
            event.put("round", member.getReviewRound());
            JsonNode releasedMember = releasedMembers.get(member.getDocKey());
            JsonNode approvals = releasedMember == null ? null : releasedMember.get("approvals");
            JsonNode snapshot = releasedMember == null ? null : releasedMember.get("printSnapshot");
            member.updateWorkflowState(
                    EduClassDocStatus.APPROVED,
                    revision == null
                            ? member.getReviewRound()
                            : revision.path("round").asInt(member.getReviewRound()),
                    approvals == null ? "[]" : approvals.toString(),
                    history.toString(),
                    member.getAppliedPolicyRevision(),
                    null,
                    snapshot == null ? null : snapshot.toString(),
                    release.getReleasedAt(),
                    user.userId());
            member.touchDossier(at);
            restored.add(member);
        }
        if (!removed.isEmpty()) classDocRepository.deleteAll(removed);
        classDocRepository.saveAllAndFlush(restored);
    }

    /** EDU-64 + FR-002c: sửa phần tương lai của gói/hồ sơ đã ban hành ⇒ gốc và thành viên về Nháp, giữ bản ban hành. */
    // actOnClassDoc has locked the root and its members in ID order and checked APPROVED.
    private void reopenRoot(List<EduClassDoc> all, CurrentUser user) {
        for (EduClassDoc member : all) {
            if (member.getStatus() != EduClassDocStatus.APPROVED) continue;
            ArrayNode history = readArray(member.getHistory());
            ObjectNode event = history.addObject();
            event.put("action", EVENT_REVISE);
            event.put("actorId", user.userId());
            event.put("by", user.fullName());
            event.put("at", clock.instant().toString());
            event.put("round", member.getReviewRound());
            member.updateWorkflowState(
                    EduClassDocStatus.DRAFT,
                    member.getReviewRound(),
                    "[]",
                    objectMapper.writeValueAsString(history),
                    member.getAppliedPolicyRevision(),
                    null,
                    null,
                    null,
                    user.userId());
            member.touchDossier(clock.instant());
        }
        classDocRepository.saveAllAndFlush(all);
    }

    private static LocalDate parseWeek(String key) {
        try {
            return LocalDate.parse(key);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** EDU-76/109: hạn hiệu lực khóa gửi/duyệt và tạo phiên bản từ bản đã ban hành. */
    private static boolean timeLocked(EduClassDoc root, RootInfo info, LocalDate today) {
        if (EduDeadline.OVERDUE.equals(info.deadline().state())) return true;
        LocalDate effective = info.deadline().effective();
        if (effective == null) return false;
        return root.getStatus() == EduClassDocStatus.APPROVED && !today.isBefore(effective);
    }

    /**
     * EDU-100: lịch nhánh của lớp sửa theo kế hoạch giáo dục chủ đề (học kỳ) và kế hoạch giáo dục ngày (chủ đề).
     * Trả các tuần của nhánh bị xóa để xóa kế hoạch tuần, giáo án ngày soạn cho nhánh đó.
     */
    private Set<LocalDate> requireBranchesEditable(
            ObjectNode previous,
            ObjectNode next,
            Set<String> rootKeys,
            List<EduClassDoc> docs,
            SchoolYearDetailResponse year,
            Long classId,
            Long planId,
            LocalDate today) {
        Map<String, JsonNode> before = branchesByKey(previous);
        Map<String, JsonNode> after = branchesByKey(next);
        Set<Long> touched = new HashSet<>();
        Set<String> keys = new HashSet<>(before.keySet());
        keys.addAll(after.keySet());
        for (String key : keys) {
            JsonNode b = before.get(key);
            JsonNode a = after.get(key);
            if (sameBranch(b, a)) continue;
            // EDU-111: xét ngày đã lưu, không dùng ngày mới do trình duyệt gửi.
            if (b != null) {
                LocalDate start = parseWeek(b.path("startDate").asString(""));
                if (start != null && !today.isBefore(start)) {
                    if (a == null)
                        throw GlobalException.of(
                                ApiCode.EDUCATION_CALENDAR_INVALID, "chủ đề nhánh đã bắt đầu, không thể xóa");
                    EduClassDoc dossier =
                            dossierForTheme(docs, b.path("themeId").asLong());
                    if (!hasOpenExtension(dossier, today)) {
                        for (String field : List.of("name", "startDate", "endDate")) {
                            if (!b.path(field).asString("").equals(a.path(field).asString("")))
                                throw GlobalException.of(
                                        ApiCode.EDUCATION_CALENDAR_INVALID,
                                        "chủ đề nhánh đã bắt đầu, không thể sửa tên hoặc ngày");
                        }
                    }
                }
            }
            if (b != null) touched.add(b.path("themeId").asLong());
            if (a != null) touched.add(a.path("themeId").asLong());
        }
        for (Long themeId : touched) {
            EduClassDoc dossier = dossierForTheme(docs, themeId);
            // EDU-111 (1): hồ sơ chủ đề đã gửi hoặc đã duyệt ⇒ nhánh của chủ đề khóa hoàn toàn; phiên bản điều chỉnh
            // (về Nháp) sửa như Nháp
            if (dossier != null
                    && (dossier.getStatus() == EduClassDocStatus.APPROVED
                            || dossier.getStatus() == EduClassDocStatus.REVIEW))
                throw GlobalException.of(
                        ApiCode.EDUCATION_CALENDAR_INVALID,
                        "kế hoạch giáo dục ngày của chủ đề đã gửi hoặc đã duyệt, nhánh của chủ đề này không sửa được");
            Optional<Integer> no = EduSemesters.of(year, themeStart(themeId, docs));
            if (no.isEmpty()) {
                if (semesterInReview(docs)) throw GlobalException.of(ApiCode.CLASS_DOC_LOCKED);
                continue;
            }
            String key = semesterKey(classId, planId, no.get());
            rootKeys.add(key);
        }
        for (String key : rootKeys) {
            EduClassDoc root = docs.stream()
                    .filter(d -> key.equals(d.getDocKey()))
                    .findFirst()
                    .orElse(null);
            if (root == null) continue;
            // EDU-111 (6): gói học kỳ đang chờ duyệt ⇒ khóa mọi nhánh của học kỳ
            if (root.getStatus() == EduClassDocStatus.REVIEW) throw GlobalException.of(ApiCode.CLASS_DOC_LOCKED);
        }
        Set<LocalDate> dropped = new HashSet<>();
        // (3) kế hoạch tuần, giáo án soạn cho nhánh bị xóa thì xóa theo, kể cả khi nhánh khác kéo dài phủ lại tuần đó
        before.forEach((key, branch) -> {
            if (!after.containsKey(key)) dropped.addAll(branchWeeks(branch));
        });
        return dropped;
    }

    /**
     * Cùng một nhánh: so theo giá trị từng trường. Lịch nhánh dựng từ bảng nhánh (V269) ghi số kiểu long, JSON gửi lên đọc
     * thành int, mà Jackson coi 829L ≠ 829 ⇒ so thẳng ObjectNode báo sửa oan và khóa nhầm nhánh của chủ đề đã duyệt.
     */
    static boolean sameBranch(JsonNode before, JsonNode after) {
        if (before == null || after == null) return before == after;
        for (String field : List.of("themeId", "sourceTemplateId", "name", "startDate", "endDate", "note"))
            if (!before.path(field).asString("").equals(after.path(field).asString(""))) return false;
        return true;
    }

    private static Map<String, JsonNode> branchesByKey(ObjectNode content) {
        Map<String, JsonNode> byKey = new LinkedHashMap<>();
        content.path("branches").forEach(b -> byKey.put(b.path("key").asString(""), b));
        return byKey;
    }

    private static Set<LocalDate> branchWeeks(JsonNode branch) {
        LocalDate start = parseWeek(branch.path("startDate").asString(""));
        LocalDate end = parseWeek(branch.path("endDate").asString(""));
        Set<LocalDate> weeks = new HashSet<>();
        if (start == null || end == null) return weeks;
        for (LocalDate d = start.with(java.time.DayOfWeek.MONDAY); !d.isAfter(end); d = d.plusWeeks(1)) weeks.add(d);
        return weeks;
    }

    /**
     * EDU-111 (3): xóa nhánh ⇒ xóa kế hoạch tuần, giáo án ngày đang soạn (Nháp) của các tuần không còn nhánh; bản đã
     * ban hành giữ nguyên (EDU-102), tuần không còn nhánh nên không hiện ở trang soạn.
     */
    private void deleteDraftWeekDocs(Set<LocalDate> weeks, List<EduClassDoc> docs) {
        if (weeks.isEmpty()) return;
        List<EduClassDoc> drop = docs.stream()
                .filter(d -> (EduClassDoc.WEEK.equals(d.getKind()) || EduClassDoc.DAY.equals(d.getKind()))
                        && weeks.contains(d.getWeekStart())
                        && d.getStatus() == EduClassDocStatus.DRAFT)
                .toList();
        if (drop.isEmpty()) return;
        if (classDocRepository.hasActivityResults(
                drop.stream().map(EduClassDoc::getId).toList()))
            throw GlobalException.of(
                    ApiCode.EDUCATION_CALENDAR_INVALID,
                    "tuần của nhánh đã ghi kết quả hoạt động, không xóa nhánh được");
        classDocRepository.deleteAll(drop);
    }

    // EDU-78: đổi tên thẻ thì bản tuần còn sửa được lấy tên mới; bản đã ban hành và tuần đã qua giữ nguyên
    private void renameWeekCards(
            List<EduClassDoc> planDocs, Long themeId, JsonNode before, JsonNode after, LocalDate today, Long userId) {
        for (EduClassDoc week : planDocs) {
            if (!EduClassDoc.WEEK.equals(week.getKind())
                    || !themeId.equals(week.getThemeId())
                    || !week.getStatus().editable()
                    || week.getWeekStart().plusDays(4).isBefore(today)) continue;
            ObjectNode content = readObject(week.getContent());
            if (EduActivityCards.renameInWeek(content, before.path("activities"), after.path("activities")))
                week.changeContent(objectMapper.writeValueAsString(content), userId);
        }
    }

    /** EDU-76/109: hạn gửi không khóa lưu Nháp; bản đã ban hành phải tạo phiên bản trước khi sửa. */
    private static void requireRootEditable(EduClassDoc root) {
        if (root != null && !root.getStatus().editable()) throw GlobalException.of(ApiCode.CLASS_DOC_LOCKED);
    }

    // Spec 005 FR-017a: chỉ bảng Thứ 2–6, MT và bảng góc quyết định giáo án ngày; đổi mục đích/chuẩn bị tuần thì không
    private static final List<String> WEEK_SCHEDULE_KEYS = List.of("grid", "picks", "unlinked", "corners");

    private ObjectNode scheduleOf(JsonNode content) {
        ObjectNode out = objectMapper.createObjectNode();
        if (content == null) return out;
        for (String key : WEEK_SCHEDULE_KEYS) if (content.has(key)) out.set(key, content.get(key));
        return out;
    }

    /**
     * Spec 004 Q7 + spec 005 FR-017a: phiên bản mới của kế hoạch giáo dục chủ đề đổi bảng tuần/MT/bảng góc ⇒ giáo án ngày đã duyệt của đúng tuần đó và hồ sơ chủ
     * đề chứa nó về Nháp để soạn/gửi lại; tuần không đổi giữ nguyên. Báo GV phụ trách chính.
     */
    private void resetDaysOfChangedWeeks(
            EduClassDocRelease previous,
            List<EduClassDoc> members,
            List<EduClassDoc> docs,
            ClassroomInfoResponse cls,
            CurrentUser user,
            Instant at,
            LocalDate today) {
        Map<String, JsonNode> before = new HashMap<>();
        for (JsonNode m : readObject(previous.getPrintSnapshot()).path("members"))
            if (EduClassDoc.WEEK.equals(m.path("kind").asString("")))
                before.put(m.path("weekStart").asString(""), m.path("content"));
        Set<LocalDate> changed = members.stream()
                .filter(m -> EduClassDoc.WEEK.equals(m.getKind()))
                .filter(m -> !scheduleOf(readObject(m.getContent()))
                        .equals(scheduleOf(before.get(m.getWeekStart().toString()))))
                .map(EduClassDoc::getWeekStart)
                .collect(Collectors.toSet());
        if (changed.isEmpty()) return;
        Set<Long> changedThemes = docs.stream()
                .filter(d -> EduClassDoc.DAY.equals(d.getKind()) && changed.contains(d.getWeekStart()))
                .map(EduClassDoc::getThemeId)
                .collect(Collectors.toSet());
        List<EduClassDoc> reset = new ArrayList<>();
        for (EduClassDoc d : docs) {
            boolean day = EduClassDoc.DAY.equals(d.getKind()) && changed.contains(d.getWeekStart());
            boolean dossier = EduClassDoc.DOSSIER.equals(d.getKind()) && changedThemes.contains(d.getThemeId());
            if (!(day || dossier) || d.getStatus() != EduClassDocStatus.APPROVED) continue;
            ArrayNode history = readArray(d.getHistory());
            ObjectNode event = history.addObject();
            event.put("action", "week_changed");
            event.put("by", user.fullName());
            event.put("actorId", user.userId());
            event.put("at", at.toString());
            event.put("round", d.getReviewRound());
            event.put("tone", TONE_NONE);
            d.updateWorkflowState(
                    EduClassDocStatus.DRAFT,
                    d.getReviewRound(),
                    "[]",
                    history.toString(),
                    d.getAppliedPolicyRevision(),
                    null,
                    null,
                    null,
                    user.userId());
            d.touchDossier(at);
            reset.add(d);
        }
        if (reset.isEmpty()) return;
        classDocRepository.saveAllAndFlush(reset);
        Long homeroom = homeroomOf(cls.id(), today);
        if (homeroom != null)
            notificationService.notifyUsers(
                    Set.of(homeroom),
                    com.carenest.utils.enums.NotificationType.EDU_RETURNED,
                    "Cần soạn lại kế hoạch giáo dục ngày: " + cls.name(),
                    "Kế hoạch tuần đổi ở phiên bản mới của học kỳ, tuần: "
                            + changed.stream()
                                    .sorted()
                                    .map(w -> w.format(DAY_FORMAT))
                                    .collect(Collectors.joining(", ")),
                    reset.stream()
                            .filter(d -> EduClassDoc.DOSSIER.equals(d.getKind()))
                            .findFirst()
                            .map(EduClassDocServiceImpl::linkOf)
                            .orElse(null),
                    false,
                    scopeOf(cls));
    }

    /**
     * Spec 005 FR-021 (Q-P2): chỉ Hiệu trưởng mở hạn gói/hồ sơ chưa ban hành đã quá hạn; bắt buộc lý do và hạn mới.
     * Bản đã ban hành bị khóa theo thời gian không mở khóa nữa.
     */
    private ObjectNode extendDeadline(
            CurrentUser user,
            EduClassDoc root,
            RootInfo info,
            ClassDocActionRequest request,
            LocalDate today,
            Instant at) {
        if (!accessPolicy.isPrincipal(user)) throw GlobalException.of(ApiCode.NOT_YOUR_REVIEW_STEP, ACTION_EXTEND);
        String note = EduDeadline.extensionReason(
                request.note(), Boolean.TRUE.equals(request.fromDetail()), ApiCode.REQUIRED_FIELD_MISSING);
        LocalDate deadline = request.deadline();
        EduDeadline.requireExtensionDate(deadline, today, info.extensionBefore());
        requireExtendable(root, info);
        ArrayNode history = readArray(root.getHistory());
        ObjectNode event = history.addObject();
        event.put("action", ACTION_EXTEND);
        event.put("deadline", deadline.toString());
        event.put("note", note);
        event.put("by", user.fullName());
        event.put("actorId", user.userId());
        event.put("at", at.toString());
        event.put("round", root.getReviewRound());
        event.put("role", "Hiệu trưởng");
        event.put("tone", TONE_NONE);
        root.changeHistory(history.toString(), user.userId());
        root.touchDossier(at);
        classDocRepository.saveAndFlush(root);
        Long homeroom = homeroomOf(root.getClassroomId(), today);
        if (homeroom != null)
            notificationService.notifyUsers(
                    Set.of(homeroom),
                    com.carenest.utils.enums.NotificationType.EDU_DEADLINE_EXTENDED,
                    "Đã mở khóa: " + labelOf(root, requireClass(root.getClassroomId())),
                    user.fullName() + " mở khóa tới " + deadline.format(DAY_FORMAT)
                            + EduDeadline.extensionReasonText(note),
                    linkOf(root),
                    false,
                    scopeOf(requireClass(root.getClassroomId())));
        return toNode(user, root);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean extensionRequestedToday(CurrentUser user, String kind, String docKey) {
        if (!EduClassDoc.isRoot(kind) || accessPolicy.isPrincipal(user)) throw GlobalException.of(ApiCode.FORBIDDEN);
        EduClassDoc root = classDocRepository
                .findByDocKey(docKey)
                .filter(doc -> kind.equals(doc.getKind()))
                .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_DOC_NOT_FOUND));
        ClassroomInfoResponse cls = requireClass(root.getClassroomId());
        schoolYearService.checkPlanYearWritable(cls.schoolYearId());
        LocalDate today = LocalDate.now(clock);
        var docs = classDocRepository.findAllByClassroomIdAndYearPlanId(cls.id(), root.getYearPlanId());
        RootInfo info = rootInfo(root, docs, yearOf(cls), openedOn(cls.id()), today);
        requireExtensionRequester(user, root, cls, info, today);
        return extendRequestNotifier.requestedToday(overdueLinkOf(root), today);
    }

    private void requireExtensionRequester(
            CurrentUser user, EduClassDoc root, ClassroomInfoResponse cls, RootInfo info, LocalDate today) {
        requireExtendable(root, info);
        boolean allowed = root.getStatus() == EduClassDocStatus.REVIEW
                ? waitingReviewers(root, cls, today).contains(user.userId())
                : isClassDocAuthor(user, cls, root.getKind());
        if (!allowed) throw GlobalException.of(ApiCode.NOT_YOUR_REVIEW_STEP, ACTION_REQUEST_EXTENSION);
    }

    /**
     * EDU-109 (10): người soạn (Nháp/Trả lại) hoặc người duyệt đang tới lượt (Chờ duyệt) nhắn Hiệu trưởng mở hạn.
     * Không đổi hồ sơ; kết quả "SENT" hoặc "ALREADY_SENT" (đã gửi trong ngày) nằm ở trường extensionRequest.
     */
    private ObjectNode requestExtension(
            CurrentUser user,
            EduClassDoc root,
            ClassroomInfoResponse cls,
            RootInfo info,
            String note,
            LocalDate today) {
        requireExtensionRequester(user, root, cls, info, today);
        long late = info.deadline().daysLeft() == null
                ? 0
                : Math.max(0, -info.deadline().daysLeft());
        boolean sent = extendRequestNotifier.send(
                user, labelOf(root, cls), overdueLinkOf(root), scopeOf(cls), late, note, today);
        ObjectNode node = toNode(user, root);
        node.put("extensionRequest", sent ? "SENT" : "ALREADY_SENT");
        return node;
    }

    /** Chi tiết chỉ đọc ở Kế hoạch quá hạn (cùng đường dẫn Web dùng cho nút Xem), để Hiệu trưởng Mở hạn tại đó. */
    private static String overdueLinkOf(EduClassDoc root) {
        String detail = "?plan=" + root.getYearPlanId() + "&overdue=1&deadlineDoc=" + root.getDocKey();
        return EduClassDoc.SEMESTER.equals(root.getKind())
                ? "/education/theme-plans/" + root.getClassroomId() + detail + "&hk=" + root.getSemesterNo()
                : "/education/day-plans/" + root.getClassroomId() + detail + "&theme=" + root.getThemeId();
    }

    // ===== Thông báo kế hoạch giáo dục (spec 003 FR-010..013) =====
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    static String linkOf(EduClassDoc root) {
        String route = EduClassDoc.SEMESTER.equals(root.getKind())
                ? "/education/theme-plans/" + root.getClassroomId() + "?hk=" + root.getSemesterNo()
                : "/education/day-plans/" + root.getClassroomId() + "?theme=" + root.getThemeId();
        return route + "&plan=" + root.getYearPlanId();
    }

    // Phạm vi hiện trong email thông báo (G94-386)
    private String scopeOf(ClassroomInfoResponse cls) {
        return EduYearPlanServiceImpl.emailScope(
                schoolStructureService
                        .findSchoolYear(cls.schoolYearId())
                        .map(com.carenest.dto.organization.SchoolYearResponse::name)
                        .orElse(null),
                schoolStructureService
                        .findAgeGroup(cls.ageGroupId())
                        .map(com.carenest.dto.organization.AgeGroupResponse::name)
                        .orElse(null),
                cls.name());
    }

    private String labelOf(EduClassDoc root, ClassroomInfoResponse cls) {
        String what = EduClassDoc.SEMESTER.equals(root.getKind())
                ? "Học kỳ " + root.getSemesterNo()
                : "Kế hoạch giáo dục ngày "
                        + themeRepository
                                .findById(root.getThemeId())
                                .map(EduTheme::getName)
                                .orElse("");
        return what + " · " + cls.name();
    }

    private Long homeroomOf(Long classId, LocalDate today) {
        return staffAssignmentService
                .findHomeroomTeacherIds(List.of(classId), today)
                .get(classId);
    }

    /** Người duyệt hợp lệ của bước đang chờ (trừ người đã soạn). */
    private Set<Long> waitingReviewers(EduClassDoc root, ClassroomInfoResponse cls, LocalDate today) {
        var evaluation = eduWorkflowService.evaluateClassDoc(root, cls.ageGroupId(), today);
        if (evaluation.waitingRole() == null) return Set.of();
        var policy = eduWorkflowService.loadPolicy(root.getKind());
        Set<Long> ids = new HashSet<>(eduWorkflowService
                .resolveActiveCandidates(policy, cls.ageGroupId(), null, cls.id(), today)
                .getOrDefault(evaluation.waitingRole(), Set.of()));
        ids.removeAll(eduWorkflowService.getUnionAuthorUserIdsForDossier(root));
        return ids;
    }

    // Lịch sử theo thứ tự ghi. Thời gian giả lập có thể lùi giữa hai lần gửi.
    private Long submittedBy(EduClassDoc root) {
        ArrayNode events = readArray(root.getHistory());
        for (int i = events.size() - 1; i >= 0; i--) {
            JsonNode event = events.get(i);
            if (!ACTION_SUBMIT.equals(event.path("action").asString(""))) continue;
            if (event.path("round").asInt(root.getReviewRound()) != root.getReviewRound()) break;
            long actor = event.path("actorId").asLong(-1);
            if (actor > 0) return actor;
            break;
        }
        return root.lastAuthorOrCreator();
    }

    void notifyAfterAction(
            CurrentUser user,
            EduClassDoc root,
            ClassroomInfoResponse cls,
            String action,
            EduClassDocStatus next,
            String note,
            LocalDate today) {
        String what = labelOf(root, cls);
        String noteText = note.isBlank() ? "" : ". Ghi chú: " + note;
        if (ACTION_SUBMIT.equals(action) || (ACTION_APPROVE.equals(action) && next == EduClassDocStatus.REVIEW)) {
            boolean submit = ACTION_SUBMIT.equals(action);
            Set<Long> recipients = new HashSet<>(waitingReviewers(root, cls, today));
            recipients.remove(user.userId());
            if (recipients.isEmpty()) return;
            notificationService.notifyUsers(
                    recipients,
                    submit
                            ? com.carenest.utils.enums.NotificationType.EDU_SUBMITTED
                            : com.carenest.utils.enums.NotificationType.EDU_STEP_APPROVED,
                    (submit ? "Chờ bạn duyệt: " : "Chuyển bạn duyệt tiếp: ") + what,
                    user.fullName() + (submit ? " gửi duyệt" : " đã duyệt bước trước") + noteText,
                    linkOf(root) + "&review=1",
                    false,
                    scopeOf(cls));
            return;
        }
        boolean direct = ACTION_PUBLISH.equals(action);
        Long recipient = direct ? root.lastAuthorOrCreator() : submittedBy(root);
        if (recipient == null || recipient.equals(user.userId())) return;
        if ((direct || ACTION_APPROVE.equals(action)) && next == EduClassDocStatus.APPROVED)
            notificationService.notifyUsers(
                    Set.of(recipient),
                    com.carenest.utils.enums.NotificationType.EDU_RELEASED,
                    "Đã ban hành: " + what,
                    user.fullName() + " đã duyệt ban hành" + noteText,
                    linkOf(root),
                    false,
                    scopeOf(cls));
        else if (ACTION_REJECT.equals(action))
            notificationService.notifyUsers(
                    Set.of(recipient),
                    com.carenest.utils.enums.NotificationType.EDU_RETURNED,
                    "Bị trả lại: " + what,
                    user.fullName() + " trả lại. Lý do: " + note,
                    linkOf(root),
                    false,
                    scopeOf(cls));
    }

    private ObjectNode readObject(String json) {
        JsonNode node = objectMapper.readTree(json);
        return node instanceof ObjectNode object ? object : objectMapper.createObjectNode();
    }

    private ArrayNode readArray(String json) {
        JsonNode node = objectMapper.readTree(json);
        return node instanceof ArrayNode array ? array : objectMapper.createArrayNode();
    }
}
