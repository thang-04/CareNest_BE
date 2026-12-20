package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.carenest.dto.eduplan.ClassCalendarPreviewRequest;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduPlan;
import com.carenest.exception.GlobalException;
import com.carenest.repository.eduplan.EduClassDocRepository;
import com.carenest.repository.eduplan.EduPlanRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.EduPlanAccessPolicy;
import com.carenest.service.eduplan.EduWorkflowService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.EduClassDocStatus;
import com.carenest.utils.enums.EduPlanLevel;
import com.carenest.utils.enums.EduPlanStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class EduClassDocTeamSourceTest {
    @Mock
    EduPlanRepository yearPlanRepository;

    @Mock
    EduClassDocRepository classDocRepository;

    @Mock
    ClassroomService classroomService;

    @Mock
    EduWorkflowService eduWorkflowService;

    @Mock
    EduPlanAccessPolicy accessPolicy;

    @Mock
    StaffAssignmentService staffAssignmentService;

    @Mock
    com.carenest.repository.eduplan.EduThemeRepository themeRepository;

    @Mock
    com.carenest.repository.eduplan.EduPlanBranchTemplateRepository templateRepository;

    @Mock
    com.carenest.repository.eduplan.EduBreakRepository breakRepository;

    @Mock
    Clock clock;

    @Mock
    EduBranchCalendarStore branchStore;

    @InjectMocks
    EduClassDocServiceImpl service;

    private final ClassroomInfoResponse classroom =
            new ClassroomInfoResponse(1L, "Lớp mẫu", 2L, 3L, null, null, null, 4L, List.of(), null, null);

    @Test
    void teamSummaryKeepsAnnualSourceVersionSeparateFromTeamVersion() {
        var team = mock(EduPlan.class);
        when(team.getVersionNo()).thenReturn(3);
        when(team.getCurriculumSourcePlanId()).thenReturn(42L);
        var summary = new com.carenest.mapper.eduplan.EduYearPlanMapper()
                .toSummaryResponse(
                        team,
                        "2026",
                        "4–5",
                        0,
                        0,
                        new java.util.HashMap<>(),
                        null,
                        true,
                        null,
                        null,
                        null,
                        false,
                        null,
                        null,
                        2);
        assertThat(summary.curriculumSourcePlanId()).isEqualTo(42L);
        assertThat(summary.curriculumSourceVersion()).isEqualTo(2);
        assertThat(summary.versionNo()).isEqualTo(3);
    }

    @Test
    void summariesCarryThemeNameAndNumberByStartDate() {
        var late = mock(com.carenest.entity.eduplan.EduTheme.class);
        var early = mock(com.carenest.entity.eduplan.EduTheme.class);
        var undated = mock(com.carenest.entity.eduplan.EduTheme.class);
        when(late.getId()).thenReturn(31L);
        when(late.getName()).thenReturn("Tết");
        when(late.getStartDate()).thenReturn(LocalDate.of(2027, 1, 4));
        when(late.getEndDate()).thenReturn(LocalDate.of(2027, 1, 29));
        when(early.getStartDate()).thenReturn(LocalDate.of(2026, 9, 7));
        when(early.getEndDate()).thenReturn(LocalDate.of(2026, 10, 2));
        when(undated.getStartDate()).thenReturn(null);
        when(themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(20L)).thenReturn(List.of(undated, late, early));
        var mapper = new tools.jackson.databind.ObjectMapper();
        var theme = mapper.createObjectNode().put("yearPlanId", "20").put("themeId", "31");
        var branch = mapper.createObjectNode().put("yearPlanId", "20");

        service.putThemeNames(List.of(theme, branch));

        assertThat(theme.path("themeName").asString()).isEqualTo("Tết");
        assertThat(theme.path("themeNo").asInt()).isEqualTo(2);
        assertThat(branch.has("themeName")).isFalse();
    }

    @Test
    void classDraftCannotReorderSourceThemesEvenWhenDatesAreUnchanged() {
        var first = mock(com.carenest.entity.eduplan.EduTheme.class);
        var second = mock(com.carenest.entity.eduplan.EduTheme.class);
        when(first.getId()).thenReturn(31L);
        when(second.getId()).thenReturn(32L);
        when(themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(20L)).thenReturn(List.of(first, second));
        var draft = new ClassCalendarPreviewRequest.CalendarDraft(
                List.of(
                        new ClassCalendarPreviewRequest.ThemeSchedule(32L, null, null),
                        new ClassCalendarPreviewRequest.ThemeSchedule(31L, null, null)),
                List.of());
        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                        service, "validateBranchIdentity", 20L, draft, null, classroom))
                .isInstanceOf(GlobalException.class)
                .extracting(ex -> ((GlobalException) ex).getApiCode())
                .isEqualTo(ApiCode.EDUCATION_CALENDAR_INVALID);
    }

    @Test
    void calendarPreviewRejectsApprovedAnnualAsClassSource() {
        var user = new CurrentUser(10L, "sample", "sample", "Ví dụ", "", Set.of(CareNestRole.TEACHER));
        EduPlan annual = plan(EduPlanLevel.SCHOOL_YEAR);
        when(accessPolicy.canView(user)).thenReturn(true);
        when(classroomService.findClassroomInfo(1L)).thenReturn(Optional.of(classroom));
        // Quyền ghi hồ sơ lớp hiện chỉ theo GV phụ trách chính đang hiệu lực
        when(clock.getZone()).thenReturn(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        when(clock.instant()).thenReturn(Instant.parse("2026-11-09T00:00:00Z"));
        when(staffAssignmentService.findHomeroomTeacherIds(eq(List.of(1L)), any()))
                .thenReturn(java.util.Map.of(1L, 10L));
        when(yearPlanRepository.findById(20L)).thenReturn(Optional.of(annual));
        teacherAuthorsBranch();

        assertThatThrownBy(() ->
                        service.previewClassCalendar(user, new ClassCalendarPreviewRequest(1L, 20L, -1L, null, null)))
                .isInstanceOf(GlobalException.class)
                .extracting(ex -> ((GlobalException) ex).getApiCode())
                .isEqualTo(ApiCode.YEAR_PLAN_CLASS_MISMATCH);
    }

    @Test
    void approvedTeamIsAcceptedAndDraftTeamIsRejected() {
        EduPlan team = plan(EduPlanLevel.TEAM);
        when(yearPlanRepository.findById(20L)).thenReturn(Optional.of(team));
        when(team.getSchoolYearId()).thenReturn(3L);
        when(team.getAgeGroupId()).thenReturn(4L);
        when(team.getStatus()).thenReturn(EduPlanStatus.APPROVED, EduPlanStatus.DRAFT);

        assertThat((EduPlan) ReflectionTestUtils.invokeMethod(service, "requireIssuedPlan", 20L, classroom))
                .isSameAs(team);
        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "requireIssuedPlan", 20L, classroom))
                .isInstanceOf(GlobalException.class)
                .extracting(ex -> ((GlobalException) ex).getApiCode())
                .isEqualTo(ApiCode.YEAR_PLAN_NOT_ISSUED);
    }

    @Test
    void annualPublicationAndDraftTeamUpdateDoNotSupersedeIssuedTeam() {
        EduPlan team = plan(EduPlanLevel.TEAM);
        EduPlan annual = plan(EduPlanLevel.SCHOOL_YEAR);
        EduPlan update = plan(EduPlanLevel.TEAM);
        when(yearPlanRepository.findById(20L)).thenReturn(Optional.of(team));
        when(team.getSchoolYearId()).thenReturn(3L);
        when(team.getAgeGroupId()).thenReturn(4L);
        when(team.getVersionNo()).thenReturn(1);
        when(update.getStatus()).thenReturn(EduPlanStatus.DRAFT, EduPlanStatus.APPROVED);
        when(update.getVersionNo()).thenReturn(2);
        when(yearPlanRepository.findAllByPlanLevelAndSchoolYearIdAndAgeGroupIdOrderByVersionNoAsc(
                        EduPlanLevel.TEAM, 3L, 4L))
                .thenReturn(List.of(annual, update));

        assertThat((Boolean) ReflectionTestUtils.invokeMethod(service, "isSuperseded", 20L))
                .isFalse();
        assertThat((Boolean) ReflectionTestUtils.invokeMethod(service, "isSuperseded", 20L))
                .isTrue();
    }

    @Test
    void copyRejectsAnnualSourceEvenWhenYearAgeAndVersionMatch() {
        EduClassDoc source = mock(EduClassDoc.class);
        EduPlan annual = plan(EduPlanLevel.SCHOOL_YEAR);
        EduPlan target = mock(EduPlan.class);
        when(classDocRepository.findByDocKey("bp_1_20")).thenReturn(Optional.of(source));
        when(source.getYearPlanId()).thenReturn(20L);
        when(source.getKind()).thenReturn(EduClassDoc.BRANCH);
        when(source.getClassroomId()).thenReturn(1L);
        when(yearPlanRepository.findById(20L)).thenReturn(Optional.of(annual));

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                        service, "requireCopySource", "bp_1_20", EduClassDoc.BRANCH, 1L, target))
                .isInstanceOf(GlobalException.class)
                .extracting(ex -> ((GlobalException) ex).getApiCode())
                .isEqualTo(ApiCode.CLASS_DOC_KEY_MISMATCH);
    }

    @Test
    void versionedWeekKeyKeepsLegacyApiFormat() {
        EduPlan team = mock(EduPlan.class);
        when(team.getId()).thenReturn(20L);
        when(team.getVersionNo()).thenReturn(1, 2);
        LocalDate monday = LocalDate.of(2026, 11, 9);

        assertThat((String) ReflectionTestUtils.invokeMethod(
                        service, "expectedKey", EduClassDoc.WEEK, 1L, team, null, monday))
                .isEqualTo("wp_1_2026-11-09");
        assertThat((String) ReflectionTestUtils.invokeMethod(
                        service, "expectedKey", EduClassDoc.WEEK, 1L, team, null, monday))
                .isEqualTo("wp_1_2026-11-09_20");
    }

    @Test
    void onlyCurrentHomeroomTeacherCanWriteClassDocuments() {
        var nonHomeroom = new CurrentUser(10L, "sample", "sample", "Ví dụ", "", Set.of(CareNestRole.TEACHER));
        when(clock.getZone()).thenReturn(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        when(clock.instant()).thenReturn(Instant.parse("2026-11-09T00:00:00Z"));
        when(staffAssignmentService.findHomeroomTeacherIds(eq(List.of(1L)), any()))
                .thenReturn(java.util.Map.of(1L, 11L));
        teacherAuthorsBranch();

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                        service, "requireClassDocAuthor", nonHomeroom, classroom, EduClassDoc.BRANCH))
                .isInstanceOf(GlobalException.class)
                .extracting(ex -> ((GlobalException) ex).getApiCode())
                .isEqualTo(ApiCode.CLASS_DOC_TEACHER_ONLY);
    }

    @Test
    void classDraftEditPermissionsAndSaveGuardFollowRootStatus() {
        var theme = EduClassDoc.create("tp_1_31", EduClassDoc.THEME, 1L, 20L, 31L, null, 10L);
        var day = EduClassDoc.create("dd_1_2026-11-09", EduClassDoc.DAY, 1L, 20L, 31L, LocalDate.of(2026, 11, 9), 10L);
        var semester = EduClassDoc.createSemester(1L, 20L, 1, 10L);
        var dossier = EduClassDoc.create("ds_1_31", EduClassDoc.DOSSIER, 1L, 20L, 31L, null, 10L);

        assertDraftMemberEditable(theme, semester);
        assertDraftMemberEditable(day, dossier);
    }

    @Test
    void unsavedClassInheritsTeamBranchNamesButSavedCalendarWins() {
        var theme = mock(com.carenest.entity.eduplan.EduTheme.class);
        when(theme.getId()).thenReturn(31L);
        when(theme.getStartDate()).thenReturn(LocalDate.of(2026, 9, 7));
        when(theme.getEndDate()).thenReturn(LocalDate.of(2026, 9, 25));
        when(themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(20L)).thenReturn(List.of(theme));
        when(breakRepository.findAllByYearPlanIdOrderBySortOrderAsc(20L)).thenReturn(List.of());
        when(templateRepository.findAllByYearPlanIdOrderBySortOrderAsc(20L))
                .thenReturn(List.of(
                        com.carenest.entity.eduplan.EduPlanBranchTemplate.create(
                                20L,
                                31L,
                                null,
                                null,
                                "Gia đình",
                                LocalDate.of(2026, 9, 7),
                                LocalDate.of(2026, 9, 18),
                                0),
                        // mẫu chưa có ngày không tự phủ tuần
                        com.carenest.entity.eduplan.EduPlanBranchTemplate.create(
                                20L, 31L, null, null, "Không ngày", null, null, 1)));
        ReflectionTestUtils.setField(service, "objectMapper", new tools.jackson.databind.ObjectMapper());

        var inherited = (tools.jackson.databind.JsonNode)
                ReflectionTestUtils.invokeMethod(service, "branchNames", 20L, List.<EduClassDoc>of());

        assertThat(inherited.path("2026-09-07").asString()).isEqualTo("Gia đình");
        assertThat(inherited.path("2026-09-14").asString()).isEqualTo("Gia đình");
        assertThat(inherited.has("2026-09-21")).isFalse();

        var saved = EduClassDoc.create("bp_1_20", EduClassDoc.BRANCH, 1L, 20L, null, null, 9L);
        saved.changeContent("{\"names\":{\"2026-09-07\":\"\"}}", 9L);
        when(branchStore.contentOf(saved)).thenReturn((tools.jackson.databind.node.ObjectNode)
                new tools.jackson.databind.ObjectMapper().readTree("{\"names\":{\"2026-09-07\":\"\"}}"));
        var own = (tools.jackson.databind.JsonNode)
                ReflectionTestUtils.invokeMethod(service, "branchNames", 20L, List.of(saved));

        assertThat(own.path("2026-09-07").asString()).isEmpty();
        assertThat(own.has("2026-09-14")).isFalse();
    }

    @Test
    void branchCalendarStaysEditableAfterBothSemestersAreIssued() {
        var branch = EduClassDoc.create("bp_1_20", EduClassDoc.BRANCH, 1L, 20L, null, null, 9L);
        var first = EduClassDoc.createSemester(1L, 20L, 1, 9L);
        var second = EduClassDoc.createSemester(1L, 20L, 2, 9L);
        var docs = List.of(branch, first, second);
        first.changeStatus(EduClassDocStatus.APPROVED, "[]", "[]", 10L);
        second.changeStatus(EduClassDocStatus.APPROVED, "[]", "[]", 10L);
        assertThat((boolean) ReflectionTestUtils.invokeMethod(service, "memberEditable", branch, branch, docs))
                .isTrue();

        second.changeStatus(EduClassDocStatus.REVIEW, "[]", "[]", 10L);
        assertThat((boolean) ReflectionTestUtils.invokeMethod(service, "memberEditable", branch, branch, docs))
                .isTrue();
        var empty = new tools.jackson.databind.ObjectMapper().createObjectNode();
        ReflectionTestUtils.invokeMethod(
                service,
                "requireBranchesEditable",
                empty,
                empty,
                Set.of(first.getDocKey()),
                docs,
                null,
                1L,
                20L,
                LocalDate.of(2026, 12, 13));
        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                        service,
                        "requireBranchesEditable",
                        empty,
                        empty,
                        Set.of(second.getDocKey()),
                        docs,
                        null,
                        1L,
                        20L,
                        LocalDate.of(2026, 12, 13)))
                .isInstanceOf(GlobalException.class);

        first.changeStatus(EduClassDocStatus.REVIEW, "[]", "[]", 10L);
        assertThat((boolean) ReflectionTestUtils.invokeMethod(service, "memberEditable", branch, branch, docs))
                .isFalse();
    }

    @Test
    void branchRenameAfterPublicationFollowsDayDossierStatus() {
        var dossier = EduClassDoc.create("ds_1_31", EduClassDoc.DOSSIER, 1L, 20L, 31L, null, 10L);
        var mapper = new tools.jackson.databind.ObjectMapper();
        var before = mapper.createObjectNode();
        before.putArray("branches")
                .addObject()
                .put("key", "b")
                .put("themeId", 31L)
                .put("name", "Cũ");
        var after = before.deepCopy();
        ((tools.jackson.databind.node.ObjectNode) after.path("branches").get(0)).put("name", "Mới");
        var first = EduClassDoc.createSemester(1L, 20L, 1, 9L);
        var second = EduClassDoc.createSemester(1L, 20L, 2, 9L);
        first.changeStatus(EduClassDocStatus.APPROVED, "[]", "[]", 10L);
        second.changeStatus(EduClassDocStatus.APPROVED, "[]", "[]", 10L);
        var docs = List.of(first, second, dossier);
        var year = mock(com.carenest.dto.organization.SchoolYearDetailResponse.class);
        when(year.semester1Start()).thenReturn(LocalDate.of(2026, 9, 1));
        when(year.semester1End()).thenReturn(LocalDate.of(2027, 1, 15));
        when(year.semester2Start()).thenReturn(LocalDate.of(2027, 1, 18));
        when(year.semester2End()).thenReturn(LocalDate.of(2027, 5, 28));
        var theme = mock(com.carenest.entity.eduplan.EduTheme.class);
        when(theme.getStartDate()).thenReturn(LocalDate.of(2026, 12, 14));
        when(themeRepository.findById(31L)).thenReturn(Optional.of(theme));

        var touched = new java.util.HashSet<String>();
        ReflectionTestUtils.invokeMethod(
                service,
                "requireBranchesEditable",
                before,
                after,
                touched,
                docs,
                year,
                1L,
                20L,
                LocalDate.of(2026, 12, 13));
        assertThat(touched).containsExactly(first.getDocKey());
        assertThat(first.getStatus()).isEqualTo(EduClassDocStatus.APPROVED);
        for (var status : List.of(EduClassDocStatus.REVIEW, EduClassDocStatus.APPROVED)) {
            dossier.changeStatus(status, "[]", "[]", 10L);
            assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                            service,
                            "requireBranchesEditable",
                            before,
                            after,
                            touched,
                            docs,
                            year,
                            1L,
                            20L,
                            LocalDate.of(2026, 12, 13)))
                    .extracting(ex -> ((GlobalException) ex).getApiCode())
                    .isEqualTo(ApiCode.EDUCATION_CALENDAR_INVALID);
        }
    }

    @Test
    void openDayExtensionAllowsEditingStartedWeekAndBranchOnlyForItsTheme() {
        var mapper = new tools.jackson.databind.ObjectMapper();
        ReflectionTestUtils.setField(service, "objectMapper", mapper);
        var dossier = EduClassDoc.create("ds_1_31", EduClassDoc.DOSSIER, 1L, 20L, 31L, null, 10L);
        String history = """
                [{"action":"extend","deadline":"2026-12-17"},{"action":"extend","deadline":"2026-12-21"}]
                """;
        dossier.changeHistory(history, 10L);
        var today = LocalDate.of(2026, 12, 20);
        var before = mapper.createObjectNode();
        var branch = before.putArray("branches").addObject();
        branch.put("key", "b")
                .put("themeId", 31L)
                .put("startDate", "2026-12-14")
                .put("name", "Cũ");
        var after = mapper.createObjectNode();
        after.putArray("branches").add(branch.deepCopy().put("name", "Mới").put("endDate", "2026-12-25"));
        var docs = List.of(dossier);
        var year = mock(com.carenest.dto.organization.SchoolYearDetailResponse.class);
        ReflectionTestUtils.invokeMethod(
                service, "requireBranchesEditable", before, after, Set.of(), docs, year, 1L, 20L, today);
        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                        service,
                        "requireBranchesEditable",
                        before,
                        after,
                        Set.of(),
                        docs,
                        year,
                        1L,
                        20L,
                        today.plusDays(1)))
                .isInstanceOf(GlobalException.class);
        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                        service,
                        "requireBranchesEditable",
                        before,
                        mapper.createObjectNode(),
                        Set.of(),
                        docs,
                        year,
                        1L,
                        20L,
                        today))
                .isInstanceOf(GlobalException.class);
        branch.put("themeId", 32L);
        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(
                        service, "requireBranchesEditable", before, after, Set.of(), docs, year, 1L, 20L, today))
                .isInstanceOf(GlobalException.class);
        for (var status : List.of(EduClassDocStatus.REVIEW, EduClassDocStatus.APPROVED)) {
            dossier.changeStatus(status, "[]", history, 10L);
            assertThat(ReflectionTestUtils.<Boolean>invokeMethod(service, "hasOpenExtension", dossier, today))
                    .isFalse();
        }
    }

    @Test
    void branchNameDatesAndDeletionLockOnStoredStartButNotesStayAvailable() {
        var mapper = new tools.jackson.databind.ObjectMapper();
        var before = mapper.createObjectNode();
        var branch = before.putArray("branches").addObject();
        branch.put("key", "b")
                .put("themeId", 31L)
                .put("name", "Gia đình")
                .put("startDate", "2026-12-14")
                .put("endDate", "2026-12-25");
        var start = LocalDate.of(2026, 12, 14);
        for (String field : List.of("name", "startDate", "endDate")) {
            var after = mapper.createObjectNode();
            after.putArray("branches").add(branch.deepCopy().put(field, field.equals("name") ? "Mới" : "2027-01-04"));
            checkBranchEdit(before, after, start.minusDays(1));
            for (var date : List.of(start, start.plusDays(5), start.plusDays(7), start.plusDays(12))) {
                assertThatThrownBy(() -> checkBranchEdit(before, after, date))
                        .extracting(ex -> ((GlobalException) ex).getApiCode())
                        .isEqualTo(ApiCode.EDUCATION_CALENDAR_INVALID);
            }
        }
        var notes = mapper.createObjectNode();
        notes.putArray("branches").add(branch.deepCopy().put("note", "Ghi chú"));
        checkBranchEdit(before, notes, start);
        var removed = mapper.createObjectNode();
        removed.putArray("branches");
        checkBranchEdit(before, removed, start.minusDays(1));
        for (var date : List.of(start, start.plusDays(5), start.plusDays(12))) {
            assertThatThrownBy(() -> checkBranchEdit(before, removed, date))
                    .extracting(ex -> ((GlobalException) ex).getApiCode())
                    .isEqualTo(ApiCode.EDUCATION_CALENDAR_INVALID);
        }
    }

    private void checkBranchEdit(
            tools.jackson.databind.node.ObjectNode before,
            tools.jackson.databind.node.ObjectNode after,
            LocalDate today) {
        ReflectionTestUtils.invokeMethod(
                service, "requireBranchesEditable", before, after, Set.of(), List.of(), null, 1L, 20L, today);
    }

    private void assertDraftMemberEditable(EduClassDoc member, EduClassDoc root) {
        assertThat((boolean) ReflectionTestUtils.invokeMethod(service, "memberEditable", member, root, List.of(root)))
                .isTrue();
        ReflectionTestUtils.invokeMethod(service, "requireRootEditable", root);

        for (EduClassDocStatus status : List.of(EduClassDocStatus.REVIEW, EduClassDocStatus.APPROVED)) {
            root.changeStatus(status, "[]", "[]", 10L);
            assertThat((boolean)
                            ReflectionTestUtils.invokeMethod(service, "memberEditable", member, root, List.of(root)))
                    .isFalse();
            assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "requireRootEditable", root))
                    .isInstanceOfSatisfying(
                            GlobalException.class,
                            error -> assertThat(error.getApiCode()).isEqualTo(ApiCode.CLASS_DOC_LOCKED));
        }
    }

    // EDU-110 (11): người soạn hồ sơ lớp theo policy; GV soạn ⇒ giữ luật GV phụ trách chính của lớp
    private void teacherAuthorsBranch() {
        when(eduWorkflowService.loadPolicy(EduClassDoc.BRANCH))
                .thenReturn(new EduWorkflowPolicy.RolePolicy(
                        List.of(EduWorkflowPolicy.Role.TEACHER),
                        List.of(EduWorkflowPolicy.Role.TEAM_LEADER, EduWorkflowPolicy.Role.VICE_PRINCIPAL)));
    }

    private static EduPlan plan(EduPlanLevel level) {
        EduPlan plan = mock(EduPlan.class);
        when(plan.getPlanLevel()).thenReturn(level);
        return plan;
    }
}
