package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.carenest.dto.eduplan.CurriculumRef;
import com.carenest.dto.eduplan.YearPlanDetailResponse;
import com.carenest.dto.eduplan.YearPlanEditRequest;
import com.carenest.dto.eduplan.YearPlanRequest;
import com.carenest.dto.organization.AgeGroupDetailResponse;
import com.carenest.entity.eduplan.EduPlan;
import com.carenest.entity.eduplan.EduPlanEvent;
import com.carenest.entity.eduplan.EduSettings;
import com.carenest.entity.eduplan.EduTeamPlan;
import com.carenest.exception.GlobalException;
import com.carenest.repository.eduplan.EduPlanEventRepository;
import com.carenest.repository.eduplan.EduPlanRepository;
import com.carenest.repository.eduplan.EduSettingsRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.EduPlanAccessPolicy;
import com.carenest.service.eduplan.EduCurriculumService;
import com.carenest.service.eduplan.EduWorkflowService;
import com.carenest.service.organization.AgeGroupService;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.EduGoalRowKind;
import com.carenest.utils.enums.EduPlanLevel;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class EduYearPlanEditingTest {
    @Mock
    private EduPlanRepository yearPlanRepository;

    @Mock
    private EduPlanEventRepository eventRepository;

    @Mock
    private EduSettingsRepository settingsRepository;

    @Mock
    private EduPlanAccessPolicy accessPolicy;

    @Mock
    private EduWorkflowService eduWorkflowService;

    @Mock
    private EduCurriculumService curriculumService;

    @Mock
    private AgeGroupService ageGroupService;

    @Mock
    private SchoolYearService schoolYearService;

    @Mock
    private EduPlanTimeLock timeLock;

    @Mock
    private Clock clock;

    @InjectMocks
    private EduYearPlanServiceImpl service;

    private static final Instant NOW = Instant.parse("2026-11-29T03:00:00Z");
    private final CurrentUser leader =
            new CurrentUser(7L, "", "leader", "Tổ trưởng", "", Set.of(CareNestRole.TEAM_LEADER));

    @Test
    void schoolYearPlanEditIsNotLockedToCreator() throws Exception {
        // EDU-07 (Tiền 25/11/2026): bỏ kiểm tra người tạo; quyền soạn kiểm bằng isEditor ở nơi gọi
        assertThat(Arrays.stream(EduYearPlanServiceImpl.class.getDeclaredMethods())
                        .map(java.lang.reflect.Method::getName))
                .doesNotContain("requireDesignatedAuthor", "isOwner");
        assertThat(ApiCode.YEAR_PLAN_EDIT_FORBIDDEN.name()).isNotBlank();
    }

    @Test
    void ministryLinksMatchBothMonthsOfTheAgeGroupInThePlanYear() {
        EduPlan plan = EduPlan.createDraft(EduPlanLevel.SCHOOL_YEAR, "YEAR", 1L, 2L, "Năm học", "", 7L, "TT", NOW);
        var group =
                new AgeGroupDetailResponse(2L, "ag-2", "Nhà trẻ", "Nhà trẻ", (short) 3, 24, 36, List.of(), 0, 25, "");
        var domains = List.of(new YearPlanRequest.Domain(
                1L, List.of(new YearPlanRequest.Row(null, "goal", "Mục tiêu", List.of(), 41L))));
        when(ageGroupService.getYearAgeGroups(1L)).thenReturn(List.of(group));
        when(curriculumService.findRefs(EduGoalRowKind.GOAL, Set.of(41L)))
                .thenReturn(
                        Map.of(41L, new CurriculumRef(41L, (short) 24, (short) 36, "Mục tiêu", null)),
                        Map.of(41L, new CurriculumRef(41L, (short) 25, (short) 36, "Mục tiêu", null)),
                        Map.of(41L, new CurriculumRef(41L, (short) 24, (short) 37, "Mục tiêu", null)));

        Map<EduGoalRowKind, Set<Long>> accepted =
                ReflectionTestUtils.invokeMethod(service, "requireCurriculum", plan, domains);
        assertThat(accepted).containsEntry(EduGoalRowKind.GOAL, Set.of(41L));
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(service, "requireCurriculum", plan, domains))
                    .isInstanceOfSatisfying(
                            GlobalException.class,
                            error -> assertThat(error.getApiCode()).isEqualTo(ApiCode.CURRICULUM_GOAL_INVALID));
        }
    }

    @Test
    void leaderCanDeleteTheirOwnAdjustmentBeforeItReceivesAReplacementAnnualSource() {
        EduTeamPlan plan = manualAdjustment();
        when(clock.instant()).thenReturn(NOW);
        assertThat(permissions(plan).canDelete()).isTrue();

        service.deleteYearPlan(leader, plan.getId(), edit(plan));

        assertThat(plan.isDisabled()).isTrue();
        verify(yearPlanRepository).save(plan);
    }

    @Test
    void receivingReplacementAnnualSourceHidesDeleteAndDeniesDeletionEvenForTheCreator() {
        EduTeamPlan plan = manualAdjustment();
        when(clock.instant()).thenReturn(NOW);
        assertThat(permissions(plan).canDelete()).isTrue();

        plan.changeCurriculumSource(11L, NOW);

        assertThat(plan.getCurriculumSourcePlanId()).isEqualTo(11L);
        assertThat(permissions(plan).canDelete()).isFalse();
        assertThatThrownBy(() -> service.deleteYearPlan(leader, plan.getId(), edit(plan)))
                .isInstanceOfSatisfying(
                        GlobalException.class,
                        error -> assertThat(error.getApiCode()).isEqualTo(ApiCode.FORBIDDEN));
        assertThat(plan.isDisabled()).isFalse();
        verify(yearPlanRepository).findForUpdateById(plan.getId());
        verifyNoMoreInteractions(yearPlanRepository);
    }

    private EduTeamPlan manualAdjustment() {
        EduPlan original = EduPlan.createDraft(EduPlanLevel.TEAM, "TEAM", 1L, 2L, "Tổ", "", 7L, "TT", NOW);
        ReflectionTestUtils.setField(original, "id", 29L);
        original.initializePlanSource(EduPlanLevel.TEAM, 10L, false, null);
        EduTeamPlan plan = (EduTeamPlan) EduPlan.createVersion(original, "TEAM-V2", 7L, "TT", NOW);
        ReflectionTestUtils.setField(plan, "id", 30L);
        var event = EduPlanEvent.of(30L, "CREATE_VERSION", "Tạo phiên bản", 7L, "Tổ trưởng", "TT", "", null, NOW);
        when(eventRepository.findAllByYearPlanIdOrderByOccurredAtAscIdAsc(30L)).thenReturn(List.of(event));
        when(settingsRepository.findForUpdate()).thenReturn(Optional.of(org.mockito.Mockito.mock(EduSettings.class)));
        when(yearPlanRepository.findForUpdateById(30L)).thenReturn(Optional.of(plan));
        when(accessPolicy.canView(leader)).thenReturn(true);
        when(eduWorkflowService.isAuthorEligible(leader, plan.workflowKey(), 1L, 2L, null))
                .thenReturn(true);
        when(schoolYearService.isPlanYearWritable(1L)).thenReturn(true);
        when(timeLock.info(plan)).thenReturn(new EduDeadline.Info(null, null, null, EduDeadline.NORMAL));
        return plan;
    }

    private YearPlanDetailResponse.Permissions permissions(EduTeamPlan plan) {
        return ReflectionTestUtils.invokeMethod(service, "permissionsOf", leader, plan, List.of(plan), plan.getId());
    }

    private YearPlanEditRequest edit(EduTeamPlan plan) {
        return new YearPlanEditRequest(null, plan.getContentRevision(), UUID.randomUUID());
    }
}
