package com.carenest.service.account.impl;

import com.carenest.dto.account.MyAccountResponse;
import com.carenest.dto.account.MyAssignmentResponse;
import com.carenest.dto.account.UpdateMyProfileRequest;
import com.carenest.dto.common.FieldErrorResponse;
import com.carenest.dto.organization.StaffAssignmentSummaryResponse;
import com.carenest.entity.account.UserAccount;
import com.carenest.exception.GlobalException;
import com.carenest.repository.account.UserAccountRepository;
import com.carenest.repository.account.UserPermissionOverrideRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.EffectivePermissionResolver;
import com.carenest.service.account.AccountService;
import com.carenest.service.child.EnrollmentService;
import com.carenest.service.child.GuardianChildLinkService;
import com.carenest.service.organization.SchoolStructureService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.Permission;
import com.carenest.utils.enums.StaffRole;
import com.carenest.utils.enums.UserStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountServiceImpl implements AccountService {
    private static final String LOG_PREFIX = "[AccountServiceImpl]";

    private final StaffAssignmentService staffAssignmentService;
    private final GuardianChildLinkService guardianChildLinkService;
    private final EnrollmentService enrollmentService;
    private final UserAccountRepository userAccountRepository;
    private final SchoolStructureService schoolStructureService;
    private final Clock clock;
    private final UserPermissionOverrideRepository permissionOverrides;

    private static MyAssignmentResponse toMyAssignment(StaffAssignmentSummaryResponse assignment, String campusName) {
        return new MyAssignmentResponse(
                assignment.staffRole(),
                assignment.campusId(),
                campusName,
                assignment.classroomId(),
                assignment.ageGroupId(),
                assignment.validFrom(),
                assignment.validTo());
    }

    @Override
    @Transactional(readOnly = true)
    public MyAccountResponse getMyAccount(CurrentUser currentUser) {
        String logPrefix = LOG_PREFIX + "|getMyAccount|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            // Tóm tắt phạm vi tính giống policy: phân công/liên kết chỉ có hiệu lực khi role tương ứng có trong token
            List<StaffAssignmentSummaryResponse> effective =
                    staffAssignmentService.findActiveAssignments(currentUser.userId(), LocalDate.now(clock)).stream()
                            .filter(assignment -> currentUser.hasRole(tokenRoleOf(assignment.staffRole())))
                            .toList();
            Map<Long, String> campusNames = schoolStructureService.findCampusNames(effective.stream()
                    .map(StaffAssignmentSummaryResponse::campusId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet()));
            List<MyAssignmentResponse> assignments = effective.stream()
                    .map(assignment -> toMyAssignment(
                            assignment, assignment.campusId() == null ? null : campusNames.get(assignment.campusId())))
                    .toList();
            List<Long> childIds =
                    currentUser.hasRole(CareNestRole.PARENT) ? studyingChildIds(currentUser.userId()) : List.of();

            UserAccount stored =
                    userAccountRepository.findById(currentUser.userId()).orElse(null);
            boolean photoUploaded = stored != null && stored.hasPhoto();
            // AUTH-15: GV có cơ sở công tác riêng, kể cả khi chưa được phân công lớp (hồ sơ hiện điểm trường này)
            Long workCampusId = currentUser.hasRole(CareNestRole.TEACHER)
                    ? staffAssignmentService
                            .findTeacherWorkCampusId(currentUser.userId())
                            .orElse(null)
                    : null;
            String workCampusName = workCampusId == null
                    ? null
                    : schoolStructureService
                            .findCampusNames(Set.of(workCampusId))
                            .get(workCampusId);
            MyAccountResponse account = new MyAccountResponse(
                    currentUser.userId(),
                    currentUser.username(),
                    currentUser.fullName(),
                    currentUser.email(),
                    currentUser.roles().stream().sorted().toList(),
                    currentUser.permissions().stream().sorted().toList(),
                    currentUser.schoolWidePermissions().stream().sorted().toList(),
                    assignments,
                    childIds,
                    photoUploaded,
                    currentUser.pinnedCampusIds(),
                    stored == null ? null : stored.getPasswordChangedAt(),
                    stored == null ? null : stored.getDateOfBirth(),
                    stored == null ? null : stored.getGender(),
                    stored == null ? null : stored.getAddress(),
                    workCampusId,
                    workCampusName,
                    stored == null ? null : stored.getPhone());
            log.info("{}|END", logPrefix);
            return account;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional
    public MyAccountResponse updateMyProfile(CurrentUser currentUser, UpdateMyProfileRequest request) {
        String logPrefix = LOG_PREFIX + "|updateMyProfile|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            // Ngày sinh theo đồng hồ hệ thống (dev clock), không dùng @PastOrPresent vì annotation đọc giờ máy chủ
            if (request.dateOfBirth() != null && request.dateOfBirth().isAfter(LocalDate.now(clock))) {
                throw GlobalException.withFieldErrors(
                        ApiCode.INVALID_REQUEST_DATA,
                        List.of(new FieldErrorResponse("dateOfBirth", "Ngày sinh không được sau hôm nay")));
            }
            // userId luôn lấy từ token: chỉ sửa được hồ sơ của chính mình (AUTH-29)
            UserAccount account = userAccountRepository
                    .findById(currentUser.userId())
                    .orElseThrow(() -> GlobalException.of(ApiCode.ACCOUNT_NOT_FOUND));
            String address =
                    StringUtils.hasText(request.address()) ? request.address().trim() : null;
            account.updatePersonalInfo(request.dateOfBirth(), request.gender(), address);
            userAccountRepository.save(account);
            MyAccountResponse profile = getMyAccount(currentUser);
            log.info("{}|END", logPrefix);
            return profile;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findActiveFullNamesByRole(CareNestRole role) {
        String logPrefix = LOG_PREFIX + "|findActiveFullNamesByRole|role=" + role;
        log.info("{}|START", logPrefix);
        try {
            List<String> names =
                    userAccountRepository
                            .findAllByPrimaryRoleAndStatusOrderByFullNameAsc(role, UserStatus.ACTIVE)
                            .stream()
                            .map(UserAccount::getFullName)
                            .toList();
            log.info("{}|END", logPrefix);
            return names;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, String> findFullNames(Collection<Long> userIds) {
        String logPrefix = LOG_PREFIX + "|findFullNames|count=" + userIds.size();
        log.info("{}|START", logPrefix);
        try {
            Map<Long, String> names = userIds.isEmpty()
                    ? Map.of()
                    : userAccountRepository.findAllById(userIds).stream()
                            .collect(Collectors.toMap(UserAccount::getId, UserAccount::getFullName));
            log.info("{}|END", logPrefix);
            return names;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    // Tổ trưởng khối là giáo viên có thêm phân công nhóm tuổi: hiệu lực khi token có role TEACHER
    // CHD-04: trẻ đã nghỉ học/ra trường không còn trong phạm vi phụ huynh, giống ChildAccessPolicy
    @Override
    @Transactional(readOnly = true)
    public boolean hasAcademicDuty(Long userId, LocalDate date) {
        return EffectivePermissionResolver.resolve(
                        Set.of(CareNestRole.VICE_PRINCIPAL),
                        List.of(),
                        permissionOverrides.findEffectiveByUserId(userId, date))
                .contains(Permission.EDU_ACADEMIC_DUTY);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> findActiveUserIds(Collection<Long> userIds) {
        String logPrefix = LOG_PREFIX + "|findActiveUserIds";
        log.info("{}|START", logPrefix);
        try {
            Set<Long> activeIds = userIds.isEmpty()
                    ? Set.of()
                    : userAccountRepository.findAllById(Set.copyOf(userIds)).stream()
                            .filter(account -> account.getStatus() == UserStatus.ACTIVE)
                            .map(UserAccount::getId)
                            .collect(Collectors.toUnmodifiableSet());
            log.info("{}|END", logPrefix);
            return activeIds;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private List<Long> studyingChildIds(Long userId) {
        List<Long> linked = guardianChildLinkService.findChildIdsOfGuardian(userId);
        Set<Long> left = enrollmentService.findChildIdsLeftSchool(linked, LocalDate.now(clock));
        return linked.stream().filter(childId -> !left.contains(childId)).toList();
    }

    private static CareNestRole tokenRoleOf(StaffRole staffRole) {
        return staffRole == StaffRole.AGE_GROUP_TEAM_LEADER
                ? CareNestRole.TEACHER
                : CareNestRole.valueOf(staffRole.name());
    }
}
