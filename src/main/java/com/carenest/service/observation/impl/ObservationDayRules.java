package com.carenest.service.observation.impl;

import com.carenest.dto.observation.AssessmentDayUnlockResponse;
import com.carenest.dto.observation.ClassCommentResponse;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.entity.observation.AssessmentDayUnlock;
import com.carenest.entity.observation.ClassDailyComment;
import com.carenest.exception.GlobalException;
import com.carenest.repository.observation.AssessmentDayUnlockRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.CampusAccessPolicy;
import com.carenest.security.authorization.ClassroomAccessPolicy;
import com.carenest.service.account.AccountService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.service.organization.TeacherReadAccessService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.Permission;
import com.carenest.utils.enums.SchoolYearStatus;
import com.carenest.utils.enums.StaffRole;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Quy tắc ngày đánh giá dùng chung: ngày học, khóa / mở lại, phạm vi giáo viên / PHT / HT (EDU-19, AUTH-02, AUTH-03). */
@Component
@RequiredArgsConstructor
class ObservationDayRules {

    private final Clock clock;
    private final AssessmentDayUnlockRepository unlockRepository;
    private final ClassroomService classroomService;
    private final StaffAssignmentService staffAssignmentService;
    private final ClassroomAccessPolicy classroomAccessPolicy;
    private final CampusAccessPolicy campusAccessPolicy;
    private final AccountService accountService;
    private final SchoolYearService schoolYearService;
    private final TeacherReadAccessService teacherReadAccessService;
    private final com.carenest.service.child.EnrollmentService enrollmentService;

    /** Ngày theo giờ trường (Clock của ứng dụng đặt Asia/Ho_Chi_Minh). */
    void lockClassForUpdate(Long id) {
        classroomService.lockForUpdate(id);
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    LocalDateTime localNow() {
        return LocalDateTime.now(clock);
    }

    /** Lớp trẻ đang học hôm nay (trẻ đã chuyển lớp / nghỉ học không còn việc ở lớp cũ); trẻ không còn lớp thì không có. */
    Map<Long, Long> currentClassOf(java.util.Collection<Long> childIds) {
        return childIds.isEmpty() ? Map.of() : enrollmentService.findActiveClassroomIdByChildIds(childIds, today());
    }

    // OBS-06 / OBS-14 (Cần chốt 10/11/2026): việc cuối năm mở từ ngày kết thúc HK II; chưa đặt HK II thì ngày kết
    // thúc năm học
    LocalDate yearEndOpensOn(CurrentUser user, ClassroomInfoResponse cls) {
        var year = schoolYearService.getSchoolYear(user, cls.schoolYearId());
        LocalDate semester2End = year == null ? null : year.semester2End();
        return semester2End == null || semester2End.isAfter(cls.yearEnd()) ? cls.yearEnd() : semester2End;
    }

    Instant now() {
        return clock.instant();
    }

    // Thứ 2–6 trừ ngày nghỉ của năm học, như điểm danh (SCH-05)
    boolean isSchoolDay(LocalDate date) {
        return schoolYearService.isSchoolDay(date);
    }

    /** Ngày D khóa hết 23:59:59 ngày D: từ ngày sau trở đi là đã khóa. */
    boolean isBaseLocked(LocalDate date) {
        return date.isBefore(today());
    }

    Optional<AssessmentDayUnlock> activeUnlock(Long classroomId, LocalDate date) {
        return unlockRepository.findFirstByClassroomIdAndDateAndValidUntilAfterOrderByIdDesc(classroomId, date, now());
    }

    ClassroomInfoResponse findClass(Long classId) {
        return classroomService
                .findClassroomInfo(classId)
                .orElseThrow(() -> GlobalException.of(ApiCode.CLASS_NOT_FOUND));
    }

    List<ClassroomInfoResponse> yearClasses(Long schoolYearId) {
        return classroomService.findYearClassrooms(schoolYearId);
    }

    LocalDate lastReadableDay(CurrentUser user, ClassroomInfoResponse cls) {
        if (!user.hasRole(CareNestRole.TEACHER) || !user.hasPermission(Permission.ASSESSMENT_VIEW)) return null;
        LocalDate end = cls.yearEnd().isAfter(today()) ? today() : cls.yearEnd();
        return teacherReadAccessService.latestDay(user.userId(), cls.id(), cls.yearStart(), end);
    }

    boolean canUnlockClass(CurrentUser user, ClassroomInfoResponse cls) {
        return isLeader(user)
                && cls.yearStatus() == SchoolYearStatus.ACTIVE
                && campusAccessPolicy.canEditCampus(user, Permission.ASSESSMENT_UNLOCK, cls.campusId());
    }

    // BGH xem theo scope quyền HT cấp; GV/tổ trưởng vẫn theo lớp/nhóm tuổi được phân công.
    boolean canView(CurrentUser user, ClassroomInfoResponse cls) {
        if (!user.hasPermission(Permission.ASSESSMENT_VIEW)) {
            return false;
        }
        if (isLeader(user)) {
            return campusAccessPolicy.canEditCampus(user, Permission.ASSESSMENT_VIEW, cls.campusId())
                    || ledClosedYear(user, cls);
        }
        return (!yearEnded(cls) && classroomAccessPolicy.canReadClassroom(user, cls.id()))
                || canReadHistoryRange(user, cls, cls.yearStart(), cls.yearEnd());
    }

    /** Lịch sử lớp cũ của trẻ chuyển đến: chỉ người đang phụ trách lớp (BGH theo scope, GV còn phân công), không cô cũ. */
    boolean canViewAsCurrentClass(CurrentUser user, ClassroomInfoResponse cls) {
        if (!user.hasPermission(Permission.ASSESSMENT_VIEW)) {
            return false;
        }
        if (isLeader(user)) {
            return campusAccessPolicy.canEditCampus(user, Permission.ASSESSMENT_VIEW, cls.campusId())
                    || ledClosedYear(user, cls);
        }
        return !yearEnded(cls) && classroomAccessPolicy.canReadClassroom(user, cls.id());
    }

    /** Xem một ngày của lớp: như canView, thêm người dạy thay xem lại đúng ngày mình dạy thay (kể cả đã hết đợt). */
    boolean canViewDay(CurrentUser user, ClassroomInfoResponse cls, LocalDate date) {
        if (yearEnded(cls)
                && user.hasRole(CareNestRole.TEACHER)
                && !user.hasRole(CareNestRole.PRINCIPAL)
                && !user.hasRole(CareNestRole.VICE_PRINCIPAL)) return canReadHistoryRange(user, cls, date, date);
        return canView(user, cls) || canReadHistoryRange(user, cls, date, date);
    }

    boolean canReadHistoryRange(CurrentUser user, ClassroomInfoResponse cls, LocalDate from, LocalDate to) {
        return from != null
                && to != null
                && cls.yearStart() != null
                && cls.yearEnd() != null
                && !from.isBefore(cls.yearStart())
                && !to.isAfter(cls.yearEnd())
                && user.hasRole(CareNestRole.TEACHER)
                && user.hasPermission(Permission.ASSESSMENT_VIEW)
                && teacherReadAccessService.covers(user.userId(), cls.id(), from, to);
    }

    boolean hasReadableHistory(CurrentUser user, ClassroomInfoResponse cls) {
        if (!user.hasRole(CareNestRole.TEACHER) || !user.hasPermission(Permission.ASSESSMENT_VIEW)) return false;
        LocalDate end = cls.yearEnd().isAfter(today()) ? today() : cls.yearEnd();
        return hasReadableHistory(user, cls, cls.yearStart(), end);
    }

    boolean hasReadableHistory(CurrentUser user, ClassroomInfoResponse cls, LocalDate from, LocalDate to) {
        return user.hasRole(CareNestRole.TEACHER)
                && user.hasPermission(Permission.ASSESSMENT_VIEW)
                && teacherReadAccessService.latestDay(user.userId(), cls.id(), from, to) != null;
    }

    boolean canViewRange(CurrentUser user, ClassroomInfoResponse cls, LocalDate from, LocalDate to) {
        if (yearEnded(cls)
                && user.hasRole(CareNestRole.TEACHER)
                && !user.hasRole(CareNestRole.PRINCIPAL)
                && !user.hasRole(CareNestRole.VICE_PRINCIPAL)) return canReadHistoryRange(user, cls, from, to);
        return canView(user, cls) || canReadHistoryRange(user, cls, from, to);
    }

    /**
     * Năm đã kết thúc: HT / PHT xem lại (chỉ xem) nếu có phân công giao với năm đó (phân công PHT để trống ngày kết thúc
     * giữ qua các năm), kể cả khi năm nay không còn phân công; PHT theo điểm trường, hoặc mọi điểm trường nếu quyền xem là
     * toàn trường.
     */
    boolean ledClosedYear(CurrentUser user, ClassroomInfoResponse cls) {
        if (cls.yearStatus() != SchoolYearStatus.CLOSED || !user.hasPermission(Permission.ASSESSMENT_VIEW)) {
            return false;
        }
        if (user.hasRole(CareNestRole.PRINCIPAL)
                && staffAssignmentService.hadRoleInYear(user.userId(), StaffRole.PRINCIPAL, null, cls.schoolYearId())) {
            return true;
        }
        Long pinnedCampus = user.pinnedCampusId(Permission.ASSESSMENT_VIEW);
        if (pinnedCampus != null && !pinnedCampus.equals(cls.campusId())) {
            return false;
        }
        return user.hasRole(CareNestRole.VICE_PRINCIPAL)
                && staffAssignmentService.hadRoleInYear(
                        user.userId(),
                        StaffRole.VICE_PRINCIPAL,
                        user.hasSchoolWidePermission(Permission.ASSESSMENT_VIEW) ? null : cls.campusId(),
                        cls.schoolYearId());
    }

    /** Giáo viên xem lại (chỉ xem) lớp mình từng dạy ở năm đã kết thúc. */
    /** Nhóm tuổi người dùng đang làm tổ trưởng (AUTH-23); rỗng nếu không phải tổ trưởng. */
    Set<Long> teamLeaderAgeGroupIds(CurrentUser user, Long schoolYearId) {
        // Tổ trưởng chỉ có quyền ở nhóm tuổi mình TRONG năm học được phân công (null = năm đang hoạt động)
        return user.hasRole(CareNestRole.TEACHER)
                ? staffAssignmentService.findScopedTeamLeaderAgeGroupIds(user.userId(), schoolYearId, today())
                : Set.of();
    }

    /** Người dùng là Tổ trưởng nhóm tuổi của lớp trong đúng năm học của lớp. */
    boolean leadsClass(CurrentUser user, ClassroomInfoResponse cls) {
        return cls.ageGroupId() != null
                && teamLeaderAgeGroupIds(user, cls.schoolYearId()).contains(cls.ageGroupId());
    }

    // Giáo viên xem lại (chỉ xem) lớp mình từng dạy ở năm đã kết thúc, kể cả năm đã qua ngày kết thúc mà HT chưa đóng
    boolean taughtClosedYear(CurrentUser user, ClassroomInfoResponse cls) {
        return yearEnded(cls)
                && user.hasRole(CareNestRole.TEACHER)
                && staffAssignmentService.hasTeacherAssignmentHistory(user.userId(), cls.id(), today());
    }

    /** Ngày xét GV của lớp: hôm nay, hoặc ngày kết thúc năm nếu đã qua (GV năm đó làm nốt việc kỳ cuối). */
    LocalDate teachingDay(ClassroomInfoResponse cls) {
        LocalDate today = today();
        return cls.yearEnd() != null && today.isAfter(cls.yearEnd()) ? cls.yearEnd() : today;
    }

    // CFG-YR-01: năm đã đóng, hoặc đã qua ngày kết thúc mà HT chưa đóng
    boolean yearEnded(ClassroomInfoResponse cls) {
        return cls.yearStatus() == SchoolYearStatus.CLOSED || (cls.yearEnd() != null && today().isAfter(cls.yearEnd()));
    }

    // OBS-06, CFG-YR-04: GV từng dạy lớp hoàn tất / xác nhận đánh giá cuối năm sau ngày kết thúc, tới khi HT đóng năm
    boolean finishesYearEnd(CurrentUser user, ClassroomInfoResponse cls) {
        return cls.yearStatus() == SchoolYearStatus.ACTIVE && yearEnded(cls) && taughtClosedYear(user, cls);
    }

    /**
     * AUTH-03: ghi đánh giá = giáo viên đang được phân công lớp; sau ngày kết thúc năm mà HT chưa đóng năm, GV từng dạy
     * lớp vẫn làm nốt việc kỳ cuối (OBS-06, CFG-YR-04). Ngày / kỳ đã khóa vẫn chặn riêng (OBS-18, OBS-30).
     */
    boolean canRecord(CurrentUser user, ClassroomInfoResponse cls) {
        return user.hasRole(CareNestRole.TEACHER)
                && (staffAssignmentService.hasActiveTeacherAssignment(user.userId(), cls.id(), today())
                        || finishesYearEnd(user, cls));
    }

    /**
     * Cần chốt 14/11/2026: việc theo kỳ (chủ đề, học kỳ, cuối năm, nhận xét tuần, khen thưởng) chỉ GV dạy chính
     * ghi; người dạy thay chỉ xem.
     */
    boolean canRecordPeriod(CurrentUser user, ClassroomInfoResponse cls) {
        return user.hasRole(CareNestRole.TEACHER)
                && (staffAssignmentService.hasActiveMainTeacherAssignment(user.userId(), cls.id(), today())
                        || finishesYearEnd(user, cls));
    }

    /**
     * Cần chốt 14/11/2026: việc theo ngày (đánh giá ngày, phiếu bé ngoan) xét theo NGÀY được ghi: GV dạy chính đang dạy
     * lớp, hoặc người dạy thay có đợt dạy thay chứa ngày đó (kể cả đợt đã hết khi ngày được mở lại).
     */
    boolean canRecordDay(CurrentUser user, ClassroomInfoResponse cls, LocalDate date) {
        // User chốt 26/11/2026: GV được phân công lớp (hiện tại hoặc đúng ngày được ghi) đều ghi được
        return user.hasRole(CareNestRole.TEACHER)
                && (canRecordPeriod(user, cls)
                        || staffAssignmentService.hasActiveMainTeacherAssignment(user.userId(), cls.id(), date)
                        || staffAssignmentService.hasSubstituteAssignmentOn(user.userId(), cls.id(), date));
    }

    /** Người nhận nhắc việc / thông báo mở lại việc theo ngày: GV dạy chính hiện tại và người dạy thay ngày đó. */
    List<Long> dayTeacherIds(ClassroomInfoResponse cls, LocalDate date) {
        return Stream.of(
                        periodTeacherIds(cls).stream(),
                        staffAssignmentService
                                .findCurrentMainTeacherIds(List.of(cls.id()), date)
                                .getOrDefault(cls.id(), List.of())
                                .stream(),
                        staffAssignmentService
                                .findSubstituteTeacherIdsOn(List.of(cls.id()), date)
                                .getOrDefault(cls.id(), List.of())
                                .stream())
                .flatMap(java.util.function.Function.identity())
                .distinct()
                .toList();
    }

    /** Người nhận nhắc việc / thông báo mở lại việc theo kỳ: chỉ GV dạy chính (xét tới ngày kết thúc năm nếu đã qua). */
    List<Long> periodTeacherIds(ClassroomInfoResponse cls) {
        return staffAssignmentService
                .findCurrentMainTeacherIds(List.of(cls.id()), teachingDay(cls))
                .getOrDefault(cls.id(), List.of());
    }

    /**
     * Cần chốt 15/11/2026: gửi duyệt và xác nhận đánh giá kỳ chỉ GV chủ nhiệm của lớp (xét tới ngày kết thúc năm nếu đã
     * qua); lớp chưa có chủ nhiệm thì GV lớp nào cũng được. Người gọi vẫn phải qua canRecordPeriod.
     */
    boolean isHomeroom(CurrentUser user, ClassroomInfoResponse cls) {
        if (!user.hasRole(CareNestRole.TEACHER)) return false;
        Long homeroom = staffAssignmentService
                .findHomeroomTeacherIds(List.of(cls.id()), teachingDay(cls))
                .get(cls.id());
        return homeroom == null || homeroom.equals(user.userId());
    }

    boolean isLeader(CurrentUser user) {
        return user.hasRole(CareNestRole.PRINCIPAL) || user.hasRole(CareNestRole.VICE_PRINCIPAL);
    }

    /** Ghi (xét duyệt, mở lại ngày): HT mọi điểm trường, PHT điểm trường mình (AUTH-01, AUTH-02). */
    boolean leadsCampus(CurrentUser user, Long campusId) {
        return isLeader(user) && campusAccessPolicy.canViewCampus(user, campusId);
    }

    /** Thao tác được HT cấp phạm vi campus hoặc toàn trường cho đúng mã quyền. */
    boolean leadsCampus(CurrentUser user, Permission permission, Long campusId) {
        return isLeader(user) && campusAccessPolicy.canEditCampus(user, permission, campusId);
    }

    /** Xem: HT và PHT xem mọi điểm trường (AUTH-20, Cần chốt 03/11/2026 cho cả Đánh giá trẻ). */
    boolean readsCampus(CurrentUser user, Long campusId) {
        return isLeader(user) && campusAccessPolicy.canEditCampus(user, Permission.ASSESSMENT_VIEW, campusId);
    }

    List<ClassCommentResponse> commentViews(List<ClassDailyComment> comments) {
        if (comments.isEmpty()) return List.of();
        Map<Long, String> names = accountService.findFullNames(comments.stream()
                .map(ClassDailyComment::getRecordedBy)
                .distinct()
                .toList());
        return comments.stream()
                .map(c -> new ClassCommentResponse(
                        c.getClassroomId(),
                        c.getDate(),
                        c.getText(),
                        c.getRecordedBy(),
                        names.get(c.getRecordedBy()),
                        c.getUpdatedAt()))
                .toList();
    }

    AssessmentDayUnlockResponse toView(AssessmentDayUnlock u, String className) {
        Map<Long, String> names = accountService.findFullNames(Stream.of(u.getUnlockedBy(), u.getRevokedBy())
                .filter(Objects::nonNull)
                .toList());
        return toView(u, className, names, now());
    }

    static AssessmentDayUnlockResponse toView(
            AssessmentDayUnlock u, String className, Map<Long, String> names, Instant now) {
        return new AssessmentDayUnlockResponse(
                u.getId(),
                u.getClassroomId(),
                className,
                u.getCampusId(),
                u.getDate(),
                u.getValidUntil(),
                u.getReason(),
                u.getUnlockedBy(),
                names.get(u.getUnlockedBy()),
                u.getUnlockedAt(),
                u.getRevokedBy(),
                u.getRevokedBy() == null ? null : names.get(u.getRevokedBy()),
                u.getRevokedAt(),
                u.isActiveAt(now));
    }
}
