package com.carenest.service.organization.impl;

import com.carenest.dto.organization.AgeGroupDetailResponse;
import com.carenest.dto.organization.YearSetupResponse;
import com.carenest.entity.organization.Campus;
import com.carenest.entity.organization.Classroom;
import com.carenest.entity.organization.SchoolYear;
import com.carenest.entity.organization.StaffAssignment;
import com.carenest.exception.GlobalException;
import com.carenest.mapper.organization.SchoolStructureMapper;
import com.carenest.repository.organization.AgeGroupRepository;
import com.carenest.repository.organization.AttendanceCutoffRepository;
import com.carenest.repository.organization.CampusRepository;
import com.carenest.repository.organization.ClassroomRepository;
import com.carenest.repository.organization.RoomRepository;
import com.carenest.repository.organization.SchoolYearRepository;
import com.carenest.repository.organization.StaffAssignmentRepository;
import com.carenest.service.organization.YearSetupService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.SchoolYearStatus;
import com.carenest.utils.enums.StaffRole;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class YearSetupServiceImpl implements YearSetupService {
    private static final String LOG_PREFIX = "[YearSetupServiceImpl]";

    private final SchoolYearRepository schoolYearRepository;
    private final ClassroomRepository classroomRepository;
    private final RoomRepository roomRepository;
    private final AgeGroupRepository ageGroupRepository;
    private final YearSnapshotReader yearSnapshotReader;
    private final CampusRepository campusRepository;
    private final StaffAssignmentRepository staffAssignmentRepository;
    private final AttendanceCutoffRepository attendanceCutoffRepository;
    private final SchoolConfigAccess schoolConfigAccess;
    private final SchoolStructureMapper schoolStructureMapper;

    @Override
    public YearSetupResponse getYearSetup(Long schoolYearId) {
        String logPrefix = LOG_PREFIX + "|getYearSetup|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            SchoolYear year = schoolYearRepository
                    .findById(schoolYearId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.SCHOOL_YEAR_NOT_FOUND));
            SchoolYear source = schoolYearRepository
                    .findFirstByStatus(SchoolYearStatus.ACTIVE)
                    .filter(active -> !active.getId().equals(year.getId()))
                    .orElse(null);
            LocalDate today = schoolConfigAccess.today();
            List<AgeGroupDetailResponse> ageGroups = yearSnapshotReader.yearAgeGroups(year.getId());
            // Điểm trường của năm (V151); migration đã backfill, rỗng nghĩa là năm chưa chọn điểm trường nào
            Set<Long> yearCampusIds = Set.copyOf(campusRepository.findYearCampusIds(year.getId()));
            Map<Long, CampusRepository.YearCampusInfo> yearCampusInfo =
                    campusRepository.findYearCampusInfo(year.getId()).stream()
                            .collect(Collectors.toMap(CampusRepository.YearCampusInfo::getCampusId, info -> info));
            List<Campus> campuses = campusRepository.findAllByOrderByMainDescCodeAsc().stream()
                    .filter(c -> yearCampusIds.contains(c.getId()))
                    .toList();
            LocalDate leaderFrom = today.isAfter(year.getStartDate()) ? today : year.getStartDate();
            // Năm sắp tới: PHT phụ trách tính tại ngày bắt đầu năm học (phân công cho năm mới bắt đầu từ ngày đó)
            Set<Long> campusesWithVicePrincipal = campusRepository.findActiveCampusStaff(leaderFrom).stream()
                    .filter(s -> StaffRole.VICE_PRINCIPAL.name().equals(s.getStaffRole()))
                    .map(CampusRepository.CampusStaff::getCampusId)
                    .collect(Collectors.toSet());
            Set<Long> ageGroupsWithLeader =
                    staffAssignmentRepository
                            .findCurrentTeamLeaders(year.getId(), year.getEndDate(), leaderFrom)
                            .stream()
                            .map(StaffAssignment::getAgeGroupId)
                            .collect(Collectors.toSet());
            YearSetupResponse response = new YearSetupResponse(
                    toYear(year),
                    source == null ? null : toYear(source),
                    // Năm sắp tới xét tại ngày cuối năm: phân công đã cắt trước / ngay ngày đầu (đổi vai trò) không còn
                    // tính
                    setupClasses(
                            year.getId(), year.getStatus() == SchoolYearStatus.PLANNED ? year.getEndDate() : today),
                    source == null ? List.of() : setupClasses(source.getId(), today),
                    ageGroups,
                    campuses.stream()
                            .map(c -> {
                                CampusRepository.YearCampusInfo info = yearCampusInfo.get(c.getId());
                                String name = info == null || info.getShortName() == null
                                        ? c.getShortName()
                                        : info.getShortName();
                                return new YearSetupResponse.CampusBrief(c.getId(), name);
                            })
                            .toList(),
                    // Điểm trường đã ngừng hoạt động không cần PHT (ngừng thì đã phải gỡ PHT, CFG-CP-01)
                    campuses.stream()
                            .filter(c -> {
                                CampusRepository.YearCampusInfo info = yearCampusInfo.get(c.getId());
                                return info != null && "ACTIVE".equals(info.getStatus());
                            })
                            .map(Campus::getId)
                            .filter(id -> !campusesWithVicePrincipal.contains(id))
                            .toList(),
                    ageGroupsWithLeader,
                    !attendanceCutoffRepository
                            .findAllBySchoolYearIdOrderByIdDesc(year.getId())
                            .isEmpty());
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private List<YearSetupResponse.SetupClass> setupClasses(Long schoolYearId, LocalDate asOf) {
        List<Classroom> classes = classroomRepository.findAllBySchoolYearIdOrderByCampusIdAscNameAsc(schoolYearId);
        if (classes.isEmpty()) {
            return List.of();
        }
        Map<Long, RoomRepository.YearRoomInfo> rooms = roomRepository.findYearRoomInfo(schoolYearId).stream()
                .collect(Collectors.toMap(RoomRepository.YearRoomInfo::getRoomId, room -> room));
        List<StaffAssignment> assigned = staffAssignmentRepository.findCurrentTeachers(
                classes.stream().map(Classroom::getId).toList(), asOf);
        // SCH-04: giáo viên bị khóa tài khoản không tính là đủ giáo viên, kể cả làm phụ trách chính
        Set<Long> locked = assigned.isEmpty()
                ? Set.of()
                : Set.copyOf(staffAssignmentRepository.findInactiveUserIds(
                        assigned.stream().map(StaffAssignment::getUserId).collect(Collectors.toSet())));
        Map<Long, List<StaffAssignment>> teachers = assigned.stream()
                // SCH-04, AUTH-24: dạy thay không tính là đủ giáo viên
                .filter(a -> !a.isSubstitute() && !locked.contains(a.getUserId()))
                .collect(Collectors.groupingBy(StaffAssignment::getClassroomId));
        return classes.stream()
                .map(c -> {
                    RoomRepository.YearRoomInfo room = c.getRoomId() == null ? null : rooms.get(c.getRoomId());
                    List<StaffAssignment> rows = teachers.getOrDefault(c.getId(), List.of());
                    return new YearSetupResponse.SetupClass(
                            c.getId(),
                            c.getName(),
                            c.getCampusId(),
                            c.getAgeGroupId(),
                            c.getCapacity() == null ? null : c.getCapacity().intValue(),
                            c.getRoomId(),
                            room == null || room.getCapacity() == null
                                    ? null
                                    : room.getCapacity().intValue(),
                            (int) rows.stream()
                                    .map(StaffAssignment::getUserId)
                                    .distinct()
                                    .count(),
                            rows.stream().anyMatch(StaffAssignment::isHomeroom));
                })
                .toList();
    }

    private static YearSetupResponse.Year toYear(SchoolYear year) {
        return new YearSetupResponse.Year(
                year.getId(), year.getName(), year.getStatus(), year.getStartDate(), year.getEndDate());
    }
}
