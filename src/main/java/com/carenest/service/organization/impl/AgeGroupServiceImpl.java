package com.carenest.service.organization.impl;

import com.carenest.dto.organization.AgeGroupDetailResponse;
import com.carenest.dto.organization.AgeGroupRequest;
import com.carenest.entity.organization.AgeGroup;
import com.carenest.entity.organization.Classroom;
import com.carenest.entity.organization.SchoolYear;
import com.carenest.exception.GlobalException;
import com.carenest.mapper.organization.SchoolStructureMapper;
import com.carenest.repository.organization.AgeGroupRepository;
import com.carenest.repository.organization.ClassroomRepository;
import com.carenest.repository.organization.RoomRepository;
import com.carenest.repository.organization.SchoolYearRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.organization.AgeGroupService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.MealSession;
import com.carenest.utils.enums.SchoolYearStatus;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AgeGroupServiceImpl implements AgeGroupService {
    private static final String LOG_PREFIX = "[AgeGroupServiceImpl]";

    private final AgeGroupRepository ageGroupRepository;
    private final ClassroomRepository classroomRepository;
    private final SchoolConfigAccess schoolConfigAccess;
    private final SchoolStructureMapper schoolStructureMapper;
    private final SchoolYearRepository schoolYearRepository;
    private final RoomRepository roomRepository;

    @Override
    @Transactional(readOnly = true)
    public List<AgeGroupDetailResponse> getAgeGroups() {
        String logPrefix = LOG_PREFIX + "|getAgeGroups";
        log.info("{}|START", logPrefix);
        try {
            List<AgeGroupDetailResponse> response = ageGroupRepository.findAll().stream()
                    .sorted(ageOrder())
                    .map(schoolStructureMapper::toDetailResponse)
                    .toList();
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<AgeGroupDetailResponse> getStandardAgeGroupCatalog() {
        return ageGroupRepository.findAllByStandardGroupTrueOrderBySortOrderAsc().stream()
                .map(schoolStructureMapper::toDetailResponse)
                .map(StandardAgeGroups::overlay)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AgeGroupDetailResponse> getYearAgeGroups(Long schoolYearId) {
        String logPrefix = LOG_PREFIX + "|getYearAgeGroups|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            List<AgeGroupDetailResponse> response = yearDetails(schoolYearId);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<AgeGroupDetailResponse> getYearAgeGroups(CurrentUser currentUser, Long schoolYearId) {
        String logPrefix =
                LOG_PREFIX + "|getYearAgeGroups|userId=" + currentUser.userId() + "|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            // CFG-YR-05: năm chưa tới ngày mở chuẩn bị chỉ HT thấy
            schoolConfigAccess.checkYearVisible(currentUser, findYear(schoolYearId));
            List<AgeGroupDetailResponse> response = yearDetails(schoolYearId);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public AgeGroupDetailResponse createAgeGroup(CurrentUser currentUser, AgeGroupRequest request, Long schoolYearId) {
        String logPrefix =
                LOG_PREFIX + "|createAgeGroup|userId=" + currentUser.userId() + "|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            schoolConfigAccess.checkPrincipal(currentUser);
            SchoolYear year = openYear(schoolYearId);
            if (year.getStatus() != SchoolYearStatus.PLANNED) {
                throw GlobalException.of(
                        ApiCode.AGE_GROUP_CREATE_YEAR_NOT_PLANNED,
                        year.getName(),
                        year.getStatus().name());
            }
            AgeGroup ageGroup = standardGroup(request.standardAgeGroupId());
            AgeGroupRequest normalized = standardRequest(ageGroup, request);
            addStandardGroup(year, ageGroup, normalized);
            AgeGroupDetailResponse response = detailInYear(schoolYearId, ageGroup.getId());
            log.info("{}|ageGroupId={}|END", logPrefix, ageGroup.getId());
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void deleteAgeGroup(CurrentUser currentUser, Long ageGroupId, Long schoolYearId) {
        String logPrefix = LOG_PREFIX + "|deleteAgeGroup|userId=" + currentUser.userId() + "|ageGroupId=" + ageGroupId
                + "|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            schoolConfigAccess.checkPrincipal(currentUser);
            SchoolYear year = openYear(schoolYearId);
            if (year.getStatus() != SchoolYearStatus.PLANNED) {
                throw GlobalException.of(
                        ApiCode.AGE_GROUP_MEMBERSHIP_YEAR_NOT_PLANNED,
                        year.getName(),
                        year.getStatus().name());
            }
            if (!ageGroupRepository.isInYear(schoolYearId, ageGroupId)) {
                throw GlobalException.of(ApiCode.AGE_GROUP_NOT_FOUND);
            }
            // Chỉ xét lớp, tổ trưởng của năm đang chọn; năm khác vẫn giữ nhóm này
            if (ageGroupRepository.countClassesInYear(ageGroupId, schoolYearId) > 0) {
                throw GlobalException.of(ApiCode.AGE_GROUP_HAS_DEPENDENTS, "lớp ở năm học " + year.getName());
            }
            var leaderId = ageGroupRepository.findLeaderInYear(ageGroupId, schoolYearId);
            if (leaderId.isPresent()) {
                String name = fullName(leaderId.get());
                throw GlobalException.of(
                        ApiCode.AGE_GROUP_HAS_DEPENDENTS,
                        "tổ trưởng" + (name == null ? "" : " " + name) + " ở năm học " + year.getName());
            }
            ageGroupRepository.removeFromYear(schoolYearId, ageGroupId);
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void copyYearAgeGroups(Long sourceYearId, Long targetYearId) {
        String logPrefix =
                LOG_PREFIX + "|copyYearAgeGroups|sourceYearId=" + sourceYearId + "|targetYearId=" + targetYearId;
        log.info("{}|START", logPrefix);
        try {
            if (sourceYearId != null) {
                ageGroupRepository.copyYearAgeGroups(sourceYearId, targetYearId);
                applyStandards(targetYearId);
            }
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public AgeGroupDetailResponse createAgeGroup(CurrentUser currentUser, AgeGroupRequest request) {
        String logPrefix = LOG_PREFIX + "|createAgeGroup|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            schoolConfigAccess.checkPrincipal(currentUser);
            AgeGroup ageGroup = standardGroup(request.standardAgeGroupId());
            AgeGroupRequest normalized = standardRequest(ageGroup, request);
            // Gọi không kèm năm học (client cũ): như API theo năm, chỉ thêm vào năm sắp diễn ra; năm đang hoạt động /
            // đã
            // kết thúc không đổi
            List<SchoolYear> plannedYears = plannedYears();
            if (plannedYears.isEmpty()) {
                SchoolYear latest = schoolYearRepository.findAllByOrderByStartDateDesc().stream()
                        .findFirst()
                        .orElseThrow(() -> GlobalException.of(ApiCode.NO_ACTIVE_SCHOOL_YEAR));
                throw GlobalException.of(
                        ApiCode.AGE_GROUP_CREATE_YEAR_NOT_PLANNED,
                        latest.getName(),
                        latest.getStatus().name());
            }
            List<SchoolYear> targets = plannedYears.stream()
                    .filter(y -> !ageGroupRepository.isInYear(y.getId(), ageGroup.getId()))
                    .toList();
            if (targets.isEmpty()) {
                throw GlobalException.of(ApiCode.AGE_GROUP_NAME_EXISTS);
            }
            targets.forEach(year -> addStandardGroup(year, ageGroup, normalized));
            AgeGroupDetailResponse response = detailInYear(targets.get(0).getId(), ageGroup.getId());
            log.info("{}|ageGroupId={}|END", logPrefix, ageGroup.getId());
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public AgeGroupDetailResponse updateAgeGroup(
            CurrentUser currentUser, Long ageGroupId, AgeGroupRequest request, Long schoolYearId) {
        String logPrefix = LOG_PREFIX + "|updateAgeGroup|userId=" + currentUser.userId() + "|ageGroupId=" + ageGroupId
                + "|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            schoolConfigAccess.checkPrincipal(currentUser);
            SchoolYear year = openYear(schoolYearId);
            if (!ageGroupRepository.isInYear(schoolYearId, ageGroupId)) {
                throw GlobalException.of(ApiCode.AGE_GROUP_NOT_FOUND);
            }
            AgeGroup ageGroup = ageGroupRepository
                    .findById(ageGroupId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.AGE_GROUP_NOT_FOUND));
            AgeGroupRequest normalized = ageGroup.isStandardGroup() ? standardRequest(ageGroup, request) : request;
            if (normalized.ageToMonths() <= normalized.ageFromMonths()) {
                throw GlobalException.of(ApiCode.AGE_RANGE_INVALID);
            }
            // Cần chốt 19/11/2026: sửa ở năm nào chỉ năm đó đổi; tên, độ tuổi không trùng trong cùng năm
            List<AgeGroupDetailResponse> inYear = yearDetails(schoolYearId);
            boolean keepsIdentity = ageGroup.isStandardGroup() && year.getStatus() == SchoolYearStatus.ACTIVE;
            if (keepsIdentity) {
                normalized = keepYearIdentity(normalized, inYear, ageGroupId);
            } else {
                // Tên, độ tuổi giữ nguyên thì không xét trùng: dữ liệu năm đã chốt từ trước
                checkNameInYear(inYear, normalized.name().trim(), ageGroupId);
                checkOverlapInYear(inYear, normalized.ageFromMonths(), normalized.ageToMonths(), ageGroupId);
            }
            checkMaxClassSize(ageGroupId, normalized.maxClassSize(), schoolYearId);
            checkRangeUnchangedWhenInUse(year, ageGroupId, inYear, normalized);
            saveYearInfo(year, ageGroup, normalized);
            ageGroupRepository.flush();
            AgeGroupDetailResponse response = detailInYear(schoolYearId, ageGroupId);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public AgeGroupDetailResponse updateAgeGroup(CurrentUser currentUser, Long ageGroupId, AgeGroupRequest request) {
        String logPrefix = LOG_PREFIX + "|updateAgeGroup|userId=" + currentUser.userId() + "|ageGroupId=" + ageGroupId;
        log.info("{}|START", logPrefix);
        try {
            schoolConfigAccess.checkPrincipal(currentUser);
            // Gọi không kèm năm (client cũ): sửa theo năm đang hoạt động
            var active = schoolYearRepository.findFirstByStatus(SchoolYearStatus.ACTIVE);
            if (active.isPresent() && ageGroupRepository.isInYear(active.get().getId(), ageGroupId)) {
                AgeGroupDetailResponse response = updateAgeGroup(
                        currentUser, ageGroupId, request, active.get().getId());
                log.info("{}|END", logPrefix);
                return response;
            }
            // Nhóm không ở năm đang hoạt động: sửa ở năm sắp diễn ra chứa nhóm; bảng chung (năm khác dùng) giữ nguyên
            SchoolYear planned = plannedYears().stream()
                    .filter(y -> ageGroupRepository.isInYear(y.getId(), ageGroupId))
                    .findFirst()
                    .orElseThrow(() -> GlobalException.of(ApiCode.AGE_GROUP_NOT_FOUND));
            AgeGroupDetailResponse response = updateAgeGroup(currentUser, ageGroupId, request, planned.getId());
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void deleteAgeGroup(CurrentUser currentUser, Long ageGroupId) {
        String logPrefix = LOG_PREFIX + "|deleteAgeGroup|userId=" + currentUser.userId() + "|ageGroupId=" + ageGroupId;
        log.info("{}|START", logPrefix);
        try {
            schoolConfigAccess.checkPrincipal(currentUser);
            AgeGroup ageGroup = ageGroupRepository
                    .findById(ageGroupId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.AGE_GROUP_NOT_FOUND));
            // Nhóm chuẩn của Bộ là danh mục dùng chung: không xóa qua API này
            if (ageGroup.isStandardGroup()) {
                throw GlobalException.of(ApiCode.AGE_GROUP_HAS_DEPENDENTS, "danh mục chuẩn của Bộ GD&ĐT");
            }
            // Nhóm tuổi dùng chung mọi năm học: xóa là mất ở cả năm khác, nên lỗi nêu rõ năm học và người đang dùng
            if (classroomRepository.countByAgeGroupId(ageGroupId) > 0) {
                throw GlobalException.of(
                        ApiCode.AGE_GROUP_HAS_DEPENDENTS,
                        "lớp"
                                + inYear(ageGroupRepository
                                        .findLatestClassYearId(ageGroupId)
                                        .orElse(null)));
            }
            var leader = ageGroupRepository.findLatestLeader(ageGroupId);
            if (leader.isPresent()) {
                String name = fullName(leader.get().getUserId());
                throw GlobalException.of(
                        ApiCode.AGE_GROUP_HAS_DEPENDENTS,
                        "tổ trưởng" + (name == null ? "" : " " + name)
                                + inYear(leader.get().getSchoolYearId()));
            }
            try {
                ageGroupRepository.delete(ageGroup);
                ageGroupRepository.flush();
            } catch (DataIntegrityViolationException integrityEx) {
                // Kế hoạch giáo dục, kết quả mong đợi... còn tham chiếu nhóm tuổi này
                throw GlobalException.withCause(ApiCode.AGE_GROUP_HAS_DEPENDENTS, integrityEx, "dữ liệu liên quan");
            }
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private String fullName(Long userId) {
        return roomRepository.findUserNames(Set.of(userId)).stream()
                .map(RoomRepository.UserName::getFullName)
                .findFirst()
                .orElse(null);
    }

    // Năm sắp diễn ra, sớm nhất trước
    private List<SchoolYear> plannedYears() {
        return schoolYearRepository.findAllByOrderByStartDateDesc().stream()
                .filter(y -> y.getStatus() == SchoolYearStatus.PLANNED)
                .sorted(Comparator.comparing(SchoolYear::getStartDate))
                .toList();
    }

    private SchoolYear findYear(Long schoolYearId) {
        return schoolYearRepository
                .findById(schoolYearId)
                .orElseThrow(() -> GlobalException.of(ApiCode.SCHOOL_YEAR_NOT_FOUND));
    }

    private SchoolYear openYear(Long schoolYearId) {
        SchoolYear year = findYear(schoolYearId);
        if (year.getStatus() == SchoolYearStatus.CLOSED) {
            throw GlobalException.of(ApiCode.SCHOOL_YEAR_CLOSED, year.getName());
        }
        return year;
    }

    // V148/V154 đã backfill mọi năm còn mở. Danh sách rỗng vì vậy là trạng thái hợp lệ
    // (HT đã bỏ hết nhóm khỏi năm), không được tự rơi về toàn bộ danh mục.
    private List<AgeGroup> yearGroups(Long schoolYearId) {
        List<Long> ids = ageGroupRepository.findYearAgeGroupIds(schoolYearId);
        return ids.isEmpty() ? List.of() : ageGroupRepository.findAllById(ids);
    }

    // Nhóm tuổi của năm kèm thông tin riêng của năm (V154), theo độ tuổi
    private List<AgeGroupDetailResponse> yearDetails(Long schoolYearId) {
        var info = YearAgeGroups.infoOf(ageGroupRepository, schoolYearId);
        return yearGroups(schoolYearId).stream()
                .map(schoolStructureMapper::toDetailResponse)
                .map(g -> YearAgeGroups.overlay(g, info))
                .sorted(Comparator.comparing((AgeGroupDetailResponse g) ->
                                g.ageFromMonths() == null ? Integer.MAX_VALUE : g.ageFromMonths())
                        .thenComparing(AgeGroupDetailResponse::sortOrder))
                .toList();
    }

    private AgeGroupDetailResponse detailInYear(Long schoolYearId, Long ageGroupId) {
        return yearDetails(schoolYearId).stream()
                .filter(g -> g.id().equals(ageGroupId))
                .findFirst()
                .orElseThrow(() -> GlobalException.of(ApiCode.AGE_GROUP_NOT_FOUND));
    }

    // Lưu thông tin cho năm; năm đang hoạt động thì cả bảng chung (module khác đọc bảng chung)
    private void saveYearInfo(SchoolYear year, AgeGroup ageGroup, AgeGroupRequest request) {
        ageGroupRepository.updateYearInfo(
                year.getId(),
                ageGroup.getId(),
                request.name().trim(),
                request.shortName().trim(),
                request.ageFromMonths().shortValue(),
                request.ageToMonths().shortValue(),
                YearAgeGroups.joinSessions(request.mealSessions()),
                request.maxClassSize().shortValue(),
                request.nutritionNote() == null ? "" : request.nutritionNote().trim());
        if (year.getStatus() == SchoolYearStatus.ACTIVE) {
            applyRequest(ageGroup, request);
        }
    }

    private static void checkNameInYear(List<AgeGroupDetailResponse> groups, String name, Long excludeId) {
        if (groups.stream()
                .anyMatch(g -> !g.id().equals(excludeId)
                        && g.name() != null
                        && g.name().equalsIgnoreCase(name))) {
            throw GlobalException.of(ApiCode.AGE_GROUP_NAME_EXISTS);
        }
    }

    private static void checkOverlapInYear(List<AgeGroupDetailResponse> groups, int from, int to, Long excludeId) {
        // Khoảng [from, to): hai nhóm trùng khi from1 < to2 và from2 < to1
        groups.stream()
                .filter(g -> excludeId == null || !g.id().equals(excludeId))
                .filter(g -> g.ageFromMonths() != null && g.ageToMonths() != null)
                .filter(g -> from < g.ageToMonths() && g.ageFromMonths() < to)
                .findFirst()
                .ifPresent(g -> {
                    throw GlobalException.of(
                            ApiCode.AGE_RANGE_OVERLAP,
                            g.shortName() + " (" + g.ageFromMonths() + "–" + g.ageToMonths() + " tháng)");
                });
    }

    private AgeGroup standardGroup(Long standardAgeGroupId) {
        if (standardAgeGroupId == null) {
            throw GlobalException.of(ApiCode.AGE_GROUP_STANDARD_REQUIRED);
        }
        AgeGroup group = ageGroupRepository
                .findById(standardAgeGroupId)
                .orElseThrow(() -> GlobalException.of(ApiCode.AGE_GROUP_STANDARD_INVALID));
        if (!group.isStandardGroup()
                || group.getAgeFromMonths() == null
                || group.getAgeToMonths() == null
                || group.getMaxClassSize() == null) {
            throw GlobalException.of(ApiCode.AGE_GROUP_STANDARD_INVALID);
        }
        return group;
    }

    private static AgeGroupRequest standardRequest(AgeGroup group, AgeGroupRequest request) {
        StandardAgeGroups.Standard standard = standardOf(group);
        if (request.maxClassSize() > standard.maxClassSize()) {
            throw GlobalException.of(ApiCode.AGE_GROUP_MAX_EXCEEDS_STANDARD, standard.name(), standard.maxClassSize());
        }
        checkMealSessions(standard, request.mealSessions());
        return new AgeGroupRequest(
                standard.name(),
                standard.shortName(),
                standard.ageFromMonths(),
                standard.ageToMonths(),
                request.mealSessions(),
                request.maxClassSize(),
                request.nutritionNote(),
                group.getId());
    }

    // Mã ngoài sáu mã chuẩn (dữ liệu cũ đánh dấu chuẩn) thì theo chính dòng nhóm đó
    private static StandardAgeGroups.Standard standardOf(AgeGroup group) {
        return StandardAgeGroups.of(group.getCode())
                .orElseGet(() -> new StandardAgeGroups.Standard(
                        group.getName(),
                        group.getShortName(),
                        group.getAgeFromMonths(),
                        group.getAgeToMonths(),
                        group.getMaxClassSize()));
    }

    private static void checkMealSessions(StandardAgeGroups.Standard standard, List<MealSession> sessions) {
        boolean nursery = standard.nursery();
        if (!new HashSet<>(StandardAgeGroups.mealSessions(nursery)).equals(new HashSet<>(sessions))) {
            throw GlobalException.of(
                    ApiCode.AGE_GROUP_MEAL_SESSIONS_INVALID,
                    standard.name(),
                    nursery ? "nhà trẻ" : "mẫu giáo",
                    nursery ? "bữa phụ sáng, bữa trưa, bữa chiều" : "bữa trưa, bữa chiều");
        }
    }

    // Năm đang hoạt động giữ tên, độ tuổi đã chốt của năm: chỉ đổi sĩ số, bữa, ghi chú (lớp đã có trẻ theo mốc cũ)
    private static AgeGroupRequest keepYearIdentity(
            AgeGroupRequest request, List<AgeGroupDetailResponse> inYear, Long ageGroupId) {
        return inYear.stream()
                .filter(g -> g.id().equals(ageGroupId) && g.ageFromMonths() != null && g.ageToMonths() != null)
                .findFirst()
                .map(g -> new AgeGroupRequest(
                        g.name(),
                        g.shortName(),
                        g.ageFromMonths(),
                        g.ageToMonths(),
                        request.mealSessions(),
                        request.maxClassSize(),
                        request.nutritionNote(),
                        request.standardAgeGroupId()))
                .orElse(request);
    }

    // Năm mới sao chép cấu hình năm trước: nhóm chuẩn lấy lại tên, độ tuổi, bữa theo chuẩn; sĩ số không vượt chuẩn
    private void applyStandards(Long schoolYearId) {
        Set<Long> standardIds = ageGroupRepository.findAllByStandardGroupTrueOrderBySortOrderAsc().stream()
                .map(AgeGroup::getId)
                .collect(Collectors.toSet());
        for (AgeGroupDetailResponse group : yearDetails(schoolYearId)) {
            if (!standardIds.contains(group.id())) {
                continue;
            }
            StandardAgeGroups.of(group.code())
                    .ifPresent(standard -> ageGroupRepository.updateYearInfo(
                            schoolYearId,
                            group.id(),
                            standard.name(),
                            standard.shortName(),
                            (short) standard.ageFromMonths(),
                            (short) standard.ageToMonths(),
                            YearAgeGroups.joinSessions(StandardAgeGroups.mealSessions(standard.nursery())),
                            (short) Math.min(
                                    group.maxClassSize() == null ? standard.maxClassSize() : group.maxClassSize(),
                                    standard.maxClassSize()),
                            group.nutritionNote() == null ? "" : group.nutritionNote()));
        }
    }

    // SCH: chỉ thêm được nhóm trong danh mục chuẩn của Bộ (Cần chốt 27/11/2026)
    private void addStandardGroup(SchoolYear year, AgeGroup standard, AgeGroupRequest request) {
        if (ageGroupRepository.isInYear(year.getId(), standard.getId())) {
            throw GlobalException.of(ApiCode.AGE_GROUP_NAME_EXISTS);
        }
        List<AgeGroupDetailResponse> inYear = yearDetails(year.getId());
        checkNameInYear(inYear, request.name().trim(), null);
        checkOverlapInYear(inYear, request.ageFromMonths(), request.ageToMonths(), null);
        ageGroupRepository.addToYear(year.getId(), standard.getId());
        saveYearInfo(year, standard, request);
        ageGroupRepository.flush();
    }

    private String inYear(Long schoolYearId) {
        return schoolYearId == null
                ? ""
                : schoolYearRepository
                        .findById(schoolYearId)
                        .map(y -> " ở năm học " + y.getName())
                        .orElse("");
    }

    // Không hạ sĩ số tối đa xuống dưới sĩ số/số trẻ của lớp năm đó thuộc nhóm tuổi
    private void checkMaxClassSize(Long ageGroupId, int maxClassSize, Long schoolYearId) {
        List<Classroom> classes = classroomRepository.findOpenYearClassesByAgeGroupId(ageGroupId).stream()
                .filter(c -> schoolYearId == null || schoolYearId.equals(c.getSchoolYearId()))
                .toList();
        if (classes.isEmpty()) {
            return;
        }
        Map<Long, Long> childCounts = classroomRepository
                .countActiveChildren(classes.stream().map(Classroom::getId).toList(), schoolConfigAccess.today())
                .stream()
                .collect(Collectors.toMap(
                        ClassroomRepository.ClassroomCount::getClassroomId,
                        ClassroomRepository.ClassroomCount::getTotal));
        String over = classes.stream()
                .filter(c ->
                        Math.max(c.getCapacity() == null ? 0 : c.getCapacity(), childCounts.getOrDefault(c.getId(), 0L))
                                > maxClassSize)
                .map(Classroom::getName)
                .collect(Collectors.joining(", "));
        if (!over.isEmpty()) {
            throw GlobalException.of(ApiCode.AGE_GROUP_MAX_SIZE_CONFLICT, over, maxClassSize);
        }
    }

    // Nhóm đã có trẻ ở năm đang hoạt động thì giữ độ tuổi: lớp và kế hoạch giáo dục ghép theo khoảng tháng
    private void checkRangeUnchangedWhenInUse(
            SchoolYear year, Long ageGroupId, List<AgeGroupDetailResponse> inYear, AgeGroupRequest request) {
        if (year.getStatus() != SchoolYearStatus.ACTIVE) {
            return;
        }
        boolean changed = inYear.stream()
                .anyMatch(g -> g.id().equals(ageGroupId)
                        && (!request.ageFromMonths().equals(g.ageFromMonths())
                                || !request.ageToMonths().equals(g.ageToMonths())));
        if (!changed) {
            return;
        }
        List<Long> classIds = classroomRepository.findOpenYearClassesByAgeGroupId(ageGroupId).stream()
                .filter(c -> year.getId().equals(c.getSchoolYearId()))
                .map(Classroom::getId)
                .toList();
        if (!classIds.isEmpty()
                && !classroomRepository
                        .countActiveChildren(classIds, schoolConfigAccess.today())
                        .isEmpty()) {
            throw GlobalException.of(ApiCode.AGE_GROUP_RANGE_LOCKED);
        }
    }

    private static void applyRequest(AgeGroup ageGroup, AgeGroupRequest request) {
        ageGroup.changeInfo(
                request.name().trim(),
                request.shortName().trim(),
                request.ageFromMonths().shortValue(),
                request.ageToMonths().shortValue(),
                request.mealSessions(),
                request.maxClassSize().shortValue(),
                request.nutritionNote() == null ? "" : request.nutritionNote().trim());
    }

    private static Comparator<AgeGroup> ageOrder() {
        return Comparator.comparing(
                        (AgeGroup g) -> g.getAgeFromMonths() == null ? Short.MAX_VALUE : g.getAgeFromMonths())
                .thenComparing(AgeGroup::getSortOrder);
    }
}
