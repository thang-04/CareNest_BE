package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.carenest.dto.organization.AgeGroupResponse;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.repository.eduplan.EduClassDocRepository;
import com.carenest.repository.eduplan.EduPlanRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.EduPlanAccessPolicy;
import com.carenest.service.account.AccountService;
import com.carenest.service.eduplan.EduWorkflowService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.SchoolStructureService;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.Permission;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EduBranchViewScopeTest {
    private static final Long YEAR = 17L;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);

    @Mock
    private EduClassDocRepository classDocRepository;

    @Mock
    private EduPlanRepository yearPlanRepository;

    @Mock
    private EduWorkflowService eduWorkflowService;

    @Mock
    private EduPlanAccessPolicy accessPolicy;

    @Mock
    private ClassroomService classroomService;

    @Mock
    private StaffAssignmentService staffAssignmentService;

    @Mock
    private SchoolStructureService schoolStructureService;

    @Mock
    private SchoolYearService schoolYearService;

    @Mock
    private AccountService accountService;

    @Mock
    private Clock clock;

    @InjectMocks
    private EduClassDocServiceImpl service;

    @BeforeEach
    void setUp() {
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(clock.instant()).thenReturn(Instant.parse("2026-11-29T10:00:00Z"));
        when(classroomService.findYearClassrooms(YEAR))
                .thenReturn(List.of(classroom(1L, 1L, 10L), classroom(2L, 2L, 10L), classroom(3L, 2L, 11L)));
        when(schoolStructureService.findAgeGroups())
                .thenReturn(List.of(
                        new AgeGroupResponse(10L, "ag-4", "Nhỡ", "Nhỡ", (short) 1),
                        new AgeGroupResponse(11L, "ag-5", "Lớn", "Lớn", (short) 2)));
    }

    @Test
    void academicVicePrincipalSeesAcrossCampusesAndAgeGroups() {
        var user = user(CareNestRole.VICE_PRINCIPAL);
        when(accessPolicy.canView(user)).thenReturn(true);
        when(accessPolicy.isVicePrincipal(user)).thenReturn(true);
        when(accessPolicy.hasPermission(user, Permission.EDU_ACADEMIC_DUTY)).thenReturn(true);

        var result = service.getBranchView(user, YEAR, null);

        assertThat(result.classes()).extracting(item -> item.id()).containsExactly("1", "2", "3");
        assertThat(result.fixedBranchAgeGroups()).isNull();
        verifyNoInteractions(classDocRepository);
    }

    @Test
    void teamLeaderSeesAllAssignedGroupClassesAndCannotLoadAnotherGroupById() {
        var user = user(CareNestRole.TEACHER);
        when(accessPolicy.canView(user)).thenReturn(true);
        when(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(user.userId(), YEAR, TODAY))
                .thenReturn(Set.of(10L));

        var result = service.getBranchView(user, YEAR, 3L);

        assertThat(result.classes()).extracting(item -> item.id()).containsExactly("1", "2");
        assertThat(result.fixedBranchAgeGroups()).containsExactly("ag-4");
        assertThat(result.branchPlans()).isEmpty();
        verifyNoInteractions(classDocRepository);
    }

    @Test
    void selectingAnotherClassInTheAssignedGroupLoadsOnlyItsSchedule() {
        var user = user(CareNestRole.TEACHER);
        when(accessPolicy.canView(user)).thenReturn(true);
        when(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(user.userId(), YEAR, TODAY))
                .thenReturn(Set.of(10L));

        var result = service.getBranchView(user, YEAR, 2L);

        assertThat(result.classes()).extracting(item -> item.id()).containsExactly("1", "2");
        verify(classDocRepository).findAllByClassroomIdInOrderByIdAsc(List.of(2L));
    }

    @Test
    void teamLeaderAlsoSeesOwnClassOfAnotherAgeGroup() {
        // EDU-98 (Tiền 30/11/2026): Tổ trưởng nhóm Nhỡ dạy lớp 3 (nhóm Lớn) vẫn thấy lớp mình, nhóm cố định gồm cả nhóm
        // Lớn
        var user = user(CareNestRole.TEACHER);
        when(accessPolicy.canView(user)).thenReturn(true);
        when(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(user.userId(), YEAR, TODAY))
                .thenReturn(Set.of(10L));
        when(staffAssignmentService.findCurrentTeacherClassroomIds(user.userId(), TODAY))
                .thenReturn(Set.of(3L));

        var result = service.getBranchView(user, YEAR, null);

        assertThat(result.classes()).extracting(item -> item.id()).containsExactly("1", "2", "3");
        assertThat(result.fixedBranchAgeGroups()).containsExactly("ag-4", "ag-5");
    }

    private static CurrentUser user(CareNestRole role) {
        return new CurrentUser(7L, "kc-7", "user", "Người xem", null, Set.of(role));
    }

    private static ClassroomInfoResponse classroom(Long id, Long campus, Long ageGroup) {
        return new ClassroomInfoResponse(
                id, "Lớp " + id, campus, YEAR, null, null, null, ageGroup, List.of(), null, null);
    }
}
