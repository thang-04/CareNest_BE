package com.carenest.service.organization.impl;

import com.carenest.dto.organization.AgeGroupDetailResponse;
import com.carenest.dto.organization.AssignmentHistoryResponse;
import com.carenest.dto.organization.ClassTeachersRequest;
import com.carenest.dto.organization.ClassTeachersResponse;
import com.carenest.dto.organization.TeacherAssignmentResponse;
import com.carenest.dto.organization.TeacherCandidateResponse;
import com.carenest.dto.organization.TeamLeaderRequest;
import com.carenest.dto.organization.TeamLeaderResponse;
import com.carenest.dto.organization.UnavailableSubstituteResponse;
import com.carenest.entity.organization.Classroom;
import com.carenest.entity.organization.SchoolYear;
import com.carenest.entity.organization.StaffAssignment;
import com.carenest.entity.organization.TeacherWorkCampus;
import com.carenest.exception.GlobalException;
import com.carenest.mapper.organization.SchoolStructureMapper;
import com.carenest.repository.organization.AgeGroupRepository;
import com.carenest.repository.organization.ClassroomRepository;
import com.carenest.repository.organization.RoomRepository;
import com.carenest.repository.organization.SchoolYearRepository;
import com.carenest.repository.organization.StaffAssignmentRepository;
import com.carenest.repository.organization.TeacherWorkCampusRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.CampusAccessPolicy;
import com.carenest.service.notification.NotificationService;
import com.carenest.service.organization.TeacherAssignmentService;
import com.carenest.service.organization.TeacherDirectory;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.NotificationType;
import com.carenest.utils.enums.Permission;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class TeacherAssignmentServiceImpl implements TeacherAssignmentService {
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String LOG_PREFIX = "[TeacherAssignmentServiceImpl]";

    private final StaffAssignmentRepository staffAssignmentRepository;
    private final TeacherWorkCampusRepository teacherWorkCampusRepository;
    private final ClassroomRepository classroomRepository;
    private final SchoolYearRepository schoolYearRepository;
    private final AgeGroupRepository ageGroupRepository;
    private final RoomRepository roomRepository;
    private final TeacherDirectory teacherDirectory;
    private final YearSnapshotReader yearSnapshotReader;
    private final SchoolConfigAccess schoolConfigAccess;
    private final CampusAccessPolicy campusAccessPolicy;
    private final SchoolStructureMapper schoolStructureMapper;
    private final TeacherClassRules teacherClassRules;
    private final SubstituteCoverageRule substituteCoverageRule;
    private final NotificationService notificationService;

    @Override
    @Transactional(readOnly = true)
    public TeacherAssignmentResponse getTeacherAssignments(
            CurrentUser currentUser, Long schoolYearId, String campusParam) {
        String logPrefix = LOG_PREFIX + "|getTeacherAssignments|userId=" + currentUser.userId() + "|schoolYearId="
                + schoolYearId + "|campusId=" + campusParam;
        log.info("{}|START", logPrefix);
        try {
            Long campusId = parseCampusId(campusParam);
            schoolConfigAccess.checkCanViewSchool(currentUser);
            SchoolYear year = findYear(schoolYearId);
            schoolConfigAccess.checkYearVisible(currentUser, year);
            List<Classroom> classes =
                    classroomRepository.findAllBySchoolYearIdOrderByCampusIdAscNameAsc(year.getId()).stream()
                            .filter(c -> campusId == null || c.getCampusId().equals(campusId))
                            .filter(c -> campusAccessPolicy.canEditCampus(
                                    currentUser, Permission.STAFF_ASSIGNMENT_MANAGE, c.getCampusId()))
                            .toList();
            Set<Long> visibleCampusIds =
                    classes.stream().map(Classroom::getCampusId).collect(Collectors.toSet());
            List<TeacherCandidateResponse> everyTeacher = teacherDirectory.findTeachers(schoolConfigAccess.today());
            List<TeacherCandidateResponse> teachers = everyTeacher.stream()
                    .filter(t ->
                            t.campusIds().isEmpty() || t.campusIds().stream().anyMatch(visibleCampusIds::contains))
                    .toList();
            TeacherAssignmentResponse response = new TeacherAssignmentResponse(
                    schoolStructureMapper.toDetailResponse(year, classroomRepository.countBySchoolYearId(year.getId())),
                    yearSnapshotReader.yearAgeGroups(year.getId()),
                    toClassTeachers(classes, asOf(year)),
                    teachers,
                    // Người xem không phụ trách lớp nào thì không cần danh sách dạy thay
                    classes.isEmpty() ? List.of() : everyTeacher);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<UnavailableSubstituteResponse> getUnavailableSubstitutes(
            CurrentUser currentUser, Long classId, LocalDate from, LocalDate to) {
        String logPrefix =
                LOG_PREFIX + "|getUnavailableSubstitutes|userId=" + currentUser.userId() + "|classId=" + classId;
        log.info("{}|START", logPrefix);
        try {
            Classroom classroom = classroomRepository
                    .findById(classId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_NOT_FOUND));
            if (!campusAccessPolicy.canEditCampus(
                    currentUser, Permission.STAFF_ASSIGNMENT_MANAGE, classroom.getCampusId())) {
                throw GlobalException.of(ApiCode.STAFF_ASSIGNMENT_MANAGE_DENIED);
            }
            schoolConfigAccess.checkYearVisible(currentUser, findYear(classroom.getSchoolYearId()));
            if (to.isBefore(from) || to.isAfter(from.plusYears(1))) {
                throw GlobalException.of(ApiCode.ASSIGNMENT_END_BEFORE_START);
            }
            List<UnavailableSubstituteResponse> result =
                    teacherDirectory.findTeachers(schoolConfigAccess.today()).stream()
                            .map(t -> unavailable(t.id(), classId, from, to))
                            .filter(Objects::nonNull)
                            .toList();
            log.info("{}|count={}|END", logPrefix, result.size());
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    // Cùng các điều kiện lúc lưu dạy thay; null = chọn được
    private UnavailableSubstituteResponse unavailable(Long teacherId, Long classId, LocalDate from, LocalDate to) {
        if (staffAssignmentRepository.existsTeacherInClassBetween(teacherId, classId, from, to)) {
            return new UnavailableSubstituteResponse(teacherId, "Đang đứng lớp này");
        }
        if (staffAssignmentRepository.existsSubstituteInOtherClassBetween(teacherId, classId, from, to)) {
            return new UnavailableSubstituteResponse(teacherId, "Đang dạy thay lớp khác");
        }
        try {
            substituteCoverageRule.checkLeaving(teacherId, classId, from, to);
            return null;
        } catch (GlobalException ex) {
            return new UnavailableSubstituteResponse(teacherId, "Lớp đang dạy sẽ thiếu giáo viên");
        }
    }

    @Override
    public ClassTeachersResponse assignClassTeachers(
            CurrentUser currentUser, Long classId, ClassTeachersRequest request) {
        String logPrefix = LOG_PREFIX + "|assignClassTeachers|userId=" + currentUser.userId() + "|classId=" + classId;
        log.info("{}|START", logPrefix);
        try {
            Classroom classroom = classroomRepository
                    .findById(classId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_NOT_FOUND));
            // HT mọi lớp; PHT theo scope CAMPUS/SCHOOL mà HT cấp cho STAFF_ASSIGNMENT_MANAGE.
            if (!campusAccessPolicy.canEditCampus(
                    currentUser, Permission.STAFF_ASSIGNMENT_MANAGE, classroom.getCampusId())) {
                throw GlobalException.of(ApiCode.STAFF_ASSIGNMENT_MANAGE_DENIED);
            }
            SchoolYear year = findYear(classroom.getSchoolYearId());
            // CFG-YR-05: năm chưa tới ngày mở chuẩn bị chỉ HT thấy, PHT không xếp GV được
            schoolConfigAccess.checkYearVisible(currentUser, year);
            SchoolYearRules.checkOpen(year);
            checkNotPastEnd(year);
            Set<Long> teacherIds = new HashSet<>(request.teacherIds());
            // AUTH-24: tuần tự hóa với các phân công đồng thời khác của lớp / GV trước khi đọc hiện trạng
            teacherClassRules.lockForAssignment(classroom, teacherIds);
            LocalDate start = effectiveStart(year);
            List<StaffAssignment> current =
                    staffAssignmentRepository.findCurrentTeachers(List.of(classId), schoolConfigAccess.today());
            // Danh sách rỗng: gỡ toàn bộ giáo viên (phân công đã chạy kết thúc hôm trước, lịch sử giữ lại).
            // Năm đang học thì lớp phải còn giáo viên: chỉ gỡ kèm người thay thế (Cần chốt 22/10/2026)
            // Ngoại lệ (Cần chốt 30/11/2026): lớp không còn trẻ thì Hiệu trưởng gỡ hết để giáo viên dạy lớp khác
            if (teacherIds.isEmpty()
                    && year.getStatus() == SchoolYearStatus.ACTIVE
                    && !(schoolConfigAccess.isPrincipal(currentUser)
                            && classroomRepository.countCurrentAndArrivingChildren(classId, schoolConfigAccess.today())
                                    == 0)) {
                throw GlobalException.of(ApiCode.REPLACEMENT_TEACHER_REQUIRED);
            }
            if (teacherIds.isEmpty()) {
                current.forEach(assignment -> endOrRemove(assignment, start));
                staffAssignmentRepository.flush();
                ClassTeachersResponse response =
                        toClassTeachers(List.of(classroom), asOf(year)).getFirst();
                log.info("{}|removedAll|END", logPrefix);
                return response;
            }
            if (teacherIds.size() != request.teacherIds().size()) {
                throw GlobalException.of(ApiCode.TEACHERS_MUST_DIFFER);
            }
            // SCH-04 (Cần chốt 18/11/2026): mỗi lớp tối đa 3 GV; năm đang học từ 2 GV, có GV phụ trách chính; năm sắp
            // tới xếp dần
            if (teacherIds.size() > 3) {
                throw GlobalException.of(ApiCode.CLASS_TOO_MANY_TEACHERS);
            }
            if (year.getStatus() == SchoolYearStatus.ACTIVE) {
                if (teacherIds.size() < 2) {
                    throw GlobalException.of(ApiCode.CLASS_NEEDS_TWO_TEACHERS);
                }
                if (request.homeroomTeacherId() == null) {
                    throw GlobalException.of(ApiCode.HOMEROOM_REQUIRED);
                }
            }
            // AUTH-24: năm mở, tài khoản hoạt động; PHT chỉ xếp GV thuộc điểm trường của lớp, HT mọi điểm trường
            teacherClassRules.checkTeachers(
                    classroom,
                    year,
                    teacherIds,
                    schoolConfigAccess.today(),
                    schoolConfigAccess.isPrincipal(currentUser)
                            || currentUser.hasSchoolWidePermission(Permission.STAFF_ASSIGNMENT_MANAGE));
            // Lớp còn 1 giáo viên mà không chọn chủ nhiệm (vd. vừa gỡ chủ nhiệm) ⇒ người còn lại làm chủ nhiệm
            Long homeroomId = request.homeroomTeacherId() == null && teacherIds.size() == 1
                    ? teacherIds.iterator().next()
                    : request.homeroomTeacherId();
            // Chủ nhiệm không bắt buộc khi lưu (chọn sau được); có chọn thì phải là giáo viên của lớp
            if (homeroomId != null && !teacherIds.contains(homeroomId)) {
                throw GlobalException.of(ApiCode.HOMEROOM_NOT_IN_CLASS);
            }
            // GV đang đứng lớp giữ nguyên; người mới thêm (kể cả đang dạy thay lớp này) phải chưa dạy chính lớp khác
            Set<Long> added = new HashSet<>(teacherIds);
            current.stream().filter(a -> !a.isSubstitute()).forEach(a -> added.remove(a.getUserId()));
            teacherClassRules.checkOneMainClass(classroom, year, added, schoolConfigAccess.today());
            Set<Long> kept = new HashSet<>();
            for (StaffAssignment assignment : current) {
                if (assignment.isSubstitute()) {
                    // Đợt dạy thay không thuộc danh sách này: giữ nguyên, trừ khi người đó thành giáo viên của lớp
                    if (teacherIds.contains(assignment.getUserId())) {
                        endOrRemove(assignment, start);
                    }
                    continue;
                }
                if (teacherIds.contains(assignment.getUserId()) && kept.add(assignment.getUserId())) {
                    assignment.markHomeroom(assignment.getUserId().equals(homeroomId));
                } else {
                    endOrRemove(assignment, start);
                }
            }
            for (Long teacherId : teacherIds) {
                if (!kept.contains(teacherId)) {
                    staffAssignmentRepository.save(StaffAssignment.teacher(
                            teacherId,
                            classId,
                            teacherId.equals(homeroomId),
                            start,
                            year.getEndDate(),
                            currentUser.userId()));
                }
            }
            staffAssignmentRepository.flush();
            moveWorkCampus(teacherIds, classroom.getCampusId(), currentUser.userId());
            // OBS-31: báo giáo viên mới được phân công vào lớp
            if (!added.isEmpty()) {
                notificationService.notifyUsers(
                        added,
                        NotificationType.STAFF_ASSIGNED,
                        "Phân công lớp mới",
                        "Cô được phân công dạy lớp " + classroom.getName() + " năm học " + year.getName() + ", từ ngày "
                                + DMY.format(start) + ".",
                        "/attendance",
                        false);
            }
            ClassTeachersResponse response =
                    toClassTeachers(List.of(classroom), asOf(year)).getFirst();
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    // AUTH-15 (Q1=b, chốt 21/11/2026): dạy chính lớp ở cơ sở khác ⇒ cơ sở công tác chuyển theo lớp (dạy thay không đổi)
    private void moveWorkCampus(Collection<Long> teacherIds, Long campusId, Long updatedBy) {
        Map<Long, TeacherWorkCampus> current = teacherWorkCampusRepository.findByUserIdIn(teacherIds).stream()
                .collect(Collectors.toMap(TeacherWorkCampus::getUserId, Function.identity()));
        for (Long teacherId : teacherIds) {
            TeacherWorkCampus workCampus = current.get(teacherId);
            if (workCampus == null) {
                teacherWorkCampusRepository.save(TeacherWorkCampus.of(teacherId, campusId, updatedBy));
            } else if (!campusId.equals(workCampus.getCampusId())) {
                workCampus.moveTo(campusId, updatedBy);
            }
        }
    }

    @Override
    @Transactional(readOnly = true)
    public TeamLeaderResponse getTeamLeaders(CurrentUser currentUser, Long schoolYearId) {
        String logPrefix =
                LOG_PREFIX + "|getTeamLeaders|userId=" + currentUser.userId() + "|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            schoolConfigAccess.checkCanViewSchool(currentUser);
            SchoolYear year = findYear(schoolYearId);
            schoolConfigAccess.checkYearVisible(currentUser, year);
            TeamLeaderResponse response = toTeamLeaderResponse(year);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public TeamLeaderResponse assignTeamLeader(CurrentUser currentUser, TeamLeaderRequest request) {
        String logPrefix = LOG_PREFIX + "|assignTeamLeader|userId=" + currentUser.userId() + "|schoolYearId="
                + request.schoolYearId() + "|ageGroupId=" + request.ageGroupId();
        log.info("{}|START", logPrefix);
        try {
            schoolConfigAccess.checkPrincipal(currentUser);
            SchoolYear year = findYear(request.schoolYearId());
            SchoolYearRules.checkOpen(year);
            checkNotPastEnd(year);
            // Tổ trưởng chỉ cho nhóm tuổi có trong đúng năm học đó. Migration đã backfill dữ liệu cũ.
            List<Long> yearGroups = ageGroupRepository.findYearAgeGroupIds(year.getId());
            if (!ageGroupRepository.existsById(request.ageGroupId()) || !yearGroups.contains(request.ageGroupId())) {
                throw GlobalException.of(ApiCode.AGE_GROUP_NOT_FOUND);
            }
            if (request.userId() != null) {
                teacherClassRules.checkAccountsActive(Set.of(request.userId()));
            }
            if (request.userId() != null
                    && teacherDirectory.findTeachers(schoolConfigAccess.today()).stream()
                            .noneMatch(t -> t.id().equals(request.userId()))) {
                throw GlobalException.of(ApiCode.TEAM_LEADER_INVALID);
            }
            LocalDate start = effectiveStart(year);
            schoolYearRepository.findForUpdate(year.getId());
            // 1 tổ trưởng/nhóm tuổi/năm cho cả trường; 1 giáo viên làm tổ trưởng tối đa 1 nhóm tuổi trong năm
            for (StaffAssignment leader : currentLeaders(year)) {
                boolean sameGroup = leader.getAgeGroupId().equals(request.ageGroupId());
                boolean sameUser = leader.getUserId().equals(request.userId());
                if (sameGroup && sameUser) {
                    staffAssignmentRepository.flush();
                    log.info("{}|unchanged|END", logPrefix);
                    return toTeamLeaderResponse(year);
                }
                if (sameGroup || sameUser) {
                    endOrRemove(leader, start);
                }
            }
            if (request.userId() != null) {
                staffAssignmentRepository.save(StaffAssignment.teamLeader(
                        request.userId(),
                        request.ageGroupId(),
                        year.getId(),
                        start,
                        year.getEndDate(),
                        currentUser.userId()));
            }
            staffAssignmentRepository.flush();
            // OBS-31: báo tổ trưởng mới được phân công
            if (request.userId() != null) {
                String group = ageGroupRepository
                        .findById(request.ageGroupId())
                        .map(g -> g.getName())
                        .orElse("");
                notificationService.notifyUsers(
                        Set.of(request.userId()),
                        NotificationType.STAFF_ASSIGNED,
                        "Phân công tổ trưởng",
                        "Cô được phân công làm tổ trưởng " + group + " năm học " + year.getName() + ", từ ngày "
                                + DMY.format(start) + ".",
                        "/education/plan-reviews",
                        false);
            }
            TeamLeaderResponse response = toTeamLeaderResponse(year);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    // Phân công đã có hiệu lực ⇒ kết thúc trước ngày bắt đầu mới (giữ lịch sử quyền); chưa có hiệu lực ⇒ xóa
    @Override
    public List<AssignmentHistoryResponse> getClassTeacherHistory(CurrentUser currentUser, Long classId) {
        String logPrefix =
                LOG_PREFIX + "|getClassTeacherHistory|userId=" + currentUser.userId() + "|classId=" + classId;
        log.info("{}|START", logPrefix);
        try {
            Classroom classroom = classroomRepository
                    .findById(classId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_NOT_FOUND));
            if (!campusAccessPolicy.canEditCampus(
                    currentUser, Permission.STAFF_ASSIGNMENT_MANAGE, classroom.getCampusId())) {
                throw GlobalException.of(ApiCode.STAFF_ASSIGNMENT_MANAGE_DENIED);
            }
            schoolConfigAccess.checkYearVisible(currentUser, findYear(classroom.getSchoolYearId()));
            List<AssignmentHistoryResponse> history = toHistory(staffAssignmentRepository.findTeacherHistory(classId));
            log.info("{}|END", logPrefix);
            return history;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public List<AssignmentHistoryResponse> getTeamLeaderHistory(
            CurrentUser currentUser, Long ageGroupId, Long schoolYearId) {
        String logPrefix = LOG_PREFIX + "|getTeamLeaderHistory|userId=" + currentUser.userId() + "|ageGroupId="
                + ageGroupId + "|schoolYearId=" + schoolYearId;
        log.info("{}|START", logPrefix);
        try {
            schoolConfigAccess.checkCanViewSchool(currentUser);
            if (!ageGroupRepository.existsById(ageGroupId)) {
                throw GlobalException.of(ApiCode.AGE_GROUP_NOT_FOUND);
            }
            SchoolYear year = findYear(schoolYearId);
            schoolConfigAccess.checkYearVisible(currentUser, year);
            List<AssignmentHistoryResponse> history = toHistory(staffAssignmentRepository.findTeamLeaderHistory(
                    ageGroupId, year.getId(), year.getStartDate(), year.getEndDate()));
            log.info("{}|END", logPrefix);
            return history;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private List<AssignmentHistoryResponse> toHistory(List<StaffAssignment> rows) {
        Set<Long> userIds = new HashSet<>();
        rows.forEach(a -> {
            userIds.add(a.getUserId());
            if (a.getAssignedBy() != null) {
                userIds.add(a.getAssignedBy());
            }
        });
        Map<Long, String> names = userIds.isEmpty()
                ? Map.of()
                : roomRepository.findUserNames(userIds).stream()
                        .collect(Collectors.toMap(
                                RoomRepository.UserName::getUserId, RoomRepository.UserName::getFullName));
        LocalDate today = schoolConfigAccess.today();
        return rows.stream()
                .map(a -> new AssignmentHistoryResponse(
                        a.getId(),
                        a.getUserId(),
                        names.get(a.getUserId()),
                        a.isHomeroom(),
                        a.getValidFrom(),
                        a.getValidTo(),
                        a.getValidTo() == null || !a.getValidTo().isBefore(today),
                        a.getAssignedBy(),
                        a.getAssignedBy() == null ? null : names.get(a.getAssignedBy()),
                        a.getCreatedAt()))
                .toList();
    }

    private void endOrRemove(StaffAssignment assignment, LocalDate start) {
        if (assignment.getValidFrom().isBefore(start)) {
            assignment.endBefore(start);
        } else {
            staffAssignmentRepository.delete(assignment);
        }
    }

    // SCH-04: năm đã qua ngày kết thúc (HT chưa đóng) ⇒ phân công mới sẽ bắt đầu sau ngày kết thúc năm, không hợp lệ
    private void checkNotPastEnd(SchoolYear year) {
        if (schoolConfigAccess.today().isAfter(year.getEndDate())) {
            throw GlobalException.of(ApiCode.ASSIGNMENT_YEAR_ENDED, year.getName(), DMY.format(year.getEndDate()));
        }
    }

    // Năm đang chạy: áp dụng từ hôm nay; năm sắp tới: từ ngày mở chuẩn bị (CFG-YR-05) để GV / Tổ trưởng soạn giáo án
    private LocalDate effectiveStart(SchoolYear year) {
        LocalDate today = schoolConfigAccess.today();
        if (today.isAfter(year.getStartDate())) {
            return today;
        }
        if (year.getStatus() == SchoolYearStatus.PLANNED) {
            LocalDate prep = year.getPrepDate().isAfter(year.getStartDate()) ? year.getStartDate() : year.getPrepDate();
            // Ngày mở chuẩn bị không được chồng lên năm trước (dữ liệu cũ thiếu ngày này)
            for (SchoolYear other : schoolYearRepository.findAllByOrderByStartDateDesc()) {
                if (other.getEndDate().isBefore(year.getStartDate()) && !prep.isAfter(other.getEndDate())) {
                    prep = other.getEndDate().plusDays(1);
                }
            }
            return today.isAfter(prep) ? today : prep;
        }
        return year.getStartDate();
    }

    private List<StaffAssignment> currentLeaders(SchoolYear year) {
        return staffAssignmentRepository.findCurrentTeamLeaders(year.getId(), year.getEndDate(), effectiveStart(year));
    }

    private TeamLeaderResponse toTeamLeaderResponse(SchoolYear year) {
        List<StaffAssignment> leaders = currentLeaders(year);
        List<TeacherCandidateResponse> teachers = teacherDirectory.findTeachers(schoolConfigAccess.today());
        Set<Long> userIds = leaders.stream().map(StaffAssignment::getUserId).collect(Collectors.toSet());
        Map<Long, String> names = userIds.isEmpty()
                ? Map.of()
                : roomRepository.findUserNames(userIds).stream()
                        .collect(Collectors.toMap(
                                RoomRepository.UserName::getUserId, RoomRepository.UserName::getFullName));
        Map<Long, Long> leadsByUser = leaders.stream()
                .collect(Collectors.toMap(StaffAssignment::getUserId, StaffAssignment::getAgeGroupId, (a, b) -> a));
        Map<Long, Long> classCounts =
                classroomRepository.findAllBySchoolYearIdOrderByCampusIdAscNameAsc(year.getId()).stream()
                        .filter(c -> c.getAgeGroupId() != null)
                        .collect(Collectors.groupingBy(Classroom::getAgeGroupId, Collectors.counting()));
        List<AgeGroupDetailResponse> groups = yearSnapshotReader.yearAgeGroups(year.getId());
        Map<Long, String> groupNames = groups.stream()
                .collect(Collectors.toMap(AgeGroupDetailResponse::id, AgeGroupDetailResponse::shortName));
        Map<Long, Long> teacherCampus = teachers.stream()
                .filter(t -> t.campusId() != null)
                .collect(Collectors.toMap(TeacherCandidateResponse::id, TeacherCandidateResponse::campusId));
        return new TeamLeaderResponse(
                year.getId(),
                leaders.stream()
                        .map(l -> new TeamLeaderResponse.Leader(
                                l.getAgeGroupId(),
                                l.getUserId(),
                                names.get(l.getUserId()),
                                teacherCampus.get(l.getUserId())))
                        .toList(),
                groups.stream()
                        .map(g -> new TeamLeaderResponse.LeaderGroup(
                                g.id(),
                                g.code(),
                                g.name(),
                                g.shortName(),
                                g.ageFromMonths(),
                                g.ageToMonths(),
                                g.mealSessions(),
                                g.maxClassSize(),
                                classCounts.getOrDefault(g.id(), 0L)))
                        .toList(),
                teachers.stream()
                        .map(t -> {
                            Long leads = leadsByUser.get(t.id());
                            return new TeamLeaderResponse.Candidate(
                                    t.id(),
                                    t.fullName(),
                                    t.campusId(),
                                    t.campusIds(),
                                    leads,
                                    leads == null ? null : groupNames.get(leads));
                        })
                        .toList());
    }

    // Năm đã kết thúc: xem giáo viên / sĩ số như lúc kết thúc năm. Năm sắp tới: xét tại ngày cuối năm, bỏ phân công đã
    // cắt ngay ngày đầu (đổi / thu hồi vai trò)
    private LocalDate asOf(SchoolYear year) {
        LocalDate today = schoolConfigAccess.today();
        if (year.getStatus() == SchoolYearStatus.PLANNED) {
            return year.getEndDate();
        }
        if (year.getStatus() != SchoolYearStatus.CLOSED) {
            return today;
        }
        LocalDate end = year.getEndDate();
        if (year.getClosedAt() != null) {
            LocalDate closedDay = LocalDate.ofInstant(year.getClosedAt(), schoolConfigAccess.zone());
            end = closedDay.isBefore(end) ? closedDay : end;
        }
        return end.isBefore(today) ? end : today;
    }

    private List<ClassTeachersResponse> toClassTeachers(List<Classroom> classes, LocalDate asOf) {
        if (classes.isEmpty()) {
            return List.of();
        }
        List<Long> ids = classes.stream().map(Classroom::getId).toList();
        Map<Long, List<StaffAssignment>> teachers = staffAssignmentRepository.findCurrentTeachers(ids, asOf).stream()
                .collect(Collectors.groupingBy(StaffAssignment::getClassroomId));
        Set<Long> teacherUserIds = teachers.values().stream()
                .flatMap(List::stream)
                .map(StaffAssignment::getUserId)
                .collect(Collectors.toSet());
        Map<Long, String> names = teacherUserIds.isEmpty()
                ? Map.of()
                : roomRepository.findUserNames(teacherUserIds).stream()
                        .collect(Collectors.toMap(
                                RoomRepository.UserName::getUserId, RoomRepository.UserName::getFullName));
        Map<Long, Long> children = classroomRepository.countActiveChildren(ids, asOf).stream()
                .collect(Collectors.toMap(
                        ClassroomRepository.ClassroomCount::getClassroomId,
                        ClassroomRepository.ClassroomCount::getTotal));
        // Lớp năm sắp diễn ra chưa có trẻ đang học: hiện số trẻ đã xếp lớp (dự kiến)
        classroomRepository
                .countPlannedChildren(ids, schoolConfigAccess.today())
                .forEach(p -> children.merge(p.getClassroomId(), p.getTotal(), Long::sum));
        Set<Long> locked = teacherUserIds.isEmpty()
                ? Set.of()
                : Set.copyOf(staffAssignmentRepository.findInactiveUserIds(teacherUserIds));
        return classes.stream()
                .map(c -> {
                    List<StaffAssignment> all = teachers.getOrDefault(c.getId(), List.of());
                    List<StaffAssignment> rows =
                            all.stream().filter(a -> !a.isSubstitute()).toList();
                    return new ClassTeachersResponse(
                            c.getId(),
                            c.getName(),
                            c.getCampusId(),
                            c.getAgeGroupId(),
                            children.getOrDefault(c.getId(), 0L),
                            c.getCapacity() == null ? null : c.getCapacity().intValue(),
                            rows.stream()
                                    .map(StaffAssignment::getUserId)
                                    .distinct()
                                    .toList(),
                            rows.stream()
                                    .filter(StaffAssignment::isHomeroom)
                                    .map(StaffAssignment::getUserId)
                                    .findFirst()
                                    .orElse(null),
                            rows.stream()
                                    .map(StaffAssignment::getUserId)
                                    .distinct()
                                    .map(id -> new ClassTeachersResponse.Teacher(id, names.get(id)))
                                    .toList(),
                            rows.stream()
                                    .map(StaffAssignment::getUserId)
                                    .distinct()
                                    .filter(locked::contains)
                                    .toList(),
                            all.stream()
                                    .filter(StaffAssignment::isSubstitute)
                                    .map(a -> new ClassTeachersResponse.Substitute(
                                            a.getId(),
                                            a.getUserId(),
                                            names.get(a.getUserId()),
                                            a.getValidFrom(),
                                            a.getValidTo()))
                                    .toList());
                })
                .toList();
    }

    // FE gửi campusId = "all" khi xem toàn trường
    private static Long parseCampusId(String campusParam) {
        if (campusParam == null || campusParam.isBlank() || "all".equalsIgnoreCase(campusParam)) {
            return null;
        }
        if (!campusParam.matches("\\d+")) {
            throw GlobalException.of(ApiCode.INVALID_VALUE, "campusId");
        }
        return Long.valueOf(campusParam);
    }

    private SchoolYear findYear(Long schoolYearId) {
        if (schoolYearId == null) {
            return schoolYearRepository
                    .findFirstByStatus(SchoolYearStatus.ACTIVE)
                    .orElseThrow(() -> GlobalException.of(ApiCode.NO_ACTIVE_SCHOOL_YEAR));
        }
        return schoolYearRepository
                .findById(schoolYearId)
                .orElseThrow(() -> GlobalException.of(ApiCode.SCHOOL_YEAR_NOT_FOUND));
    }
}
