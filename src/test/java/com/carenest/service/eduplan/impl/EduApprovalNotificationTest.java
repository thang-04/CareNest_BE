package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.dto.organization.StaffAssignmentSummaryResponse;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduPlan;
import com.carenest.entity.eduplan.EduPlanEvent;
import com.carenest.repository.eduplan.EduPlanEventRepository;
import com.carenest.repository.eduplan.EduThemeRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.account.AccountService;
import com.carenest.service.eduplan.EduWorkflowService;
import com.carenest.service.eduplan.impl.EduWorkflowPolicy.Role;
import com.carenest.service.notification.NotificationService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.SchoolStructureService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.enums.EduClassDocStatus;
import com.carenest.utils.enums.EduPlanLevel;
import com.carenest.utils.enums.NotificationType;
import com.carenest.utils.enums.StaffRole;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class EduApprovalNotificationTest {
    @Mock
    private NotificationService notifications;

    @Mock
    private EduWorkflowService workflow;

    @Mock
    private SchoolStructureService structure;

    @Mock
    private EduThemeRepository themes;

    @Mock
    private EduPlanEventRepository events;

    @Mock
    private StaffAssignmentService staff;

    @Mock
    private AccountService accounts;

    @Mock
    private ClassroomService classrooms;

    @Spy
    private ObjectMapper mapper = new ObjectMapper();

    @Mock
    private Clock clock;

    @InjectMocks
    private EduClassDocServiceImpl docs;

    @InjectMocks
    private EduYearPlanServiceImpl years;

    @InjectMocks
    private EduWorkflowServiceImpl candidates;

    private final ClassroomInfoResponse cls =
            new ClassroomInfoResponse(6L, "Chồi 1", 1L, 22L, null, null, null, 12L, List.of(), null, null);
    private final CurrentUser actor = new CurrentUser(4L, "", "", "Người duyệt", "", Set.of());
    private final LocalDate today = LocalDate.of(2026, 12, 21);

    @Test
    void eligibleAcademicVicePrincipalReviewsAcrossCampuses() {
        var vp = new StaffAssignmentSummaryResponse(StaffRole.VICE_PRINCIPAL, 2L, null, null, today, null);
        var local = new StaffAssignmentSummaryResponse(StaffRole.VICE_PRINCIPAL, 1L, null, null, today, null);
        when(staff.findActiveEducationReviewerAssignments(today))
                .thenReturn(Map.of(4L, List.of(vp), 5L, List.of(local), 6L, List.of(vp)));
        when(accounts.hasAcademicDuty(5L, today)).thenReturn(false);
        when(accounts.hasAcademicDuty(4L, today)).thenReturn(true);
        when(accounts.hasAcademicDuty(6L, today)).thenReturn(true);
        when(accounts.findActiveUserIds(any())).thenReturn(Set.of(4L, 5L));
        when(classrooms.findClassroomInfo(6L)).thenReturn(Optional.of(cls));
        var policy = new EduWorkflowPolicy.RolePolicy(List.of(Role.TEACHER), List.of(Role.VICE_PRINCIPAL));
        var reviewers = candidates.resolveActiveCandidates(policy, null, null, 6L, today);
        assertThat(reviewers.get(Role.VICE_PRINCIPAL)).containsExactly(4L);
    }

    @Test
    void submitAndAdvanceNotifyOnlyNextReviewers() {
        var root = EduClassDoc.createSemester(6L, 42L, 1, 9L);
        var policy = new EduWorkflowPolicy.RolePolicy(List.of(Role.TEACHER), List.of(Role.VICE_PRINCIPAL));
        when(workflow.evaluateClassDoc(root, cls.ageGroupId(), today))
                .thenReturn(new EduWorkflowPolicy.Evaluation(Role.VICE_PRINCIPAL, List.of(), false, null));
        when(workflow.loadPolicy(root.getKind())).thenReturn(policy);
        when(workflow.resolveActiveCandidates(policy, cls.ageGroupId(), null, cls.id(), today))
                .thenReturn(Map.of(Role.VICE_PRINCIPAL, Set.of(4L, 7L, 9L)));
        when(workflow.getUnionAuthorUserIdsForDossier(root)).thenReturn(Set.of(9L));
        String link = "/education/theme-plans/6?hk=1&plan=42&review=1";
        docs.notifyAfterAction(actor, root, cls, "submit", EduClassDocStatus.REVIEW, "", today);
        docs.notifyAfterAction(actor, root, cls, "approve", EduClassDocStatus.REVIEW, "", today);
        for (var type : List.of(NotificationType.EDU_SUBMITTED, NotificationType.EDU_STEP_APPROVED)) {
            verify(notifications)
                    .notifyUsers(eq(Set.of(7L)), eq(type), anyString(), anyString(), eq(link), eq(false), any());
        }
    }

    @Test
    void dayResultGoesToCurrentSubmitterEvenWhenClockMovesBack() {
        var root = EduClassDoc.create("ds_6_10", "dossier", 6L, 42L, 10L, null, 9L);
        root.updateWorkflowState(EduClassDocStatus.APPROVED, 2, "[]", """
                [{"action":"submit","actorId":9,"round":1,"at":"2026-12-21"},
                 {"action":"submit","actorId":17,"round":2,"at":"2026-08-20"},
                 {"action":"approve","actorId":4,"round":2}]
                """, 1L, null, null, null, 4L);
        String link = "/education/day-plans/6?theme=10&plan=42";
        docs.notifyAfterAction(actor, root, cls, "approve", EduClassDocStatus.APPROVED, "", today);
        docs.notifyAfterAction(actor, root, cls, "reject", EduClassDocStatus.DRAFT, "Bổ sung", today);
        verify(notifications)
                .notifyUsers(
                        eq(Set.of(17L)),
                        eq(NotificationType.EDU_RELEASED),
                        anyString(),
                        anyString(),
                        eq(link),
                        eq(false),
                        any());
        verify(notifications)
                .notifyUsers(
                        eq(Set.of(17L)),
                        eq(NotificationType.EDU_RETURNED),
                        anyString(),
                        contains("Bổ sung"),
                        eq(link),
                        eq(false),
                        any());
    }

    @Test
    void principalPublicationNotifiesAuthorButNeverSelf() {
        for (long author : List.of(4L, 9L)) {
            docs.notifyAfterAction(
                    actor,
                    EduClassDoc.createSemester(6L, 42L, 1, author),
                    cls,
                    "principal_publish",
                    EduClassDocStatus.APPROVED,
                    "",
                    today);
        }
        verify(notifications)
                .notifyUsers(
                        eq(Set.of(9L)),
                        eq(NotificationType.EDU_RELEASED),
                        anyString(),
                        anyString(),
                        eq("/education/theme-plans/6?hk=1&plan=42"),
                        eq(false),
                        any());
        verifyNoMoreInteractions(notifications);
    }

    @ParameterizedTest
    @EnumSource(EduPlanLevel.class)
    void yearAndTeamNotifyOnlyCurrentReviewers(EduPlanLevel level) {
        var plan = mock(EduPlan.class);
        when(plan.getId()).thenReturn(42L);
        when(plan.getPlanLevel()).thenReturn(level);
        when(plan.workflowKey()).thenReturn(level.workflowKey());
        when(clock.instant())
                .thenReturn(today.atStartOfDay(java.time.ZoneOffset.UTC).toInstant());
        when(clock.getZone()).thenReturn(java.time.ZoneOffset.UTC);
        var policy = new EduWorkflowPolicy.RolePolicy(List.of(Role.TEACHER), List.of(Role.VICE_PRINCIPAL));
        when(workflow.evaluateYearPlan(plan, today))
                .thenReturn(new EduWorkflowPolicy.Evaluation(Role.VICE_PRINCIPAL, List.of(), false, null));
        when(workflow.loadPolicy(level.workflowKey())).thenReturn(policy);
        when(workflow.resolveActiveCandidates(policy, plan.getAgeGroupId(), plan.getSchoolYearId(), null, today))
                .thenReturn(Map.of(Role.VICE_PRINCIPAL, Set.of(7L, 9L, 4L)));
        when(workflow.getAuthorUserIdsForYearPlan(42L)).thenReturn(Set.of(9L));
        String link = level == EduPlanLevel.TEAM ? "/education/goals/42" : "/education/school-year-plans/42";
        for (var type : List.of(NotificationType.EDU_SUBMITTED, NotificationType.EDU_STEP_APPROVED)) {
            years.notifyReviewers(plan, actor, type, "");
            verify(notifications)
                    .notifyUsers(eq(Set.of(7L)), eq(type), anyString(), anyString(), eq(link), eq(false), any());
        }
    }

    @ParameterizedTest
    @EnumSource(EduPlanLevel.class)
    void yearAndTeamNotifySenderAndLinkCorrectPlan(EduPlanLevel level) {
        var plan = mock(EduPlan.class);
        when(plan.getId()).thenReturn(42L);
        when(plan.getPlanLevel()).thenReturn(level);
        var submit = mock(EduPlanEvent.class);
        when(submit.getYearPlanId()).thenReturn(42L);
        when(submit.getActorId()).thenReturn(17L);
        when(events.findSubmitsNewestFirst(List.of(42L))).thenReturn(List.of(submit));
        String link = level == EduPlanLevel.TEAM ? "/education/goals/42" : "/education/school-year-plans/42";
        years.notifyAuthor(plan, actor, NotificationType.EDU_RELEASED, "Ban hành", " duyệt", "");
        years.notifyRecipient(plan, 9L, actor, NotificationType.EDU_RELEASED, "Ban hành", " duyệt", "");
        verify(notifications)
                .notifyUsers(
                        eq(Set.of(9L)),
                        eq(NotificationType.EDU_RELEASED),
                        anyString(),
                        anyString(),
                        eq(link),
                        eq(false),
                        any());
        years.notifyRecipient(plan, 4L, actor, NotificationType.EDU_RELEASED, "Ban hành", " duyệt", "");
        verify(notifications)
                .notifyUsers(
                        eq(Set.of(17L)),
                        eq(NotificationType.EDU_RELEASED),
                        anyString(),
                        anyString(),
                        eq(link),
                        eq(false),
                        any());
        verifyNoMoreInteractions(notifications);
    }
}
