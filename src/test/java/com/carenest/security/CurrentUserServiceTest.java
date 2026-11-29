package com.carenest.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.carenest.entity.account.RolePermission;
import com.carenest.entity.account.UserAccount;
import com.carenest.entity.account.UserPermissionOverride;
import com.carenest.exception.GlobalException;
import com.carenest.repository.account.RolePermissionRepository;
import com.carenest.repository.account.UserAccountRepository;
import com.carenest.repository.account.UserPermissionOverrideRepository;
import com.carenest.security.authorization.TeamLeaderAssignmentChecker;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.Permission;
import com.carenest.utils.enums.PermissionEffect;
import com.carenest.utils.enums.UserStatus;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class CurrentUserServiceTest {

    private static final String KEYCLOAK_USER_ID = "8f6a3c1e-0000-4000-8000-000000000001";

    @Mock
    private UserAccountRepository userAccountRepository;

    @Mock
    private RolePermissionRepository rolePermissionRepository;

    @Mock
    private UserPermissionOverrideRepository userPermissionOverrideRepository;

    @Mock
    private TeamLeaderAssignmentChecker teamLeaderAssignmentChecker;

    @Spy
    private KeycloakRealmRoleConverter realmRoleConverter =
            new KeycloakRealmRoleConverter(KeycloakRealmRoleConverterTest.PLATFORMS);

    @Spy
    private java.time.Clock clock =
            java.time.Clock.fixed(Instant.parse("2026-11-27T03:00:00Z"), java.time.ZoneOffset.UTC);

    @InjectMocks
    private CurrentUserService currentUserService;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void resolvesProvisionedActiveAccountFromJwtReturnedByVerifiedDecoder() {
        UserAccount account = UserAccount.create("kc-web-user", "teacher.web", "web@example.test", "Giáo viên Web");
        ReflectionTestUtils.setField(account, "id", 47L);
        when(userAccountRepository.findByKeycloakUserId("kc-web-user")).thenReturn(Optional.of(account));
        Jwt jwt = Jwt.withTokenValue("validated-web-token")
                .header("alg", "RS256")
                .subject("kc-web-user")
                .issuedAt(Instant.parse("2026-10-12T01:00:00Z"))
                .expiresAt(Instant.parse("2026-10-12T01:05:00Z"))
                .claim("realm_access", java.util.Map.of("roles", java.util.List.of("TEACHER")))
                .claim("azp", "carenest-auth-gateway")
                .build();
        var currentUser = currentUserService.getCurrentUser(jwt);
        assertThat(currentUser.userId()).isEqualTo(47L);
        assertThat(currentUser.roles()).containsExactly(CareNestRole.TEACHER);
        assertThat(currentUser.fullName()).isEqualTo("Giáo viên Web");
    }

    @Test
    @DisplayName("AUTH-21: GV kiêm phụ huynh đăng nhập Web gateway chỉ còn role GV")
    void webGatewayTokenDropsParentRole() {
        UserAccount account = UserAccount.create("kc-web-user", "0912345678", null, "Giáo viên Phụ huynh");
        ReflectionTestUtils.setField(account, "id", 48L);
        when(userAccountRepository.findByKeycloakUserId("kc-web-user")).thenReturn(Optional.of(account));
        Jwt jwt = Jwt.withTokenValue("validated-web-token")
                .header("alg", "RS256")
                .subject("kc-web-user")
                .claim("realm_access", java.util.Map.of("roles", java.util.List.of("TEACHER", "PARENT")))
                .claim("azp", "carenest-auth-gateway")
                .build();

        assertThat(currentUserService.getCurrentUser(jwt).roles()).containsExactly(CareNestRole.TEACHER);
    }

    @Test
    void shouldBuildCurrentUserFromJwtSubjectAndTokenRoles() {
        authenticateWithJwt("ROLE_TEACHER", "SCOPE_profile");
        given(userAccountRepository.findByKeycloakUserId(KEYCLOAK_USER_ID))
                .willReturn(Optional.of(account(UserStatus.ACTIVE)));

        CurrentUser currentUser = currentUserService.getCurrentUser();

        assertThat(currentUser.userId()).isEqualTo(10L);
        assertThat(currentUser.keycloakUserId()).isEqualTo(KEYCLOAK_USER_ID);
        assertThat(currentUser.username()).isEqualTo("teacher.a");
        assertThat(currentUser.roles()).containsExactly(CareNestRole.TEACHER);
    }

    @Test
    @DisplayName("AUTH-10: quyền giáo viên đọc từ ma trận + ngoại lệ ở mỗi request, REVOKE có hiệu lực ngay")
    void shouldResolveTeacherPermissionsFromMatrixAndOverrides() {
        authenticateWithJwt("ROLE_TEACHER");
        given(userAccountRepository.findByKeycloakUserId(KEYCLOAK_USER_ID))
                .willReturn(Optional.of(account(UserStatus.ACTIVE)));
        given(rolePermissionRepository.findByRoleIn(Set.of(CareNestRole.TEACHER)))
                .willReturn(List.of(RolePermission.create(CareNestRole.TEACHER, "CHILD_PROFILE_VIEW", null)));
        given(userPermissionOverrideRepository.findEffectiveByUserId(eq(10L), any()))
                .willReturn(List.of());

        // ASSESSMENT_VIEW cố định cho GV (AUTH-20), không bị REVOKE trừ
        assertThat(currentUserService.getCurrentUser().permissions())
                .containsExactlyInAnyOrder(Permission.CHILD_PROFILE_VIEW, Permission.ASSESSMENT_VIEW);

        given(userPermissionOverrideRepository.findEffectiveByUserId(eq(10L), any()))
                .willReturn(List.of(UserPermissionOverride.create(
                        10L, "CHILD_PROFILE_VIEW", PermissionEffect.REVOKE, "Tạm nghỉ", 1L)));

        assertThat(currentUserService.getCurrentUser().permissions()).containsExactly(Permission.ASSESSMENT_VIEW);
    }

    @Test
    @DisplayName("AUTH-23: GV đang có phân công tổ trưởng đọc thêm cột TEAM_LEADER của ma trận, role token giữ nguyên")
    void activeTeamLeaderAlsoReadsTeamLeaderMatrixColumn() {
        authenticateWithJwt("ROLE_TEACHER");
        given(userAccountRepository.findByKeycloakUserId(KEYCLOAK_USER_ID))
                .willReturn(Optional.of(account(UserStatus.ACTIVE)));
        given(teamLeaderAssignmentChecker.isActiveTeamLeader(10L, Set.of(CareNestRole.TEACHER)))
                .willReturn(true);
        given(rolePermissionRepository.findByRoleIn(Set.of(CareNestRole.TEACHER, CareNestRole.TEAM_LEADER)))
                .willReturn(List.of(RolePermission.create(CareNestRole.TEACHER, "CHILD_PROFILE_VIEW", null)));
        given(userPermissionOverrideRepository.findEffectiveByUserId(eq(10L), any()))
                .willReturn(List.of());

        CurrentUser currentUser = currentUserService.getCurrentUser();

        assertThat(currentUser.roles()).containsExactly(CareNestRole.TEACHER);
        assertThat(currentUser.permissions())
                .containsExactlyInAnyOrder(Permission.CHILD_PROFILE_VIEW, Permission.ASSESSMENT_VIEW);
    }

    @Test
    @DisplayName("AUTH-23: token tự mang role TEAM_LEADER không được nhận")
    void teamLeaderRoleInTokenIsIgnored() {
        authenticateWithJwt("ROLE_TEAM_LEADER");
        given(userAccountRepository.findByKeycloakUserId(KEYCLOAK_USER_ID))
                .willReturn(Optional.of(account(UserStatus.ACTIVE)));

        CurrentUser currentUser = currentUserService.getCurrentUser();

        assertThat(currentUser.roles()).isEmpty();
        assertThat(currentUser.permissions()).isEmpty();
        verifyNoInteractions(rolePermissionRepository, userPermissionOverrideRepository);
    }

    @Test
    @DisplayName("AUTH-11 + EDU-110: quyền PRINCIPAL cố định trong code, riêng 8 mã soạn/duyệt EDU đọc từ ma trận")
    void shouldGivePrincipalFixedPermissionsAndEduCodesFromMatrix() {
        authenticateWithJwt("ROLE_PRINCIPAL");
        given(userAccountRepository.findByKeycloakUserId(KEYCLOAK_USER_ID))
                .willReturn(Optional.of(account(UserStatus.ACTIVE)));
        given(rolePermissionRepository.findByRoleIn(Set.of(CareNestRole.PRINCIPAL)))
                .willReturn(List.of(
                        RolePermission.create(CareNestRole.PRINCIPAL, "EDU_SCHOOL_YEAR_PLAN_APPROVE", null),
                        // Ô ma trận không cấu hình được cho HT bị bỏ qua
                        RolePermission.create(CareNestRole.PRINCIPAL, "CHILD_PROFILE_VIEW", null)));

        assertThat(currentUserService.getCurrentUser().permissions())
                .containsExactlyInAnyOrder(
                        Permission.CHILD_PROFILE_VIEW,
                        Permission.CHILD_ENROLL,
                        Permission.CHILD_PROFILE_EDIT,
                        Permission.CHILD_PLACEMENT,
                        Permission.ACCOUNT_MANAGE,
                        Permission.ACCOUNT_STATUS_MANAGE,
                        Permission.STAFF_ASSIGNMENT_MANAGE,
                        Permission.PARENT_ACCOUNT_MANAGE,
                        Permission.YEAR_PLACEMENT_MANAGE,
                        Permission.ROOM_MANAGE,
                        Permission.ATTENDANCE_VIEW,
                        Permission.ATTENDANCE_UNLOCK,
                        Permission.MEAL_COUNT_CONFIRM,
                        Permission.ASSESSMENT_VIEW,
                        Permission.ASSESSMENT_UNLOCK,
                        Permission.ASSESSMENT_CLASS_REVIEW,
                        Permission.NUTRITION_MANAGE,
                        Permission.MEAL_CONFIG_MANAGE,
                        Permission.MENU_MANAGE,
                        Permission.STOCK_MANAGE,
                        Permission.FOOD_SAFETY_APPROVE,
                        Permission.EDU_PLAN_CONFIG,
                        Permission.EDU_SCHOOL_YEAR_PLAN_APPROVE,
                        Permission.PERMISSION_MANAGE);
    }

    @Test
    void shouldRejectAuthenticatedUserWithoutCareNestAccount() {
        authenticateWithJwt("ROLE_TEACHER");
        given(userAccountRepository.findByKeycloakUserId(KEYCLOAK_USER_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> currentUserService.getCurrentUser())
                .isInstanceOf(GlobalException.class)
                .hasMessage(ApiCode.ACCOUNT_NOT_PROVISIONED.getDefaultDesc())
                .extracting(ex -> ((GlobalException) ex).getApiCode().getHttpStatus())
                .isEqualTo(ApiCode.FORBIDDEN.getHttpStatus());
    }

    @Test
    void shouldRejectInactiveAccountEvenWithValidToken() {
        authenticateWithJwt("ROLE_TEACHER");
        given(userAccountRepository.findByKeycloakUserId(KEYCLOAK_USER_ID))
                .willReturn(Optional.of(account(UserStatus.INACTIVE)));

        assertThatThrownBy(() -> currentUserService.getCurrentUser())
                .isInstanceOf(GlobalException.class)
                .hasMessage(ApiCode.ACCOUNT_INACTIVE.getDefaultDesc())
                .extracting(ex -> ((GlobalException) ex).getApiCode().getHttpStatus())
                .isEqualTo(ApiCode.FORBIDDEN.getHttpStatus());
    }

    @Test
    void shouldRejectRequestWithoutJwtAuthentication() {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("user", "n/a"));

        assertThatThrownBy(() -> currentUserService.getCurrentUser())
                .isInstanceOf(GlobalException.class)
                .extracting(ex -> ((GlobalException) ex).getApiCode().getHttpStatus())
                .isEqualTo(ApiCode.UNAUTHORIZED.getHttpStatus());
    }

    private static void authenticateWithJwt(String... authorities) {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject(KEYCLOAK_USER_ID)
                .build();
        List<SimpleGrantedAuthority> grantedAuthorities =
                Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, grantedAuthorities));
    }

    private static UserAccount account(UserStatus status) {
        UserAccount account = UserAccount.create(KEYCLOAK_USER_ID, "teacher.a", null, "Giáo viên Demo");
        ReflectionTestUtils.setField(account, "id", 10L);
        ReflectionTestUtils.setField(account, "status", status);
        return account;
    }
}
