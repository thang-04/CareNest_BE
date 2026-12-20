package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.dto.organization.SchoolYearDetailResponse;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduClassDocRelease;
import com.carenest.entity.eduplan.EduPlan;
import com.carenest.entity.eduplan.EduSettings;
import com.carenest.entity.eduplan.EduTheme;
import com.carenest.exception.GlobalException;
import com.carenest.repository.eduplan.EduBreakRepository;
import com.carenest.repository.eduplan.EduClassDocReleaseRepository;
import com.carenest.repository.eduplan.EduClassDocRepository;
import com.carenest.repository.eduplan.EduPlanBranchTemplateRepository;
import com.carenest.repository.eduplan.EduPlanRepository;
import com.carenest.repository.eduplan.EduSettingsRepository;
import com.carenest.repository.eduplan.EduThemeRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.EduPlanAccessPolicy;
import com.carenest.service.account.AccountService;
import com.carenest.service.eduplan.EduWorkflowService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.EduClassDocStatus;
import com.carenest.utils.enums.SchoolYearStatus;
import com.carenest.utils.enums.EduPlanLevel;
import com.carenest.utils.enums.EduPlanStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * EDU-118 (Tiền 30/11/2026): giáo án ngày mới chỉ soạn khi kế hoạch giáo dục chủ đề của đúng học kỳ chứa chủ đề đã ban hành.
 * Kịch bản theo từng khoản của rule, gọi qua lưu tài liệu lớp như Web gọi.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EduClassDocDayComposeTest {
    private static final Long CLASS_ID = 1L;
    private static final Long PLAN_ID = 20L;
    private static final Long TEACHER_ID = 10L;
    // Học kỳ 1: 07/09/2026–15/01/2027; nghỉ giữa kỳ; học kỳ 2: 25/01/2027–28/05/2027
    private static final LocalDate SEM1_WEEK = LocalDate.of(2026, 9, 7);
    private static final LocalDate SEM2_WEEK = LocalDate.of(2027, 2, 1);
    private static final LocalDate MID_BREAK_WEEK = LocalDate.of(2027, 1, 18);
    private static final Long SEM1_THEME = 31L;
    private static final Long SEM2_THEME = 32L;
    private static final Long MID_BREAK_THEME = 33L;

    @Mock
    EduClassDocRepository classDocRepository;

    @Mock
    EduClassDocReleaseRepository releaseRepository;

    @Mock
    EduPlanRepository yearPlanRepository;

    @Mock
    EduThemeRepository themeRepository;

    @Mock
    EduPlanBranchTemplateRepository templateRepository;

    @Mock
    EduBreakRepository breakRepository;

    @Mock
    EduWorkflowService eduWorkflowService;

    @Mock
    EduSettingsRepository settingsRepository;

    @Mock
    ClassroomService classroomService;

    @Mock
    StaffAssignmentService staffAssignmentService;

    @Mock
    SchoolYearService schoolYearService;

    @Mock
    EduBranchCalendarStore branchStore;

    @Mock
    AccountService accountService;

    @Mock
    EduPlanAccessPolicy accessPolicy;

    @InjectMocks
    EduClassDocServiceImpl service;

    private final ObjectMapper mapper = new ObjectMapper();
    private final CurrentUser teacher =
            new CurrentUser(TEACHER_ID, "sample", "sample", "Ví dụ", "", Set.of(CareNestRole.TEACHER));
    private final List<EduClassDoc> classDocs = new ArrayList<>();
    private long nextId = 100;

    /** Lần lưu đi qua mọi điều kiện và tới bước ghi xuống DB. */
    private static final class Saved extends RuntimeException {}

    @BeforeEach
    void schoolYearWithTwoSemesters() {
        ReflectionTestUtils.setField(service, "objectMapper", mapper);
        ReflectionTestUtils.setField(
                service, "clock", Clock.fixed(Instant.parse("2026-08-20T02:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh")));
        when(settingsRepository.findForShare()).thenReturn(Optional.of(mock(EduSettings.class)));
        when(classroomService.findClassroomInfo(CLASS_ID))
                .thenReturn(Optional.of(new ClassroomInfoResponse(
                        CLASS_ID, "Lớp mẫu", 2L, 3L, null, null, null, 4L, List.of(), null, null)));
        schoolYear(true);
        when(eduWorkflowService.loadPolicy(any()))
                .thenReturn(new EduWorkflowPolicy.RolePolicy(
                        List.of(EduWorkflowPolicy.Role.TEACHER), List.of(EduWorkflowPolicy.Role.PRINCIPAL)));
        when(staffAssignmentService.findHomeroomTeacherIds(anyList(), any())).thenReturn(Map.of(CLASS_ID, TEACHER_ID));

        EduPlan team = mock(EduPlan.class);
        when(team.getId()).thenReturn(PLAN_ID);
        when(team.getPlanLevel()).thenReturn(EduPlanLevel.TEAM);
        when(team.getSchoolYearId()).thenReturn(3L);
        when(team.getAgeGroupId()).thenReturn(4L);
        when(team.getStatus()).thenReturn(EduPlanStatus.APPROVED);
        when(team.getVersionNo()).thenReturn(1);
        when(yearPlanRepository.findById(PLAN_ID)).thenReturn(Optional.of(team));
        when(yearPlanRepository.findForUpdateById(PLAN_ID)).thenReturn(Optional.of(team));

        List<EduTheme> themes = List.of(
                theme(SEM1_THEME, SEM1_WEEK, SEM1_WEEK.plusDays(18)),
                theme(MID_BREAK_THEME, MID_BREAK_WEEK, MID_BREAK_WEEK.plusDays(4)),
                theme(SEM2_THEME, SEM2_WEEK, SEM2_WEEK.plusDays(18)));
        when(themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(PLAN_ID)).thenReturn(themes);
        when(breakRepository.findAllByYearPlanIdOrderBySortOrderAsc(PLAN_ID)).thenReturn(List.of());

        // Mọi chủ đề đã có kế hoạch chủ đề, tuần đã đặt tên nhánh (EDU-14) ⇒ chỉ còn điều kiện học kỳ
        ObjectNode names = mapper.createObjectNode();
        for (LocalDate week : List.of(SEM1_WEEK, SEM2_WEEK, MID_BREAK_WEEK)) names.put(week.toString(), "Nhánh mẫu");
        EduClassDoc branch =
                EduClassDoc.create("bp_1_20", EduClassDoc.BRANCH, CLASS_ID, PLAN_ID, null, null, TEACHER_ID);
        branch.changeContent("{}", TEACHER_ID);
        ObjectNode branchContent = mapper.createObjectNode();
        branchContent.put("schemaVersion", 2);
        branchContent.set("names", names);
        branchContent.putArray("themeSchedules");
        branchContent.putArray("branches");
        when(branchStore.contentOf(branch)).thenReturn(branchContent);
        when(branchStore.rawContent(branch)).thenReturn(branchContent);
        classDocs.add(branch);
        for (Long themeId : List.of(SEM1_THEME, SEM2_THEME, MID_BREAK_THEME)) {
            classDocs.add(saved(EduClassDoc.create(
                    "tp_1_" + themeId, EduClassDoc.THEME, CLASS_ID, PLAN_ID, themeId, null, TEACHER_ID)));
            classDocs.add(saved(EduClassDoc.create(
                    "ds_1_" + themeId, EduClassDoc.DOSSIER, CLASS_ID, PLAN_ID, themeId, null, TEACHER_ID)));
        }
        when(classDocRepository.findAllByClassroomIdAndYearPlanId(CLASS_ID, PLAN_ID))
                .thenAnswer(inv -> List.copyOf(classDocs));
        when(classDocRepository.findForUpdateByDocKey(any()))
                .thenAnswer(inv -> classDocs.stream()
                        .filter(d -> d.getDocKey().equals(inv.getArgument(0)))
                        .findFirst());
        when(classDocRepository.saveAndFlush(any())).thenThrow(new Saved());
    }

    @Test
    void newDayPlanIsBlockedWhileItsSemesterPlanWasNeverReleased() {
        semesterPackage(1, EduClassDocStatus.DRAFT, false);

        assertRejected(SEM1_THEME, SEM1_WEEK, ApiCode.DAY_PLAN_SEMESTER_NOT_RELEASED)
                .hasMessage("Kế hoạch giáo dục chủ đề của học kỳ 1 chưa được duyệt");
    }

    @Test
    void newDayPlanIsBlockedWhenTheClassHasNoSemesterPlanYet() {
        classDocs.removeIf(d -> EduClassDoc.DOSSIER.equals(d.getKind()));
        assertRejected(SEM1_THEME, SEM1_WEEK, ApiCode.DAY_PLAN_SEMESTER_NOT_RELEASED)
                .hasMessage("Kế hoạch giáo dục chủ đề của học kỳ 1 chưa được duyệt");
    }

    @Test
    void themeAddedAfterReleaseWaitsForItsOwnDossier() {
        semesterPackage(1, EduClassDocStatus.DRAFT, true);
        classDocs.removeIf(d -> EduClassDoc.DOSSIER.equals(d.getKind()));
        assertRejected(SEM1_THEME, SEM1_WEEK, ApiCode.DAY_PLAN_SEMESTER_NOT_RELEASED);
    }

    @Test
    void releasedSemesterOpensNewDayPlansOfItsThemes() {
        semesterPackage(1, EduClassDocStatus.APPROVED, true);

        assertSaved(SEM1_THEME, SEM1_WEEK, null);
    }

    @Test
    void releasingSemesterOneDoesNotOpenThemesOfSemesterTwo() {
        semesterPackage(1, EduClassDocStatus.APPROVED, true);
        semesterPackage(2, EduClassDocStatus.DRAFT, false);

        assertRejected(SEM2_THEME, SEM2_WEEK, ApiCode.DAY_PLAN_SEMESTER_NOT_RELEASED)
                .hasMessage("Kế hoạch giáo dục chủ đề của học kỳ 2 chưa được duyệt");
    }

    @Test
    void themeStartingInMidYearBreakBelongsToSemesterTwo() {
        semesterPackage(1, EduClassDocStatus.APPROVED, true);

        assertRejected(MID_BREAK_THEME, MID_BREAK_WEEK, ApiCode.DAY_PLAN_SEMESTER_NOT_RELEASED)
                .hasMessage("Kế hoạch giáo dục chủ đề của học kỳ 2 chưa được duyệt");

        semesterPackage(2, EduClassDocStatus.APPROVED, true);
        assertSaved(MID_BREAK_THEME, MID_BREAK_WEEK, null);
    }

    @Test
    void releasedSemesterUnderRevisionStillOpensNewDayPlans() {
        // Đã ban hành rồi mở phiên bản điều chỉnh: gói về Nháp, bản ban hành cũ vẫn hiệu lực
        semesterPackage(1, EduClassDocStatus.DRAFT, true);

        assertSaved(SEM1_THEME, SEM1_WEEK, null);
    }

    @Test
    void yearWithoutSemesterConfigCannotPlaceThemeInSemester() {
        classDocs.removeIf(d -> EduClassDoc.DOSSIER.equals(d.getKind()));
        schoolYear(false);

        assertRejected(SEM1_THEME, SEM1_WEEK, ApiCode.THEME_SEMESTER_UNKNOWN)
                .hasMessage("Chưa xác định được học kỳ của chủ đề");
    }

    @Test
    void dayPlanSavedBeforeTheRuleStaysEditable() {
        semesterPackage(1, EduClassDocStatus.DRAFT, false);
        EduClassDoc day = saved(EduClassDoc.create(
                "dd_1_" + SEM1_WEEK, EduClassDoc.DAY, CLASS_ID, PLAN_ID, SEM1_THEME, SEM1_WEEK, TEACHER_ID));
        classDocs.add(day);

        assertSaved(SEM1_THEME, SEM1_WEEK, day.getVersion());
    }

    @Test
    void dayPlanSavedBeforeTheRuleStaysEditableEvenWithoutSemesterConfig() {
        schoolYear(false);
        EduClassDoc day = saved(EduClassDoc.create(
                "dd_1_" + SEM1_WEEK, EduClassDoc.DAY, CLASS_ID, PLAN_ID, SEM1_THEME, SEM1_WEEK, TEACHER_ID));
        classDocs.add(day);

        assertSaved(SEM1_THEME, SEM1_WEEK, day.getVersion());
    }

    private org.assertj.core.api.AbstractThrowableAssert<?, ? extends Throwable> assertRejected(
            Long themeId, LocalDate week, ApiCode code) {
        var thrown = assertThatThrownBy(() -> saveDay(themeId, week, null));
        thrown.isInstanceOf(GlobalException.class)
                .extracting(ex -> ((GlobalException) ex).getApiCode())
                .isEqualTo(code);
        return thrown;
    }

    private void assertSaved(Long themeId, LocalDate week, Long version) {
        assertThatThrownBy(() -> saveDay(themeId, week, version)).isInstanceOf(Saved.class);
    }

    private void saveDay(Long themeId, LocalDate week, Long version) {
        Long dossierVersion = classDocs.stream()
                .filter(d -> d.getDocKey().equals("ds_1_" + themeId))
                .map(EduClassDoc::getVersion)
                .findFirst()
                .orElse(null);
        ObjectNode body = mapper.createObjectNode()
                .put("classId", String.valueOf(CLASS_ID))
                .put("yearPlanId", String.valueOf(PLAN_ID))
                .put("themeId", String.valueOf(themeId))
                .put("weekStart", week.toString());
        service.saveClassDoc(
                teacher, EduClassDoc.DAY, "dd_1_" + week, body, version == null ? -1L : version, dossierVersion);
    }

    @Test
    void dayAuthorCanPresentInClosedYearWithoutWriteAccess() {
        var closed = mock(SchoolYearDetailResponse.class);
        when(closed.status()).thenReturn(SchoolYearStatus.CLOSED);
        when(schoolYearService.findSchoolYearDetail(3L)).thenReturn(Optional.of(closed));
        EduClassDoc day = saved(EduClassDoc.create(
                "dd_1_" + SEM1_WEEK, EduClassDoc.DAY, CLASS_ID, PLAN_ID, SEM1_THEME, SEM1_WEEK, TEACHER_ID));
        ObjectNode node = ReflectionTestUtils.invokeMethod(service, "toNode", teacher, day);
        assertThat(node.path("isDayAuthor").asBoolean()).isTrue();
        assertThat(node.path("permissions").path("canEdit").asBoolean(true)).isFalse();
        ObjectNode overdue = ReflectionTestUtils.invokeMethod(service, "viewOnlyNode", teacher, day, null, null);
        assertThat(overdue.path("isDayAuthor").asBoolean()).isTrue();
        assertThat(overdue.path("permissions").isEmpty()).isTrue();
        ObjectNode published = ReflectionTestUtils.invokeMethod(service, "publishedMetadata", node);
        assertThat(published.path("isDayAuthor").asBoolean()).isTrue();
        assertThat(published.path("permissions").has("canEdit")).isFalse();
    }

    @Test
    void dayAuthorUsesCurrentAssignmentEvenIfSavedContentClaimsOtherwise() {
        EduClassDoc day = saved(EduClassDoc.create(
                "dd_1_" + SEM1_WEEK, EduClassDoc.DAY, CLASS_ID, PLAN_ID, SEM1_THEME, SEM1_WEEK, TEACHER_ID));
        day.changeContent("{\"isDayAuthor\":true}", TEACHER_ID);
        when(staffAssignmentService.findHomeroomTeacherIds(anyList(), any())).thenReturn(Map.of(CLASS_ID, 99L));
        ObjectNode node = ReflectionTestUtils.invokeMethod(service, "viewOnlyNode", teacher, day, null, null);
        assertThat(node.path("isDayAuthor").asBoolean(true)).isFalse();
        assertThat(node.path("permissions").isEmpty()).isTrue();
    }

    private void schoolYear(boolean semesters) {
        when(schoolYearService.findSchoolYearDetail(3L))
                .thenReturn(Optional.of(new SchoolYearDetailResponse(
                        3L,
                        "2026-2027",
                        LocalDate.of(2026, 9, 1),
                        LocalDate.of(2027, 5, 31),
                        semesters ? LocalDate.of(2026, 9, 7) : null,
                        semesters ? LocalDate.of(2027, 1, 15) : null,
                        semesters ? LocalDate.of(2027, 1, 25) : null,
                        semesters ? LocalDate.of(2027, 5, 28) : null,
                        null,
                        1,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        false)));
    }

    private void semesterPackage(int no, EduClassDocStatus status, boolean everReleased) {
        EduClassDoc pkg = saved(EduClassDoc.createSemester(CLASS_ID, PLAN_ID, no, TEACHER_ID));
        ReflectionTestUtils.setField(pkg, "status", status);
        classDocs.add(pkg);
        when(releaseRepository.findAllByClassDocIdInOrderByReleasedAtAscIdAsc(List.of(pkg.getId())))
                .thenReturn(everReleased ? List.of(mock(EduClassDocRelease.class)) : List.of());
    }

    private EduClassDoc saved(EduClassDoc doc) {
        ReflectionTestUtils.setField(doc, "id", nextId++);
        ReflectionTestUtils.setField(doc, "version", 0L);
        return doc;
    }

    private EduTheme theme(Long id, LocalDate start, LocalDate end) {
        EduTheme theme = mock(EduTheme.class);
        when(theme.getId()).thenReturn(id);
        when(theme.getStartDate()).thenReturn(start);
        when(theme.getEndDate()).thenReturn(end);
        when(themeRepository.findById(id)).thenReturn(Optional.of(theme));
        return theme;
    }
}
