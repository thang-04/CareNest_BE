package com.carenest.service.account.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.carenest.dto.account.MyAccountResponse;
import com.carenest.dto.account.MyAssignmentResponse;
import com.carenest.dto.account.UpdateMyProfileRequest;
import com.carenest.dto.organization.StaffAssignmentSummaryResponse;
import com.carenest.entity.account.UserAccount;
import com.carenest.exception.GlobalException;
import com.carenest.repository.account.UserAccountRepository;
import com.carenest.repository.account.UserPermissionOverrideRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.child.EnrollmentService;
import com.carenest.service.child.GuardianChildLinkService;
import com.carenest.service.organization.SchoolStructureService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.Gender;
import com.carenest.utils.enums.StaffRole;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AccountServiceImplTest {

    @Test
    @DisplayName("EDU-54: lọc ACTIVE bằng batch, bỏ ID thiếu và trùng, không đọc khi input rỗng")
    void activeUserIdsExcludeMissingAndInactive() {
        assertThat(accountService.findActiveUserIds(List.of())).isEmpty();
        verifyNoInteractions(userAccountRepository);
        var active = mock(com.carenest.entity.account.UserAccount.class);
        var inactive = mock(com.carenest.entity.account.UserAccount.class);
        given(active.getId()).willReturn(11L);
        given(active.getStatus()).willReturn(com.carenest.utils.enums.UserStatus.ACTIVE);
        given(inactive.getStatus()).willReturn(com.carenest.utils.enums.UserStatus.INACTIVE);
        given(userAccountRepository.findAllById(Set.of(11L, 12L, 13L))).willReturn(List.of(active, inactive));
        assertThat(accountService.findActiveUserIds(List.of(11L, 11L, 12L, 13L)))
                .containsExactly(11L);
        org.mockito.Mockito.verify(userAccountRepository).findAllById(Set.of(11L, 12L, 13L));
    }

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 5);
    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-10-05T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));

    private final StaffAssignmentService staffAssignmentService = mock(StaffAssignmentService.class);
    private final GuardianChildLinkService guardianChildLinkService = mock(GuardianChildLinkService.class);
    private final UserAccountRepository userAccountRepository = mock(UserAccountRepository.class);
    private final EnrollmentService enrollmentService = mock(EnrollmentService.class);
    private final SchoolStructureService schoolStructureService = mock(SchoolStructureService.class);
    private final UserPermissionOverrideRepository overrides = mock(UserPermissionOverrideRepository.class);
    private final AccountServiceImpl accountService = new AccountServiceImpl(
            staffAssignmentService,
            guardianChildLinkService,
            enrollmentService,
            userAccountRepository,
            schoolStructureService,
            FIXED_CLOCK,
            overrides);

    @Test
    void academicDutyExcludesOnlyEffectiveRevocations() {
        given(overrides.findEffectiveByUserId(4L, TODAY)).willReturn(List.of());
        given(overrides.findEffectiveByUserId(5L, TODAY))
                .willReturn(List.of(com.carenest.entity.account.UserPermissionOverride.create(
                        5L, "EDU_ACADEMIC_DUTY", com.carenest.utils.enums.PermissionEffect.REVOKE, "Dinh dưỡng", 1L)));
        assertThat(accountService.hasAcademicDuty(4L, TODAY)).isTrue();
        assertThat(accountService.hasAcademicDuty(5L, TODAY)).isFalse();
    }

    @Test
    @DisplayName("AUTH-22: phân công gắn điểm trường trả kèm tên điểm trường, phân công lớp thì để trống")
    void assignmentsCarryCampusName() {
        CurrentUser staff = user(CareNestRole.KITCHEN_STAFF, CareNestRole.TEACHER);
        given(staffAssignmentService.findActiveAssignments(staff.userId(), TODAY))
                .willReturn(List.of(
                        new StaffAssignmentSummaryResponse(
                                StaffRole.KITCHEN_STAFF, 1L, null, null, TODAY.minusMonths(1), null),
                        new StaffAssignmentSummaryResponse(
                                StaffRole.TEACHER, null, 11L, null, TODAY.minusMonths(1), null)));
        given(schoolStructureService.findCampusNames(Set.of(1L))).willReturn(Map.of(1L, "Điểm trường A"));

        MyAccountResponse response = accountService.getMyAccount(staff);

        assertThat(response.assignments())
                .extracting(MyAssignmentResponse::campusName)
                .containsExactly("Điểm trường A", null);
    }

    @Test
    void teamLeaderAssignmentCountsForTeacherToken() {
        CurrentUser teacher = user(CareNestRole.TEACHER);
        given(staffAssignmentService.findActiveAssignments(teacher.userId(), TODAY))
                .willReturn(List.of(new StaffAssignmentSummaryResponse(
                        StaffRole.AGE_GROUP_TEAM_LEADER, null, null, 3L, TODAY.minusMonths(1), null)));

        MyAccountResponse response = accountService.getMyAccount(teacher);

        assertThat(response.assignments())
                .extracting(MyAssignmentResponse::ageGroupId)
                .containsExactly(3L);
    }

    @Test
    @DisplayName("AUTH-15: GV chưa được phân công lớp vẫn nhận cơ sở công tác để hồ sơ hiện điểm trường")
    void teacherWithoutAssignmentGetsWorkCampus() {
        CurrentUser teacher = user(CareNestRole.TEACHER);
        given(staffAssignmentService.findActiveAssignments(teacher.userId(), TODAY))
                .willReturn(List.of());
        given(staffAssignmentService.findTeacherWorkCampusId(teacher.userId())).willReturn(Optional.of(1L));
        given(schoolStructureService.findCampusNames(Set.of(1L))).willReturn(Map.of(1L, "Cơ sở 1"));

        MyAccountResponse response = accountService.getMyAccount(teacher);

        assertThat(response.assignments()).isEmpty();
        assertThat(response.workCampusId()).isEqualTo(1L);
        assertThat(response.workCampusName()).isEqualTo("Cơ sở 1");
    }

    @Test
    @DisplayName("Hồ sơ cá nhân trả SĐT liên hệ lưu ở tài khoản")
    void myAccountReturnsStoredPhone() {
        CurrentUser teacher = user(CareNestRole.TEACHER);
        given(userAccountRepository.findById(teacher.userId()))
                .willReturn(Optional.of(UserAccount.create("kc-7", "0912000001", null, "Demo User")));
        given(staffAssignmentService.findActiveAssignments(teacher.userId(), TODAY))
                .willReturn(List.of());

        assertThat(accountService.getMyAccount(teacher).phone()).isEqualTo("0912000001");
    }

    @Test
    void scopeSummaryKeepsOnlyAssignmentsMatchingTokenRoles() {
        CurrentUser teacher = user(CareNestRole.TEACHER);
        given(staffAssignmentService.findActiveAssignments(teacher.userId(), TODAY))
                .willReturn(List.of(
                        new StaffAssignmentSummaryResponse(
                                StaffRole.TEACHER, null, 11L, null, TODAY.minusMonths(1), null),
                        // phân công bếp còn trong DB nhưng token không có role KITCHEN_STAFF ⇒ không có hiệu lực
                        new StaffAssignmentSummaryResponse(
                                StaffRole.KITCHEN_STAFF, 1L, null, null, TODAY.minusMonths(1), null)));

        MyAccountResponse response = accountService.getMyAccount(teacher);

        assertThat(response.assignments())
                .extracting(MyAssignmentResponse::staffRole)
                .containsExactly(StaffRole.TEACHER);
        assertThat(response.childIds()).isEmpty();
        verifyNoInteractions(guardianChildLinkService);
    }

    @Test
    void parentSeesLinkedChildIds() {
        CurrentUser parent = user(CareNestRole.PARENT);
        given(staffAssignmentService.findActiveAssignments(parent.userId(), TODAY))
                .willReturn(List.of());
        given(guardianChildLinkService.findChildIdsOfGuardian(parent.userId())).willReturn(List.of(101L));

        MyAccountResponse response = accountService.getMyAccount(parent);

        assertThat(response.childIds()).containsExactly(101L);
        assertThat(response.roles()).containsExactly(CareNestRole.PARENT);
    }

    @Test
    @DisplayName("CHD-04: trẻ đã ra trường không còn trong childIds, trẻ còn học vẫn có")
    void parentChildIdsExcludeChildrenWhoLeftSchool() {
        CurrentUser parent = user(CareNestRole.PARENT);
        given(staffAssignmentService.findActiveAssignments(parent.userId(), TODAY))
                .willReturn(List.of());
        given(guardianChildLinkService.findChildIdsOfGuardian(parent.userId())).willReturn(List.of(101L, 102L));
        given(enrollmentService.findChildIdsLeftSchool(List.of(101L, 102L), TODAY))
                .willReturn(Set.of(102L));

        assertThat(accountService.getMyAccount(parent).childIds()).containsExactly(101L);
    }

    @Test
    @DisplayName("AUTH-29: lưu ngày sinh, giới tính, địa chỉ (cắt khoảng trắng) vào tài khoản của người đang đăng nhập")
    void updateMyProfileSavesPersonalInfoOfCurrentUser() {
        CurrentUser teacher = user(CareNestRole.TEACHER);
        UserAccount account = UserAccount.create("kc-7", "demo.user", null, "Demo User");
        given(userAccountRepository.findById(7L)).willReturn(Optional.of(account));
        given(staffAssignmentService.findActiveAssignments(7L, TODAY)).willReturn(List.of());

        MyAccountResponse response = accountService.updateMyProfile(
                teacher, new UpdateMyProfileRequest(LocalDate.of(1990, 5, 20), Gender.MALE, "  Số 1 đường Demo  "));

        verify(userAccountRepository).save(account);
        assertThat(response.dateOfBirth()).isEqualTo(LocalDate.of(1990, 5, 20));
        assertThat(response.gender()).isEqualTo(Gender.MALE);
        assertThat(response.address()).isEqualTo("Số 1 đường Demo");
    }

    @Test
    @DisplayName("AUTH-29: ô gửi trống thì xóa giá trị đã lưu")
    void updateMyProfileClearsBlankFields() {
        UserAccount account = UserAccount.create("kc-7", "demo.user", null, "Demo User");
        account.updatePersonalInfo(LocalDate.of(1990, 5, 20), Gender.MALE, "Địa chỉ cũ");
        given(userAccountRepository.findById(7L)).willReturn(Optional.of(account));

        accountService.updateMyProfile(user(CareNestRole.TEACHER), new UpdateMyProfileRequest(null, null, "   "));

        assertThat(account.getDateOfBirth()).isNull();
        assertThat(account.getGender()).isNull();
        assertThat(account.getAddress()).isNull();
    }

    @Test
    @DisplayName("AUTH-29: ngày sinh sau hôm nay (theo đồng hồ hệ thống) bị từ chối ở ô dateOfBirth, không lưu")
    void updateMyProfileRejectsFutureDateOfBirth() {
        assertThatThrownBy(() -> accountService.updateMyProfile(
                        user(CareNestRole.TEACHER), new UpdateMyProfileRequest(TODAY.plusDays(1), null, null)))
                .isInstanceOfSatisfying(GlobalException.class, error -> {
                    assertThat(error.getApiCode()).isEqualTo(ApiCode.INVALID_REQUEST_DATA);
                    assertThat(error.getFieldErrors()).extracting("field").containsExactly("dateOfBirth");
                });
        verify(userAccountRepository, never()).save(any());
    }

    private static CurrentUser user(CareNestRole... roles) {
        return new CurrentUser(7L, "kc-7", "demo.user", "Demo User", null, Set.of(roles));
    }
}
