package com.carenest.service.account.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.carenest.dto.account.CarryOverPermissionOverridesRequest;
import com.carenest.dto.account.UpdatePermissionOverridesRequest;
import com.carenest.dto.account.UpdatePermissionOverridesRequest.OverrideItem;
import com.carenest.dto.account.UpdateRolePermissionsRequest;
import com.carenest.dto.account.UserPermissionOverridesResponse;
import com.carenest.dto.organization.SchoolYearDetailResponse;
import com.carenest.entity.account.PermissionChangeLog;
import com.carenest.entity.account.RolePermission;
import com.carenest.entity.account.UserAccount;
import com.carenest.entity.account.UserPermissionOverride;
import com.carenest.exception.GlobalException;
import com.carenest.integration.keycloak.IdentityProviderClient;
import com.carenest.integration.keycloak.IdentityProviderException;
import com.carenest.mapper.account.PermissionMapper;
import com.carenest.repository.account.PermissionChangeLogRepository;
import com.carenest.repository.account.RolePermissionRepository;
import com.carenest.repository.account.UserAccountRepository;
import com.carenest.repository.account.UserPermissionOverrideRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.TestPermissions;
import com.carenest.security.authorization.TeamLeaderAssignmentChecker;
import com.carenest.service.organization.CampusService;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CampusStatus;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.IdentityProviderErrorReason;
import com.carenest.utils.enums.Permission;
import com.carenest.utils.enums.PermissionEffect;
import com.carenest.utils.enums.PermissionScope;
import com.carenest.utils.enums.PermissionState;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class PermissionServiceImplTest {

    private static final Long PRINCIPAL_ID = 1L;
    private static final Long TEACHER_ID = 20L;
    private static final Long VICE_PRINCIPAL_ID = 30L;

    @Mock
    private RolePermissionRepository rolePermissionRepository;

    @Mock
    private UserPermissionOverrideRepository userPermissionOverrideRepository;

    @Mock
    private PermissionChangeLogRepository permissionChangeLogRepository;

    @Mock
    private UserAccountRepository userAccountRepository;

    @Mock
    private IdentityProviderClient identityProviderClient;

    @Mock
    private TeamLeaderAssignmentChecker teamLeaderAssignmentChecker;

    @Mock
    private CampusService campusService;

    @Mock
    private SchoolYearService schoolYearService;

    @Mock
    private PermissionYearExpiry yearExpiry;

    private PermissionServiceImpl permissionService;

    private final CurrentUser principal = TestPermissions.userWithDefaults(PRINCIPAL_ID, CareNestRole.PRINCIPAL);

    @BeforeEach
    void setUp() {
        permissionService = new PermissionServiceImpl(
                rolePermissionRepository,
                userPermissionOverrideRepository,
                permissionChangeLogRepository,
                userAccountRepository,
                identityProviderClient,
                new PermissionMapper(),
                new TransactionTemplate(mock(PlatformTransactionManager.class)),
                teamLeaderAssignmentChecker,
                eduPlanAccessPolicy,
                workflowSync,
                java.time.Clock.systemUTC(),
                campusService,
                schoolYearService,
                yearExpiry);
    }

    @Mock
    private com.carenest.security.authorization.EduPlanAccessPolicy eduPlanAccessPolicy;

    @Mock
    private com.carenest.service.account.RoleMatrixWorkflowSync workflowSync;

    private static final com.carenest.dto.account.EduWorkflowIssuesResponse NO_ISSUES =
            new com.carenest.dto.account.EduWorkflowIssuesResponse(List.of());

    private static com.carenest.dto.account.BulkUpdateRolePermissionsRequest bulk(
            com.carenest.dto.account.BulkUpdateRolePermissionsRequest.RoleItem... items) {
        return new com.carenest.dto.account.BulkUpdateRolePermissionsRequest("EDU-110 thử", List.of(items));
    }

    private static com.carenest.dto.account.BulkUpdateRolePermissionsRequest.RoleItem item(
            CareNestRole role, Permission... permissions) {
        return new com.carenest.dto.account.BulkUpdateRolePermissionsRequest.RoleItem(role, List.of(permissions));
    }

    @Test
    void teacherProfileGrantCannotUseSchoolOrPinnedScope() {
        givenTarget(TEACHER_ID, "TEACHER");
        for (var item : List.of(
                new OverrideItem(Permission.CHILD_PROFILE_EDIT, PermissionEffect.GRANT, PermissionScope.SCHOOL),
                new OverrideItem(Permission.CHILD_PROFILE_EDIT, PermissionEffect.GRANT, PermissionScope.CAMPUS, 10L))) {
            assertThatThrownBy(() -> permissionService.updatePermissionOverrides(
                            principal, TEACHER_ID, new UpdatePermissionOverridesRequest(List.of(item), "Test")))
                    .extracting("apiCode")
                    .isEqualTo(ApiCode.PERMISSION_SCOPE_NOT_ALLOWED);
        }
    }

    @Test
    @DisplayName("EDU-110 BR2.1: HT chỉ cấu hình được 8 mã soạn/duyệt, mã khác ⇒ 1118")
    void principalOnlyEduCodes() {
        assertThatThrownBy(() -> permissionService.updateRolePermissionsBulk(
                        principal, bulk(item(CareNestRole.PRINCIPAL, Permission.CHILD_ENROLL))))
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSION_NOT_CONFIGURABLE_FOR_ROLE);
        assertThatThrownBy(() -> permissionService.updateRolePermissionsBulk(
                        principal, bulk(item(CareNestRole.TEACHER, Permission.EDU_THEME_PLAN_APPROVE))))
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSION_NOT_CONFIGURABLE_FOR_ROLE);
        verifyNoInteractions(rolePermissionRepository, permissionChangeLogRepository, workflowSync);
    }

    @Test
    @DisplayName("EDU-110 BR2.4: một vai trò lặp trong lần lưu ⇒ 400")
    void duplicateRoleRejected() {
        assertThatThrownBy(() -> permissionService.updateRolePermissionsBulk(
                        principal, bulk(item(CareNestRole.TEACHER), item(CareNestRole.TEACHER))))
                .extracting("apiCode")
                .isEqualTo(ApiCode.INVALID_REQUEST_DATA);
        verifyNoInteractions(rolePermissionRepository, workflowSync);
    }

    @Test
    @DisplayName("EDU-110 BR2.2: đổi mã EDU khi không phải HT hiệu lực ⇒ 7201, không ghi")
    void eduChangeNeedsActivePrincipal() {
        given(eduPlanAccessPolicy.canConfigureWorkflow(principal)).willReturn(false);
        assertThatThrownBy(() -> permissionService.updateRolePermissionsBulk(
                        principal, bulk(item(CareNestRole.TEAM_LEADER, Permission.EDU_THEME_PLAN_APPROVE))))
                .extracting("apiCode")
                .isEqualTo(ApiCode.EDU_CONFIG_FORBIDDEN);
        verify(rolePermissionRepository, never()).saveAll(any());
        verifyNoInteractions(workflowSync, permissionChangeLogRepository);
    }

    @Test
    @DisplayName("EDU-110 BR1.x: ma trận sau khi áp vi phạm ⇒ 7202 kèm issues, không ghi gì")
    void ruleViolationReturnsIssues() {
        var issues = new com.carenest.dto.account.EduWorkflowIssuesResponse(List.of(
                new com.carenest.dto.account.EduWorkflowIssuesResponse.Issue("THEME_PLAN", "NO_REVIEWER", List.of())));
        given(eduPlanAccessPolicy.canConfigureWorkflow(principal)).willReturn(true);
        given(workflowSync.validate(any())).willReturn(issues);
        assertThatThrownBy(() -> permissionService.updateRolePermissionsBulk(
                        principal, bulk(item(CareNestRole.TEAM_LEADER, Permission.EDU_THEME_PLAN_APPROVE))))
                .isInstanceOf(GlobalException.class)
                .satisfies(ex -> {
                    assertThat(ex).extracting("apiCode").isEqualTo(ApiCode.SIGNERS_INVALID);
                    assertThat(ex).extracting("data").isEqualTo(issues);
                });
        verify(workflowSync).lockWorkflowSettings();
        verify(workflowSync, never()).apply(any(), any(), any());
        verify(rolePermissionRepository, never()).saveAll(any());
    }

    @Test
    @DisplayName("EDU-110 WF1: lưu nhiều vai trò hợp lệ ghi ô tick + lịch sử từng vai trò rồi suy chuỗi")
    void validBulkWritesRowsAndAppliesPolicy() {
        given(eduPlanAccessPolicy.canConfigureWorkflow(principal)).willReturn(true);
        given(workflowSync.validate(any())).willReturn(NO_ISSUES);
        given(rolePermissionRepository.findByRole(any())).willReturn(List.of());

        permissionService.updateRolePermissionsBulk(
                principal,
                bulk(
                        item(CareNestRole.PRINCIPAL, Permission.EDU_THEME_PLAN_APPROVE),
                        item(CareNestRole.TEAM_LEADER, Permission.EDU_THEME_PLAN_APPROVE)));

        verify(rolePermissionRepository, org.mockito.Mockito.times(2)).saveAll(any());
        verify(permissionChangeLogRepository, org.mockito.Mockito.times(2)).saveAll(any());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<java.util.Map<CareNestRole, java.util.Set<Permission>>> matrix =
                ArgumentCaptor.forClass(java.util.Map.class);
        verify(workflowSync).apply(matrix.capture(), eq(PRINCIPAL_ID), any());
        assertThat(matrix.getValue().get(CareNestRole.TEAM_LEADER)).containsExactly(Permission.EDU_THEME_PLAN_APPROVE);
    }

    @Test
    @DisplayName("EDU-110: đổi mã ngoài EDU không cần quyền cấu hình chuỗi và không đụng policy")
    void nonEduChangeSkipsWorkflow() {
        permissionService.updateRolePermissionsBulk(principal, bulk(item(CareNestRole.TEACHER)));
        verifyNoInteractions(workflowSync, eduPlanAccessPolicy);
    }

    @Test
    @DisplayName("EDU-110 BR5.1: ngoại lệ theo người cho mã soạn/duyệt ⇒ 1120")
    void eduOverrideRejected() {
        givenTarget(TEACHER_ID, "TEACHER");
        var request = new UpdatePermissionOverridesRequest(
                List.of(new OverrideItem(Permission.EDU_THEME_PLAN_EDIT, PermissionEffect.GRANT, null)), "thử");
        assertThatThrownBy(() -> permissionService.updatePermissionOverrides(principal, TEACHER_ID, request))
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSIONS_NOT_OVERRIDABLE);
        verify(userPermissionOverrideRepository, never()).saveAll(any());
    }

    @Test
    @DisplayName("AUTH-11: không sửa được ma trận của role cố định")
    void fixedRoleMatrixCannotBeChanged() {
        for (CareNestRole fixedRole : List.of(CareNestRole.PARENT, CareNestRole.ADMIN)) {
            assertThatThrownBy(() -> permissionService.updateRolePermissions(
                            principal, fixedRole, new UpdateRolePermissionsRequest(List.of(), "thử")))
                    .isInstanceOf(GlobalException.class)
                    .extracting("apiCode")
                    .isEqualTo(ApiCode.ROLE_PERMISSIONS_FIXED);
        }
        verifyNoInteractions(rolePermissionRepository, permissionChangeLogRepository);
    }

    @Test
    @DisplayName("AUTH-11: không gán được PERMISSION_MANAGE cho giáo viên")
    void nonConfigurablePermissionIsRejected() {
        assertThatThrownBy(() -> permissionService.updateRolePermissions(
                        principal,
                        CareNestRole.TEACHER,
                        new UpdateRolePermissionsRequest(List.of(Permission.PERMISSION_MANAGE), "leo quyền")))
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSION_NOT_CONFIGURABLE_FOR_ROLE);
        verifyNoInteractions(rolePermissionRepository, permissionChangeLogRepository);
    }

    @Test
    @DisplayName("AUTH-14: tắt quyền của role xóa ô ma trận và ghi lịch sử ON→OFF kèm lý do")
    void turningOffRolePermissionRemovesRowAndWritesHistory() {
        RolePermission teacherChildView = RolePermission.create(CareNestRole.TEACHER, "CHILD_PROFILE_VIEW", null);
        given(rolePermissionRepository.findByRole(CareNestRole.TEACHER))
                .willReturn(List.of(teacherChildView), List.of());

        var response = permissionService.updateRolePermissions(
                principal, CareNestRole.TEACHER, new UpdateRolePermissionsRequest(List.of(), "Giảm quyền thử nghiệm"));

        verify(rolePermissionRepository).deleteAll(List.of(teacherChildView));
        List<PermissionChangeLog> logs = capturedLogs();
        assertThat(logs).singleElement().satisfies(log -> {
            assertThat(log.getTargetRole()).isEqualTo(CareNestRole.TEACHER);
            assertThat(log.getPermissionCode()).isEqualTo("CHILD_PROFILE_VIEW");
            assertThat(log.getBeforeState()).isEqualTo(PermissionState.ON);
            assertThat(log.getAfterState()).isEqualTo(PermissionState.OFF);
            assertThat(log.getActorUserId()).isEqualTo(PRINCIPAL_ID);
            assertThat(log.getReason()).isEqualTo("Giảm quyền thử nghiệm");
        });
        assertThat(response.permissions()).containsExactly(Permission.ASSESSMENT_VIEW);
        assertThat(response.editable()).isTrue();
    }

    @Test
    @DisplayName("AUTH-23: ma trận TEAM_LEADER có các quyền điểm danh và đánh giá được cấu hình")
    void teamLeaderColumnExposesModulePermissions() {
        given(rolePermissionRepository.findAll()).willReturn(List.of());

        assertThat(permissionService.getRolePermissions())
                .filteredOn(role -> role.role() == CareNestRole.TEAM_LEADER)
                .singleElement()
                .satisfies(role -> {
                    assertThat(role.editable()).isTrue();
                    assertThat(role.configurablePermissions())
                            .contains(
                                    Permission.ATTENDANCE_VIEW,
                                    Permission.ATTENDANCE_RECORD,
                                    Permission.DAILY_HEALTH_RECORD,
                                    Permission.PICKUP_RECORD,
                                    Permission.ASSESSMENT_RECORD,
                                    Permission.ASSESSMENT_CONFIRM)
                            // AUTH-20: tổ trưởng luôn xem đánh giá, không bật/tắt trong ma trận
                            .doesNotContain(Permission.ASSESSMENT_VIEW);
                    assertThat(role.permissions()).containsExactly(Permission.ASSESSMENT_VIEW);
                });
        assertThatThrownBy(() -> permissionService.updateRolePermissions(
                        principal,
                        CareNestRole.TEAM_LEADER,
                        new UpdateRolePermissionsRequest(List.of(Permission.CHILD_PROFILE_VIEW), "thử")))
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSION_NOT_CONFIGURABLE_FOR_ROLE);
    }

    @Test
    @DisplayName("AUTH-23: GV đang là tổ trưởng có thêm TEAM_LEADER trong role tính quyền khi xem ngoại lệ")
    void activeTeamLeaderTargetIncludesTeamLeaderColumn() {
        givenTarget(TEACHER_ID, "TEACHER");
        given(teamLeaderAssignmentChecker.isActiveTeamLeader(TEACHER_ID, java.util.EnumSet.of(CareNestRole.TEACHER)))
                .willReturn(true);
        given(rolePermissionRepository.findByRoleIn(any())).willReturn(List.of());
        given(userPermissionOverrideRepository.findEffectiveByUserId(eq(TEACHER_ID), any()))
                .willReturn(List.of());

        UserPermissionOverridesResponse response = permissionService.getPermissionOverrides(TEACHER_ID);

        assertThat(response.roles()).containsExactly(CareNestRole.TEACHER, CareNestRole.TEAM_LEADER);
    }

    @Test
    @DisplayName("AUTH-12: không tự sửa ngoại lệ quyền của chính mình")
    void cannotOverrideOwnPermissions() {
        assertThatThrownBy(() -> permissionService.updatePermissionOverrides(principal, PRINCIPAL_ID, revoke()))
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(ApiCode.CANNOT_CHANGE_OWN_PERMISSIONS);
        verifyNoInteractions(userAccountRepository, identityProviderClient, userPermissionOverrideRepository);
    }

    @Test
    @DisplayName("AUTH-11: tài khoản PRINCIPAL hoặc chỉ là phụ huynh không có ngoại lệ")
    void privilegedOrNonConfigurableTargetIsRejected() {
        givenTarget(TEACHER_ID, "PRINCIPAL", "default-roles-carenest");
        assertThatThrownBy(() -> permissionService.updatePermissionOverrides(principal, TEACHER_ID, revoke()))
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSIONS_NOT_OVERRIDABLE);

        givenTarget(TEACHER_ID, "PARENT");
        assertThatThrownBy(() -> permissionService.updatePermissionOverrides(principal, TEACHER_ID, revoke()))
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSIONS_NOT_OVERRIDABLE);
        verify(userPermissionOverrideRepository, never()).saveAll(any());
    }

    @Test
    @DisplayName("AUTH-10: thu hồi quyền của một giáo viên lưu ngoại lệ, ghi lịch sử INHERIT→REVOKE")
    void revokingTeacherPermissionSavesOverrideAndHistory() {
        givenTarget(TEACHER_ID, "TEACHER");
        given(userPermissionOverrideRepository.findByUserId(TEACHER_ID)).willReturn(List.of());
        given(userPermissionOverrideRepository.findEffectiveByUserId(eq(TEACHER_ID), any()))
                .willReturn(List.of(UserPermissionOverride.create(
                        TEACHER_ID, "CHILD_PROFILE_VIEW", PermissionEffect.REVOKE, "x", 1L)));
        given(schoolYearService.getSchoolYears(principal, SchoolYearStatus.ACTIVE))
                .willReturn(List.of(activeYear(7L)));
        given(rolePermissionRepository.findByRoleIn(any()))
                .willReturn(List.of(RolePermission.create(CareNestRole.TEACHER, "CHILD_PROFILE_VIEW", null)));

        UserPermissionOverridesResponse response =
                permissionService.updatePermissionOverrides(principal, TEACHER_ID, revoke());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserPermissionOverride>> saved = ArgumentCaptor.forClass(List.class);
        verify(userPermissionOverrideRepository).saveAll(saved.capture());
        assertThat(saved.getValue()).singleElement().satisfies(override -> {
            assertThat(override.getEffect()).isEqualTo(PermissionEffect.REVOKE);
            assertThat(override.getCreatedBy()).isEqualTo(PRINCIPAL_ID);
            // AUTH-30: giao riêng mới gắn năm đang hoạt động
            assertThat(override.getSchoolYearId()).isEqualTo(7L);
        });
        verify(yearExpiry).expireForUser(TEACHER_ID);
        assertThat(capturedLogs()).singleElement().satisfies(log -> {
            assertThat(log.getTargetUserId()).isEqualTo(TEACHER_ID);
            assertThat(log.getBeforeState()).isEqualTo(PermissionState.INHERIT);
            assertThat(log.getAfterState()).isEqualTo(PermissionState.REVOKE);
        });
        assertThat(response.effectivePermissions()).containsExactly(Permission.ASSESSMENT_VIEW);
        assertThat(response.overrides()).hasSize(1);
    }

    @Test
    @DisplayName(
            "AUTH-30: giữ cho năm mới ⇒ chuyển mọi dòng sang năm sắp tới, lịch sử cùng trạng thái, lý do ghi năm đích")
    void carryOverMovesRowsToNextYearAndLogsSameState() {
        givenTarget(VICE_PRINCIPAL_ID, "VICE_PRINCIPAL");
        given(schoolYearService.findNextPlannedYear()).willReturn(nextYear(8L, true));
        UserPermissionOverride grant = UserPermissionOverride.create(
                VICE_PRINCIPAL_ID, "MENU_MANAGE", PermissionEffect.GRANT, PermissionScope.SCHOOL, "x", 1L);
        grant.assignSchoolYear(7L);
        UserPermissionOverride alreadyNext = UserPermissionOverride.create(
                VICE_PRINCIPAL_ID, "STOCK_MANAGE", PermissionEffect.GRANT, PermissionScope.CAMPUS, "x", 1L);
        alreadyNext.assignSchoolYear(8L);
        given(userPermissionOverrideRepository.findByUserId(VICE_PRINCIPAL_ID)).willReturn(List.of(grant, alreadyNext));
        given(userPermissionOverrideRepository.findEffectiveByUserId(eq(VICE_PRINCIPAL_ID), any()))
                .willReturn(List.of(grant, alreadyNext));

        permissionService.carryOverPermissionOverrides(
                principal, VICE_PRINCIPAL_ID, new CarryOverPermissionOverridesRequest("Vẫn phụ trách"));

        assertThat(grant.getSchoolYearId()).isEqualTo(8L);
        assertThat(capturedLogs()).singleElement().satisfies(log -> {
            assertThat(log.getBeforeState()).isEqualTo(PermissionState.GRANT);
            assertThat(log.getAfterState()).isEqualTo(PermissionState.GRANT);
            assertThat(log.getBeforeScope()).isEqualTo(PermissionScope.SCHOOL);
            assertThat(log.getAfterScope()).isEqualTo(PermissionScope.SCHOOL);
            assertThat(log.getReason()).isEqualTo("Giữ cho năm học 2027-2028: Vẫn phụ trách");
        });
        verify(yearExpiry).expireForUser(VICE_PRINCIPAL_ID);
    }

    @Test
    @DisplayName("AUTH-30: chưa tới ngày chuẩn bị ⇒ từ chối, dữ liệu không đổi")
    void carryOverBeforePrepDateIsRejected() {
        givenTarget(VICE_PRINCIPAL_ID, "VICE_PRINCIPAL");
        given(schoolYearService.findNextPlannedYear()).willReturn(nextYear(8L, false));

        assertThatThrownBy(() -> permissionService.carryOverPermissionOverrides(
                        principal, VICE_PRINCIPAL_ID, new CarryOverPermissionOverridesRequest("x")))
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(ApiCode.SCHOOL_YEAR_NOT_PREPARING);
        verify(userPermissionOverrideRepository, never()).saveAll(any());
    }

    @Test
    @DisplayName("AUTH-30: không có năm sắp tới ⇒ không tìm thấy năm học")
    void carryOverWithoutNextYearIsRejected() {
        givenTarget(VICE_PRINCIPAL_ID, "VICE_PRINCIPAL");
        given(schoolYearService.findNextPlannedYear()).willReturn(null);

        assertThatThrownBy(() -> permissionService.carryOverPermissionOverrides(
                        principal, VICE_PRINCIPAL_ID, new CarryOverPermissionOverridesRequest("x")))
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(ApiCode.SCHOOL_YEAR_NOT_FOUND);
    }

    private static SchoolYearDetailResponse nextYear(Long id, boolean preparing) {
        LocalDate day = LocalDate.of(2027, 9, 1);
        return new SchoolYearDetailResponse(
                id,
                "2027-2028",
                day,
                day.plusYears(1),
                day,
                day,
                day,
                day,
                SchoolYearStatus.PLANNED,
                0L,
                null,
                null,
                null,
                null,
                null,
                null,
                day.minusMonths(1),
                preparing);
    }

    private static SchoolYearDetailResponse activeYear(Long id) {
        LocalDate day = LocalDate.of(2026, 9, 1);
        return new SchoolYearDetailResponse(
                id,
                "2026-2027",
                day,
                day.plusYears(1),
                day,
                day,
                day,
                day,
                SchoolYearStatus.ACTIVE,
                0L,
                null,
                null,
                null,
                null,
                null,
                null,
                day,
                false);
    }

    @Test
    void duplicatePermissionInOverridesIsRejected() {
        givenTarget(TEACHER_ID, "TEACHER");
        var request = new UpdatePermissionOverridesRequest(
                List.of(
                        new OverrideItem(Permission.CHILD_PROFILE_VIEW, PermissionEffect.GRANT, null),
                        new OverrideItem(Permission.CHILD_PROFILE_VIEW, PermissionEffect.REVOKE, null)),
                "trùng");

        assertThatThrownBy(() -> permissionService.updatePermissionOverrides(principal, TEACHER_ID, request))
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSION_DUPLICATED);
    }

    @Test
    void identityProviderDownReturnsServiceUnavailable() {
        given(userAccountRepository.findById(TEACHER_ID)).willReturn(Optional.of(account(TEACHER_ID)));
        given(identityProviderClient.getRealmRoleNames("kc-" + TEACHER_ID))
                .willThrow(new IdentityProviderException(IdentityProviderErrorReason.UNAVAILABLE, "down", null));

        assertThatThrownBy(() -> permissionService.getPermissionOverrides(TEACHER_ID))
                .extracting("apiCode")
                .isEqualTo(ApiCode.IDENTITY_PROVIDER_UNAVAILABLE);
    }

    @Test
    void unknownTargetReturnsNotFound() {
        given(userAccountRepository.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> permissionService.updatePermissionOverrides(principal, 99L, revoke()))
                .extracting("apiCode")
                .isEqualTo(ApiCode.ACCOUNT_NOT_FOUND);
    }

    @Test
    void changeLogFilterAcceptsOnlyOneTarget() {
        assertThatThrownBy(() -> permissionService.getPermissionChangeLogs(CareNestRole.TEACHER, 5L, 0, 20))
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSION_LOG_FILTER_INVALID);
    }

    @Test
    void changeLogsCarryActorAndTargetNames() {
        PermissionChangeLog row = PermissionChangeLog.forUser(
                UUID.randomUUID(), 1L, 5L, "CHILD_PROFILE_EDIT", PermissionState.OFF, PermissionState.GRANT, "Lý do");
        given(permissionChangeLogRepository.findByTargetUserId(eq(5L), any())).willReturn(new PageImpl<>(List.of(row)));
        UserAccount actor = UserAccount.create("kc-1", "principal", null, "Hiệu trưởng A");
        ReflectionTestUtils.setField(actor, "id", 1L);
        UserAccount target = UserAccount.create("kc-5", "teacher", null, "Giáo viên B");
        ReflectionTestUtils.setField(target, "id", 5L);
        given(userAccountRepository.findAllById(any())).willReturn(List.of(actor, target));

        var item = permissionService
                .getPermissionChangeLogs(null, 5L, 0, 20)
                .items()
                .getFirst();

        assertThat(item.actorName()).isEqualTo("Hiệu trưởng A");
        assertThat(item.targetUserName()).isEqualTo("Giáo viên B");
    }

    @Test
    @DisplayName("AUTH-20: phạm vi cả trường chỉ cho GRANT mã sửa theo mảng")
    void schoolScopeOnlyForGrantOfCampusScopedPermission() {
        givenTarget(VICE_PRINCIPAL_ID, "VICE_PRINCIPAL");
        var notScoped = new UpdatePermissionOverridesRequest(
                List.of(new OverrideItem(
                        Permission.CHILD_PROFILE_VIEW, PermissionEffect.GRANT, PermissionScope.SCHOOL)),
                "sai phạm vi");
        var revokeWithScope = new UpdatePermissionOverridesRequest(
                List.of(new OverrideItem(
                        Permission.MEAL_COUNT_CONFIRM, PermissionEffect.REVOKE, PermissionScope.CAMPUS)),
                "sai phạm vi");

        assertThatThrownBy(() -> permissionService.updatePermissionOverrides(principal, VICE_PRINCIPAL_ID, notScoped))
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSION_SCOPE_NOT_ALLOWED);
        assertThatThrownBy(() ->
                        permissionService.updatePermissionOverrides(principal, VICE_PRINCIPAL_ID, revokeWithScope))
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSION_SCOPE_NOT_ALLOWED);
        verify(userPermissionOverrideRepository, never()).saveAll(any());
    }

    @Test
    @DisplayName("AUTH-20, AUTH-14: nâng phạm vi điểm trường lên cả trường lưu ngoại lệ và ghi lịch sử phạm vi")
    void raisingScopeToSchoolSavesOverrideAndScopeHistory() {
        givenTarget(VICE_PRINCIPAL_ID, "VICE_PRINCIPAL");
        given(userPermissionOverrideRepository.findByUserId(VICE_PRINCIPAL_ID))
                .willReturn(List.of(UserPermissionOverride.create(
                        VICE_PRINCIPAL_ID, "MEAL_COUNT_CONFIRM", PermissionEffect.GRANT, "x", 1L)));
        given(userPermissionOverrideRepository.findEffectiveByUserId(eq(VICE_PRINCIPAL_ID), any()))
                .willReturn(List.of(UserPermissionOverride.create(
                        VICE_PRINCIPAL_ID,
                        "MEAL_COUNT_CONFIRM",
                        PermissionEffect.GRANT,
                        PermissionScope.SCHOOL,
                        "x",
                        1L)));
        given(rolePermissionRepository.findByRoleIn(any()))
                .willReturn(List.of(RolePermission.create(CareNestRole.VICE_PRINCIPAL, "MEAL_COUNT_CONFIRM", null)));
        var request = new UpdatePermissionOverridesRequest(
                List.of(new OverrideItem(
                        Permission.MEAL_COUNT_CONFIRM, PermissionEffect.GRANT, PermissionScope.SCHOOL)),
                "Phụ trách dinh dưỡng cả trường");

        UserPermissionOverridesResponse response =
                permissionService.updatePermissionOverrides(principal, VICE_PRINCIPAL_ID, request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserPermissionOverride>> saved = ArgumentCaptor.forClass(List.class);
        verify(userPermissionOverrideRepository).saveAll(saved.capture());
        assertThat(saved.getValue()).singleElement().satisfies(override -> {
            assertThat(override.getEffect()).isEqualTo(PermissionEffect.GRANT);
            assertThat(override.getScope()).isEqualTo(PermissionScope.SCHOOL);
        });
        assertThat(capturedLogs()).singleElement().satisfies(log -> {
            assertThat(log.getBeforeState()).isEqualTo(PermissionState.GRANT);
            assertThat(log.getAfterState()).isEqualTo(PermissionState.GRANT);
            assertThat(log.getBeforeScope()).isEqualTo(PermissionScope.CAMPUS);
            assertThat(log.getAfterScope()).isEqualTo(PermissionScope.SCHOOL);
        });
        assertThat(response.overrides())
                .singleElement()
                .satisfies(override -> assertThat(override.scope()).isEqualTo(PermissionScope.SCHOOL));
    }

    @Test
    @DisplayName("AUTH-20: giao việc tại điểm trường khác nơi PHT phụ trách lưu ID điểm trường và ghi lịch sử")
    void grantAtSpecificCampusSavesCampusAndHistory() {
        givenTarget(VICE_PRINCIPAL_ID, "VICE_PRINCIPAL");
        given(campusService.findCampusStatus(3L)).willReturn(Optional.of(CampusStatus.ACTIVE));
        given(userPermissionOverrideRepository.findByUserId(VICE_PRINCIPAL_ID))
                .willReturn(List.of(UserPermissionOverride.create(
                        VICE_PRINCIPAL_ID, "FOOD_SAFETY_APPROVE", PermissionEffect.GRANT, "x", 1L)));
        var request = new UpdatePermissionOverridesRequest(
                List.of(new OverrideItem(
                        Permission.FOOD_SAFETY_APPROVE, PermissionEffect.GRANT, PermissionScope.CAMPUS, 3L)),
                "Phụ trách an toàn thực phẩm Cơ sở 3");

        permissionService.updatePermissionOverrides(principal, VICE_PRINCIPAL_ID, request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserPermissionOverride>> saved = ArgumentCaptor.forClass(List.class);
        verify(userPermissionOverrideRepository).saveAll(saved.capture());
        assertThat(saved.getValue()).singleElement().satisfies(override -> {
            assertThat(override.getScope()).isEqualTo(PermissionScope.CAMPUS);
            assertThat(override.getCampusId()).isEqualTo(3L);
        });
        // Hiệu lực và phạm vi không đổi, chỉ đổi nơi giao ⇒ vẫn phải có dòng lịch sử
        assertThat(capturedLogs()).singleElement().satisfies(log -> {
            assertThat(log.getBeforeCampusId()).isNull();
            assertThat(log.getAfterCampusId()).isEqualTo(3L);
        });
    }

    @Test
    @DisplayName("AUTH-20: điểm trường giao cụ thể phải đi với GRANT phạm vi điểm trường của mã sửa theo mảng")
    void specificCampusOnlyForCampusScopedGrant() {
        givenTarget(VICE_PRINCIPAL_ID, "VICE_PRINCIPAL");
        var schoolScope = new UpdatePermissionOverridesRequest(
                List.of(new OverrideItem(
                        Permission.FOOD_SAFETY_APPROVE, PermissionEffect.GRANT, PermissionScope.SCHOOL, 3L)),
                "sai phạm vi");
        var notScoped = new UpdatePermissionOverridesRequest(
                List.of(new OverrideItem(
                        Permission.CHILD_PROFILE_VIEW, PermissionEffect.GRANT, PermissionScope.CAMPUS, 3L)),
                "sai phạm vi");

        assertThatThrownBy(() -> permissionService.updatePermissionOverrides(principal, VICE_PRINCIPAL_ID, schoolScope))
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSION_SCOPE_NOT_ALLOWED);
        assertThatThrownBy(() -> permissionService.updatePermissionOverrides(principal, VICE_PRINCIPAL_ID, notScoped))
                .extracting("apiCode")
                .isEqualTo(ApiCode.PERMISSION_SCOPE_NOT_ALLOWED);
        verify(userPermissionOverrideRepository, never()).saveAll(any());
    }

    @Test
    @DisplayName("AUTH-20: không giao việc tại điểm trường đã ngừng hoạt động hoặc không tồn tại")
    void inactiveOrMissingCampusRejected() {
        givenTarget(VICE_PRINCIPAL_ID, "VICE_PRINCIPAL");
        given(campusService.findCampusStatus(3L)).willReturn(Optional.of(CampusStatus.INACTIVE));
        given(campusService.findCampusStatus(9L)).willReturn(Optional.empty());

        for (Long campusId : List.of(3L, 9L)) {
            var request = new UpdatePermissionOverridesRequest(
                    List.of(new OverrideItem(
                            Permission.FOOD_SAFETY_APPROVE, PermissionEffect.GRANT, PermissionScope.CAMPUS, campusId)),
                    "giao");
            assertThatThrownBy(() -> permissionService.updatePermissionOverrides(principal, VICE_PRINCIPAL_ID, request))
                    .extracting("apiCode")
                    .isEqualTo(ApiCode.PERMISSION_CAMPUS_INVALID);
        }
        verify(userPermissionOverrideRepository, never()).saveAll(any());
    }

    private void givenTarget(Long userId, String... realmRoles) {
        given(userAccountRepository.findById(userId)).willReturn(Optional.of(account(userId)));
        given(identityProviderClient.getRealmRoleNames("kc-" + userId)).willReturn(List.of(realmRoles));
    }

    private static UserAccount account(Long id) {
        UserAccount account = UserAccount.create("kc-" + id, "user." + id, null, "Người dùng");
        ReflectionTestUtils.setField(account, "id", id);
        return account;
    }

    private static UpdatePermissionOverridesRequest revoke() {
        return new UpdatePermissionOverridesRequest(
                List.of(new OverrideItem(Permission.CHILD_PROFILE_VIEW, PermissionEffect.REVOKE, null)), "Tạm dừng");
    }

    private List<PermissionChangeLog> capturedLogs() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PermissionChangeLog>> captor = ArgumentCaptor.forClass(List.class);
        verify(permissionChangeLogRepository).saveAll(captor.capture());
        return captor.getValue();
    }
}
