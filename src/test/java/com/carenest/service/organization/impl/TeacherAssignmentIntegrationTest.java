package com.carenest.service.organization.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.carenest.dto.organization.ClassTeachersRequest;
import com.carenest.dto.organization.ClassTeachersResponse;
import com.carenest.dto.organization.NewStaffAssignment;
import com.carenest.dto.organization.SchoolStructureResponse;
import com.carenest.dto.organization.StaffAssignmentResponse;
import com.carenest.dto.organization.TeacherAssignmentResponse;
import com.carenest.dto.organization.TeacherCandidateResponse;
import com.carenest.dto.organization.TeamLeaderRequest;
import com.carenest.dto.organization.TeamLeaderResponse;
import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.service.organization.TeacherAssignmentService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.Permission;
import com.carenest.utils.enums.StaffRole;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Phân công GV/tổ trưởng trên PostgreSQL thật (V18) và tác động lên scope của security. Cần Docker. */
@SpringBootTest
@Transactional
@Testcontainers(disabledWithoutDocker = true)
class TeacherAssignmentIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 22);

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-10-22T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        }
    }

    @Autowired
    private TeacherAssignmentService service;

    @Autowired
    private StaffAssignmentService staffAssignmentService;

    @Autowired
    private com.carenest.service.organization.ClassManagementService classManagementService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    private CurrentUser principal;
    private long teacher1;
    private long teacher2;
    private long teacher3;
    private long teacherB;
    private long classA1;
    private long classA2;
    private long year;
    private long ageGroup3;
    private long ageGroup4;

    @BeforeEach
    void setUp() {
        long principalId = user("principal");
        teacher1 = user("teacher1");
        teacher2 = user("teacher2");
        teacher3 = user("teacher3");
        teacherB = user("teacherB");
        long campusA =
                insertId("INSERT INTO campuses (code, name, is_main) VALUES ('CS-A', 'Campus A', TRUE) RETURNING id");
        long campusB = insertId("INSERT INTO campuses (code, name) VALUES ('CS-B', 'Campus B') RETURNING id");
        year = insertId("INSERT INTO school_years (name, start_date, end_date, status) "
                + "VALUES ('2026-2027', '2026-09-01', '2027-05-31', 'ACTIVE') RETURNING id");
        ageGroup3 = jdbc.queryForObject("SELECT id FROM age_groups WHERE code = 'ag-3'", Long.class);
        ageGroup4 = jdbc.queryForObject("SELECT id FROM age_groups WHERE code = 'ag-4'", Long.class);
        jdbc.update(
                "INSERT INTO school_year_campus_members (school_year_id, campus_id, code, name, short_name, address, phone, status) "
                        + "SELECT ?, id, code, name, short_name, address, phone, status FROM campuses",
                year);
        jdbc.update(
                "INSERT INTO school_year_age_group_members (school_year_id, age_group_id, name, short_name, age_from_months, age_to_months, meal_sessions, max_class_size, nutrition_note) "
                        + "SELECT ?, id, name, short_name, age_from_months, age_to_months, meal_sessions, max_class_size, nutrition_note FROM age_groups",
                year);
        classA1 = classroom(campusA, "Lớp A1");
        classA2 = classroom(campusA, "Lớp A2");
        long classB1 = classroom(campusB, "Lớp B1");
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, valid_from) VALUES (?, 'PRINCIPAL', '2026-01-01')",
                principalId);
        teacherOf(teacher1, classA1);
        teacherOf(teacher2, classA1);
        teacherOf(teacher3, classA2);
        teacherOf(teacherB, classB1);
        principal = new CurrentUser(
                principalId,
                "kc-principal",
                "principal",
                "P",
                null,
                Set.of(CareNestRole.PRINCIPAL),
                Set.of(Permission.STAFF_ASSIGNMENT_MANAGE));
    }

    @Test
    void overviewListsClassTeachersAndCampusCandidates() {
        TeacherAssignmentResponse overview = service.getTeacherAssignments(principal, year, null);

        assertThat(overview.classes()).hasSize(3);
        ClassTeachersResponse a1 = overview.classes().stream()
                .filter(c -> c.id() == classA1)
                .findFirst()
                .orElseThrow();
        assertThat(a1.teacherIds()).containsExactlyInAnyOrder(teacher1, teacher2);
        assertThat(overview.teachers()).hasSize(4);
    }

    @Test
    void replacingTeacherEndsOldAssignmentAndGrantsNewScope() {
        // teacher3 phải được gỡ khỏi lớp A2 trước (mỗi giáo viên một lớp)
        endAssignments(teacher3);
        ClassTeachersResponse result = service.assignClassTeachers(
                principal, classA1, new ClassTeachersRequest(List.of(teacher1, teacher3), teacher3));

        assertThat(result.teacherIds()).containsExactlyInAnyOrder(teacher1, teacher3);
        assertThat(result.homeroomTeacherId()).isEqualTo(teacher3);
        // teacher2 hết quyền với lớp A1 từ hôm nay, teacher3 có quyền ngay
        assertThat(staffAssignmentService.hasActiveTeacherAssignment(teacher2, classA1, TODAY))
                .isFalse();
        assertThat(staffAssignmentService.hasActiveTeacherAssignment(teacher2, classA1, TODAY.minusDays(1)))
                .isTrue();
        assertThat(staffAssignmentService.hasActiveTeacherAssignment(teacher3, classA1, TODAY))
                .isTrue();
    }

    @Test
    @DisplayName("SCH-04: người dạy thay lấy được GV điểm trường khác, kể cả khi chỉ xem một điểm trường")
    void substituteCandidatesCoverEveryCampus() {
        long campusA = jdbc.queryForObject("SELECT id FROM campuses WHERE code = 'CS-A'", Long.class);

        TeacherAssignmentResponse overview = service.getTeacherAssignments(principal, year, String.valueOf(campusA));

        assertThat(overview.teachers()).extracting(TeacherCandidateResponse::id).doesNotContain(teacherB);
        assertThat(overview.substituteCandidates())
                .extracting(TeacherCandidateResponse::id)
                .contains(teacher1, teacher2, teacher3, teacherB);
    }

    @Test
    @DisplayName("AUTH-24: người dạy thay hiện riêng, không tính vào giáo viên của lớp và không mất khi lưu phân công")
    void substituteIsListedApartAndSurvivesSaving() {
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, classroom_id, valid_from, valid_to,"
                        + " is_substitute, replaced_user_id) VALUES (?, 'TEACHER', ?, ?, ?, TRUE, ?)",
                teacherB,
                classA1,
                TODAY,
                TODAY.plusDays(3),
                teacher1);

        ClassTeachersResponse before = classRow(classA1);

        assertThat(before.teacherIds()).containsExactlyInAnyOrder(teacher1, teacher2);
        assertThat(before.substitutes()).singleElement().satisfies(s -> {
            assertThat(s.id()).isEqualTo(teacherB);
            assertThat(s.fullName()).isNotBlank();
            assertThat(s.validFrom()).isEqualTo(TODAY);
            assertThat(s.validTo()).isEqualTo(TODAY.plusDays(3));
        });

        service.assignClassTeachers(
                principal, classA1, new ClassTeachersRequest(List.of(teacher1, teacher2), teacher2));

        assertThat(classRow(classA1).substitutes())
                .extracting(ClassTeachersResponse.Substitute::id)
                .containsExactly(teacherB);
    }

    private ClassTeachersResponse classRow(long classId) {
        return service.getTeacherAssignments(principal, year, null).classes().stream()
                .filter(c -> c.id().equals(classId))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void closedYearShowsTeachersAsOfClosingWithNames() {
        // Năm kết thúc hôm qua; phân công của teacher2 kết thúc hôm nay (sau khi đóng năm) vẫn phải hiện
        jdbc.update(
                "UPDATE school_years SET status = 'CLOSED', closed_at = TIMESTAMPTZ '2026-10-21 10:00:00+07' WHERE id = ?",
                year);
        jdbc.update(
                "UPDATE staff_assignments SET valid_to = ? WHERE user_id = ? AND classroom_id = ?",
                TODAY.minusDays(1),
                teacher2,
                classA1);

        ClassTeachersResponse a1 = service.getTeacherAssignments(principal, year, null).classes().stream()
                .filter(c -> c.id() == classA1)
                .findFirst()
                .orElseThrow();

        assertThat(a1.teacherIds()).containsExactlyInAnyOrder(teacher1, teacher2);
        assertThat(a1.teachers())
                .extracting(ClassTeachersResponse.Teacher::fullName)
                .doesNotContainNull();
    }

    @Test
    @DisplayName("Giáo viên bị khóa tài khoản vẫn đứng lớp trên phân công: trả danh sách để màn hình cảnh báo")
    void lockedClassTeacherIsReported() {
        jdbc.update("UPDATE user_accounts SET status = 'INACTIVE' WHERE id = ?", teacher1);

        ClassTeachersResponse row = service.getTeacherAssignments(principal, year, null).classes().stream()
                .filter(c -> c.id().equals(classA1))
                .findFirst()
                .orElseThrow();

        assertThat(row.teacherIds()).contains(teacher1);
        assertThat(row.lockedTeacherIds()).containsExactly(teacher1);
    }

    @Test
    void removingAllTeachersOfActiveYearNeedsReplacement() {
        // Lớp còn trẻ đang học (lớp trống thì Hiệu trưởng gỡ hết được, SCH-04)
        long child = insertId(
                "INSERT INTO children (code, full_name, date_of_birth, gender, status, enrolled_on) VALUES ('IT' || substr(md5(random()::text), 1, 12), 'Trẻ IT', '2022-01-01', 'MALE', 'ACTIVE', CURRENT_DATE) RETURNING id");
        jdbc.update(
                "INSERT INTO enrollments (child_id, classroom_id, valid_from) VALUES (?, ?, '2026-09-01')",
                child,
                classA1);
        expectError(
                () -> service.assignClassTeachers(principal, classA1, new ClassTeachersRequest(List.of(), null)),
                ApiCode.BAD_REQUEST);
    }

    @Test
    void emptyListRemovesAllTeachersOfPlannedYearAndKeepsHistory() {
        jdbc.update("UPDATE school_years SET status = 'PLANNED' WHERE id = ?", year);
        ClassTeachersResponse result =
                service.assignClassTeachers(principal, classA1, new ClassTeachersRequest(List.of(), null));

        assertThat(result.teacherIds()).isEmpty();
        assertThat(result.homeroomTeacherId()).isNull();
        assertThat(staffAssignmentService.hasActiveTeacherAssignment(teacher1, classA1, TODAY))
                .isFalse();
        assertThat(staffAssignmentService.hasActiveTeacherAssignment(teacher1, classA1, TODAY.minusDays(1)))
                .isTrue();
        // Giáo viên vừa gỡ vẫn chọn được để phân công lại
        assertThat(service.getTeacherAssignments(principal, year, null).teachers())
                .extracting(t -> t.id())
                .contains(teacher1, teacher2);
    }

    @Test
    @DisplayName("SCH-04: năm đang học mỗi lớp 2–3 GV đứng lớp và có GV phụ trách chính (Cần chốt 18/11/2026)")
    void activeYearNeedsTwoToThreeTeachersAndHomeroom() {
        expectError(
                () -> service.assignClassTeachers(
                        principal, classA1, new ClassTeachersRequest(List.of(teacher1), teacher1)),
                ApiCode.CLASS_NEEDS_TWO_TEACHERS);
        expectError(
                () -> service.assignClassTeachers(
                        principal, classA1, new ClassTeachersRequest(List.of(teacher1, teacher2), null)),
                ApiCode.HOMEROOM_REQUIRED);
        assertThat(service.assignClassTeachers(
                                principal, classA1, new ClassTeachersRequest(List.of(teacher1, teacher2), teacher2))
                        .homeroomTeacherId())
                .isEqualTo(teacher2);
        // Trường thừa giáo viên: lớp có 3 cô được, tối đa 3
        endAssignments(teacher3);
        assertThat(service.assignClassTeachers(
                                principal,
                                classA1,
                                new ClassTeachersRequest(List.of(teacher1, teacher2, teacher3), teacher1))
                        .teacherIds())
                .containsExactlyInAnyOrder(teacher1, teacher2, teacher3);
        long teacher4 = user("teacher4");
        expectError(
                () -> service.assignClassTeachers(
                        principal,
                        classA1,
                        new ClassTeachersRequest(List.of(teacher1, teacher2, teacher3, teacher4), teacher1)),
                ApiCode.CLASS_TOO_MANY_TEACHERS);
    }

    @Test
    void remainingTeacherBecomesHomeroomWhenNoneChosenInPlannedYear() {
        // Năm sắp tới HT xếp dần: lưu tạm 1 GV được, người còn lại làm chủ nhiệm
        jdbc.update("UPDATE school_years SET status = 'PLANNED' WHERE id = ?", year);
        ClassTeachersResponse result =
                service.assignClassTeachers(principal, classA1, new ClassTeachersRequest(List.of(teacher2), null));

        assertThat(result.teacherIds()).containsExactly(teacher2);
        assertThat(result.homeroomTeacherId()).isEqualTo(teacher2);
    }

    @Test
    void historyListsEndedAndCurrentAssignmentsNewestFirst() {
        endAssignments(teacher3);
        service.assignClassTeachers(
                principal, classA1, new ClassTeachersRequest(List.of(teacher1, teacher3), teacher3));

        var history = service.getClassTeacherHistory(principal, classA1);

        // teacher3 mới phân công hôm nay (đang phụ trách), teacher2 kết thúc hôm qua, teacher1 giữ nguyên
        assertThat(history.getFirst().userId()).isEqualTo(teacher3);
        assertThat(history.getFirst().current()).isTrue();
        assertThat(history.getFirst().homeroom()).isTrue();
        assertThat(history)
                .filteredOn(h -> h.userId() == teacher2)
                .singleElement()
                .satisfies(h -> assertThat(h.validTo()).isEqualTo(TODAY.minusDays(1)));
    }

    @Test
    void lockedTeacherIsHiddenAndRejected() {
        jdbc.update("UPDATE user_accounts SET status = 'INACTIVE' WHERE id = ?", teacher2);

        assertThat(service.getTeacherAssignments(principal, year, null).teachers())
                .extracting(t -> t.id())
                .doesNotContain(teacher2);
        expectError(
                () -> service.assignClassTeachers(
                        principal, classA1, new ClassTeachersRequest(List.of(teacher1, teacher2), teacher1)),
                ApiCode.TEACHER_ACCOUNT_LOCKED);
        expectError(
                () -> service.assignTeamLeader(principal, new TeamLeaderRequest(year, ageGroup3, teacher2)),
                ApiCode.TEACHER_ACCOUNT_LOCKED);
    }

    @Test
    void oneTeacherIsAllowedWithHomeroomInPlannedYear() {
        jdbc.update("UPDATE school_years SET status = 'PLANNED' WHERE id = ?", year);
        ClassTeachersResponse result =
                service.assignClassTeachers(principal, classA1, new ClassTeachersRequest(List.of(teacher1), teacher1));

        assertThat(result.teacherIds()).containsExactly(teacher1);
        assertThat(result.homeroomTeacherId()).isEqualTo(teacher1);
        assertThat(staffAssignmentService.hasActiveTeacherAssignment(teacher2, classA1, TODAY))
                .isFalse();
    }

    @Test
    void homeroomIsOptionalInPlannedYear() {
        jdbc.update("UPDATE school_years SET status = 'PLANNED' WHERE id = ?", year);
        ClassTeachersResponse result = service.assignClassTeachers(
                principal, classA1, new ClassTeachersRequest(List.of(teacher1, teacher2), null));

        assertThat(result.teacherIds()).containsExactlyInAnyOrder(teacher1, teacher2);
        assertThat(result.homeroomTeacherId()).isNull();
    }

    @Test
    void teacherOfAnotherClassIsConflict() {
        expectError(
                () -> service.assignClassTeachers(
                        principal, classA1, new ClassTeachersRequest(List.of(teacher1, teacher3), teacher1)),
                ApiCode.CONFLICT);
    }

    @Test
    void teacherCampusFollowsLatestAssignment() {
        // teacherB từng dạy lớp A1 (cơ sở A) trước khi chuyển sang B1 ⇒ thuộc cơ sở B
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, classroom_id, valid_from, valid_to) "
                        + "VALUES (?, 'TEACHER', ?, '2026-08-01', '2026-08-31')",
                teacherB,
                classA1);

        var candidate = service.getTeacherAssignments(principal, year, null).teachers().stream()
                .filter(t -> t.id() == teacherB)
                .findFirst()
                .orElseThrow();
        assertThat(candidate.campusIds()).containsExactly(candidate.campusId());
        assertThat(service.getTeacherAssignments(principal, year, null).classes().stream()
                        .filter(c -> c.id() == classA1)
                        .findFirst()
                        .orElseThrow()
                        .campusId())
                .isNotEqualTo(candidate.campusId());
        // PHT cơ sở A không kéo được GV đang thuộc cơ sở B (HT thì được, xem principalMayMoveTeacherAcrossCampuses)
        CurrentUser vpA = vicePrincipalOf("vpA", "CS-A");
        expectError(
                () -> service.assignClassTeachers(
                        vpA, classA1, new ClassTeachersRequest(List.of(teacher1, teacherB), teacher1)),
                ApiCode.BAD_REQUEST);
    }

    @Test
    void newTeacherWithoutAssignmentIsCandidateOfEveryCampus() {
        // AUTH-15: tạo GV không kèm lớp ⇒ chưa thuộc điểm trường nào, xếp được vào lớp đầu tiên ở mọi điểm trường
        long newTeacher = user("teacherNew");
        jdbc.update("UPDATE user_accounts SET primary_role = 'TEACHER' WHERE id = ?", newTeacher);
        jdbc.update("UPDATE user_accounts SET primary_role = 'TEACHER' WHERE id = ?", newTeacher);
        long campusA = jdbc.queryForObject("SELECT campus_id FROM classrooms WHERE id = ?", Long.class, classA1);

        var candidate = service.getTeacherAssignments(principal, year, String.valueOf(campusA)).teachers().stream()
                .filter(t -> t.id() == newTeacher)
                .findFirst()
                .orElseThrow();
        assertThat(candidate.campusId()).isNull();
        assertThat(candidate.campusIds()).isEmpty();

        ClassTeachersResponse result = service.assignClassTeachers(
                principal, classA1, new ClassTeachersRequest(List.of(teacher1, newTeacher), teacher1));
        assertThat(result.teacherIds()).containsExactlyInAnyOrder(teacher1, newTeacher);
    }

    @Test
    void vicePrincipalCannotPullTeacherOfOtherCampus() {
        CurrentUser vpA = vicePrincipalOf("vpA", "CS-A");
        expectError(
                () -> service.assignClassTeachers(
                        vpA, classA1, new ClassTeachersRequest(List.of(teacher1, teacherB), teacher1)),
                ApiCode.BAD_REQUEST);
    }

    @Test
    void vicePrincipalAssignsTeachersOnlyInOwnCampus() {
        CurrentUser vpA = vicePrincipalOf("vpA", "CS-A");
        CurrentUser vpB = vicePrincipalOf("vpB", "CS-B");

        // AUTH-16: PHT không phân công lớp của điểm trường khác
        expectError(
                () -> service.assignClassTeachers(
                        vpB, classA1, new ClassTeachersRequest(List.of(teacher1, teacher2), teacher1)),
                ApiCode.STAFF_ASSIGNMENT_MANAGE_DENIED);

        ClassTeachersResponse result = service.assignClassTeachers(
                vpA, classA1, new ClassTeachersRequest(List.of(teacher1, teacher2), teacher2));
        assertThat(result.homeroomTeacherId()).isEqualTo(teacher2);
    }

    @Test
    void schoolScopeLetsVicePrincipalAssignEveryCampusAndRevokeBlocksIt() {
        CurrentUser vpB = vicePrincipalOf("vpB", "CS-B");
        // AUTH-13: HT cấp STAFF_ASSIGNMENT_MANAGE phạm vi SCHOOL ⇒ PHT cơ sở B phân công được lớp cơ sở A
        CurrentUser schoolWide = new CurrentUser(
                vpB.userId(),
                vpB.keycloakUserId(),
                vpB.username(),
                vpB.fullName(),
                null,
                Set.of(CareNestRole.VICE_PRINCIPAL),
                Set.of(Permission.STAFF_ASSIGNMENT_MANAGE),
                Set.of(Permission.STAFF_ASSIGNMENT_MANAGE));
        assertThat(service.getTeacherAssignments(schoolWide, year, null).classes())
                .hasSize(3);
        ClassTeachersResponse result = service.assignClassTeachers(
                schoolWide, classA1, new ClassTeachersRequest(List.of(teacher1, teacher2), teacher1));
        assertThat(result.teacherIds()).containsExactlyInAnyOrder(teacher1, teacher2);
        // Phạm vi CAMPUS chỉ thấy lớp cơ sở mình
        assertThat(service.getTeacherAssignments(vpB, year, null).classes()).hasSize(1);

        // HT thu hồi mã quyền ⇒ còn là PHT vẫn bị chặn
        CurrentUser revoked = new CurrentUser(
                vpB.userId(),
                vpB.keycloakUserId(),
                vpB.username(),
                vpB.fullName(),
                null,
                Set.of(CareNestRole.VICE_PRINCIPAL),
                Set.of());
        assertThat(service.getTeacherAssignments(revoked, year, null).classes()).isEmpty();
        expectError(
                () -> service.assignClassTeachers(
                        revoked, classA1, new ClassTeachersRequest(List.of(teacher1, teacher2), teacher1)),
                ApiCode.STAFF_ASSIGNMENT_MANAGE_DENIED);
    }

    private CurrentUser vicePrincipalOf(String username, String campusCode) {
        long userId = user(username);
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, campus_id, valid_from) "
                        + "SELECT ?, 'VICE_PRINCIPAL', id, '2026-01-01' FROM campuses WHERE code = ?",
                userId,
                campusCode);
        return new CurrentUser(
                userId,
                "kc-" + username,
                username,
                "VP",
                null,
                Set.of(CareNestRole.VICE_PRINCIPAL),
                Set.of(Permission.STAFF_ASSIGNMENT_MANAGE));
    }

    @Test
    void homeroomMustBeOneOfTheTeachers() {
        expectError(
                () -> service.assignClassTeachers(
                        principal, classA1, new ClassTeachersRequest(List.of(teacher1, teacher2), teacher3)),
                ApiCode.BAD_REQUEST);
    }

    @Test
    void sameTeacherTwiceIsRejected() {
        expectError(
                () -> service.assignClassTeachers(
                        principal, classA1, new ClassTeachersRequest(List.of(teacher1, teacher1), teacher1)),
                ApiCode.BAD_REQUEST);
    }

    @Test
    void oneLeaderPerAgeGroupAndOneGroupPerTeacher() {
        service.assignTeamLeader(principal, new TeamLeaderRequest(year, ageGroup3, teacher1));
        // teacher1 chuyển sang làm tổ trưởng nhóm 4 ⇒ nhóm 3 không còn tổ trưởng
        TeamLeaderResponse response =
                service.assignTeamLeader(principal, new TeamLeaderRequest(year, ageGroup4, teacher1));

        assertThat(response.teamLeaders())
                .extracting(TeamLeaderResponse.Leader::ageGroupId, TeamLeaderResponse.Leader::userId)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(ageGroup4, teacher1));
        assertThat(staffAssignmentService.findActiveTeamLeaderAgeGroupIds(teacher1, TODAY))
                .containsExactly(ageGroup4);
    }

    @Test
    void schoolStructureListsTeamLeadersOnlyForPrincipalAndVicePrincipal() {
        service.assignTeamLeader(principal, new TeamLeaderRequest(year, ageGroup3, teacher1));
        service.assignTeamLeader(principal, new TeamLeaderRequest(year, ageGroup4, teacher2));
        CurrentUser leader = new CurrentUser(
                teacher1, "kc-teacher1", "teacher1", "T1", null, Set.of(CareNestRole.TEACHER), Set.of());

        var leaderView = classManagementService.getSchoolStructure(leader, year, null);
        // Tổ trưởng = GV: chỉ lớp mình dạy, không thấy tổ trưởng các khối (như /team-leader-assignments)
        assertThat(leaderView.teamLeaders()).isEmpty();
        assertThat(leaderView.classes()).extracting(c -> c.id()).containsExactly(classA1);
        assertThat(leaderView.ageGroups()).isNotEmpty();

        assertThat(classManagementService
                        .getSchoolStructure(principal, year, null)
                        .teamLeaders())
                .extracting(SchoolStructureResponse.TeamLeader::userId)
                .containsExactlyInAnyOrder(teacher1, teacher2);
        assertThat(classManagementService
                        .getSchoolStructure(vicePrincipalOf("vpA", "CS-A"), year, null)
                        .teamLeaders())
                .hasSize(2);
    }

    @Test
    void removingLeader() {
        service.assignTeamLeader(principal, new TeamLeaderRequest(year, ageGroup3, teacher2));

        TeamLeaderResponse response = service.assignTeamLeader(principal, new TeamLeaderRequest(year, ageGroup3, null));

        assertThat(response.teamLeaders()).isEmpty();
        assertThat(staffAssignmentService.findActiveTeamLeaderAgeGroupIds(teacher2, TODAY))
                .isEmpty();
    }

    @Test
    void vicePrincipalCannotAssign() {
        CurrentUser vicePrincipal = new CurrentUser(
                999L,
                "kc-vp",
                "vp",
                "VP",
                null,
                Set.of(CareNestRole.VICE_PRINCIPAL),
                Set.of(Permission.STAFF_ASSIGNMENT_MANAGE));

        expectError(
                () -> service.assignTeamLeader(vicePrincipal, new TeamLeaderRequest(year, ageGroup3, teacher1)),
                ApiCode.FORBIDDEN);
    }

    @Test
    @DisplayName("AUTH-24: /staff-assignments áp cùng luật xếp lớp — GV đang dạy chính lớp khác bị từ chối")
    void staffAssignmentRejectsSecondMainClass() {
        expectCode(
                () -> staffAssignmentService.createAssignment(teacherAssignment(teacher1, classA2, null)),
                ApiCode.TEACHER_ALREADY_ASSIGNED);
        // Ngày kết thúc trùng/ sau ngày cuối năm vẫn là dạy chính
        expectCode(
                () -> staffAssignmentService.createAssignment(
                        teacherAssignment(teacher1, classA2, LocalDate.of(2027, 5, 31))),
                ApiCode.TEACHER_ALREADY_ASSIGNED);
        // Không suy dạy thay từ ngày kết thúc: thiếu cờ dạy thay thì vẫn là dạy chính
        expectCode(
                () -> staffAssignmentService.createAssignment(teacherAssignment(teacher1, classA2, TODAY.plusDays(14))),
                ApiCode.TEACHER_ALREADY_ASSIGNED);
    }

    @Test
    @DisplayName("AUTH-24: phân công đánh dấu dạy thay được miễn, ghi người phân công")
    void substituteWithEndDateIsExemptAndRecordsAssigner() {
        teacherOf(freeTeacher("teacherSpare"), classA1);
        StaffAssignmentResponse created =
                staffAssignmentService.createAssignment(substituteAssignment(teacher1, classA2, TODAY.plusDays(14)));

        assertThat(created.validTo()).isEqualTo(TODAY.plusDays(14));
        assertThat(created.substitute()).isTrue();
        assertThat(created.replacedTeacherId()).isEqualTo(teacher3);
        assertThat(jdbc.queryForObject(
                        "SELECT assigned_by FROM staff_assignments WHERE id = ?", Long.class, created.id()))
                .isEqualTo(principal.userId());
        // GV dạy thay ở A2 vẫn được giữ khi HT sửa GV lớp chính A1 và khi sửa GV lớp A2
        service.assignClassTeachers(
                principal, classA1, new ClassTeachersRequest(List.of(teacher1, teacher2), teacher2));
        long added = freeTeacher("teacherAdded");
        ClassTeachersResponse a2 = service.assignClassTeachers(
                principal, classA2, new ClassTeachersRequest(List.of(teacher3, added), teacher3));
        assertThat(a2.teacherIds()).containsExactlyInAnyOrder(teacher3, added);
        assertThat(a2.substitutes())
                .extracting(ClassTeachersResponse.Substitute::id)
                .containsExactly(teacher1);
    }

    @Test
    @DisplayName("SCH-04 (Cần chốt 11/11/2026): dạy thay được lấy GV cơ sở khác; dạy chính lẻ vẫn trong cơ sở của lớp")
    void substituteMayComeFromAnotherCampus() {
        // GV cơ sở B đã thôi dạy lớp B1 (đang dạy thì bận, SUBSTITUTE_TEACHER_BUSY)
        endAssignments(teacherB);
        StaffAssignmentResponse created =
                staffAssignmentService.createAssignment(substituteAssignment(teacherB, classA2, TODAY.plusDays(7)));
        assertThat(created.substitute()).isTrue();
        assertThat(created.userId()).isEqualTo(teacherB);
    }

    @Test
    @DisplayName("Cần chốt 14/11/2026: không dạy thay 2 lớp trùng ngày; GV dạy chính lớp khác vẫn được dạy thay")
    void busyTeacherCannotSubstitute() {
        teacherOf(freeTeacher("teacherSpare"), classA1);
        // teacher1 dạy chính lớp A1 suốt năm vẫn được dạy thay A2 (nới luật)
        StaffAssignmentResponse main = staffAssignmentService.createAssignment(new NewStaffAssignment(
                teacher1,
                StaffRole.TEACHER,
                null,
                classA2,
                TODAY.plusDays(20),
                TODAY.plusDays(25),
                principal.userId(),
                true,
                teacher3));
        assertThat(main.substitute()).isTrue();
        // free đang dạy thay lớp A1 tới TODAY+3 ⇒ dạy thay A2 từ TODAY bị chặn
        long free = freeTeacher("teacherFree");
        staffAssignmentService.createAssignment(new NewStaffAssignment(
                free, StaffRole.TEACHER, null, classA1, TODAY, TODAY.plusDays(3), principal.userId(), true, teacher1));
        expectCode(
                () -> staffAssignmentService.createAssignment(substituteAssignment(free, classA2, TODAY.plusDays(7))),
                ApiCode.SUBSTITUTE_TEACHER_BUSY);
        // Khoảng sau khi hết dạy thay A1 thì được
        StaffAssignmentResponse later = staffAssignmentService.createAssignment(new NewStaffAssignment(
                free,
                StaffRole.TEACHER,
                null,
                classA2,
                TODAY.plusDays(4),
                TODAY.plusDays(7),
                principal.userId(),
                true,
                teacher3));
        assertThat(later.validFrom()).isEqualTo(TODAY.plusDays(4));
    }

    @Test
    @DisplayName("Dạy thay cùng lớp: trùng khoảng ngày bị chặn, hai đợt nối tiếp không giao nhau thì được")
    void substituteOverlapUsesDateRange() {
        long free = freeTeacher("teacherFree");
        // Hai đợt không giao nhau của cùng người, cùng lớp: đều được
        staffAssignmentService.createAssignment(substituteAssignment(free, classA2, TODAY.plusDays(5)));
        StaffAssignmentResponse later = staffAssignmentService.createAssignment(new NewStaffAssignment(
                free,
                StaffRole.TEACHER,
                null,
                classA2,
                TODAY.plusDays(10),
                TODAY.plusDays(14),
                principal.userId(),
                true,
                teacher3));
        assertThat(later.validFrom()).isEqualTo(TODAY.plusDays(10));
        // Giao với đợt TODAY+10..14 (dạy thay cho GV đứng lớp khác của A2) ⇒ cùng người trùng khoảng ngày
        long teacherA2 = freeTeacher("teacherA2");
        teacherOf(teacherA2, classA2);
        expectCode(
                () -> staffAssignmentService.createAssignment(new NewStaffAssignment(
                        free,
                        StaffRole.TEACHER,
                        null,
                        classA2,
                        TODAY.plusDays(8),
                        TODAY.plusDays(11),
                        principal.userId(),
                        true,
                        teacherA2)),
                ApiCode.ASSIGNMENT_OVERLAP);
    }

    // GV chưa có lớp nào
    private long freeTeacher(String username) {
        long id = user(username);
        jdbc.update("UPDATE user_accounts SET primary_role = 'TEACHER' WHERE id = ?", id);
        return id;
    }

    @Test
    @DisplayName("Dạy thay cùng lớp: đợt trước tạo sau đợt muộn hơn, không giao nhau thì không bị báo trùng")
    void earlierSubstitutePeriodIsNotBlockedByLaterOne() {
        teacherOf(freeTeacher("teacherSpare"), classA1);
        staffAssignmentService.createAssignment(new NewStaffAssignment(
                teacher1,
                StaffRole.TEACHER,
                null,
                classA2,
                TODAY.plusDays(10),
                TODAY.plusDays(14),
                principal.userId(),
                true,
                teacher3));

        StaffAssignmentResponse earlier =
                staffAssignmentService.createAssignment(substituteAssignment(teacher1, classA2, TODAY.plusDays(5)));

        assertThat(earlier.validFrom()).isEqualTo(TODAY);
        assertThat(earlier.validTo()).isEqualTo(TODAY.plusDays(5));
    }

    @Test
    @DisplayName("AUTH-16: HT xếp GV điểm trường khác vào lớp, chỉ còn chặn khi GV đang dạy chính lớp khác")
    void principalMayMoveTeacherAcrossCampuses() {
        // GV cơ sở B không bị chặn vì điểm trường; vẫn đang dạy chính lớp B1 nên bị chặn theo AUTH-24
        expectCode(
                () -> service.assignClassTeachers(
                        principal, classA1, new ClassTeachersRequest(List.of(teacher1, teacherB), teacher1)),
                ApiCode.TEACHER_ALREADY_ASSIGNED);
    }

    @Test
    @DisplayName("AUTH-24: GV chưa có lớp nhận dạy chính qua /staff-assignments ⇒ hiệu lực tới hết năm học")
    void mainAssignmentRunsToYearEnd() {
        long newTeacher = user("teacherNew");
        jdbc.update("UPDATE user_accounts SET primary_role = 'TEACHER' WHERE id = ?", newTeacher);

        StaffAssignmentResponse created =
                staffAssignmentService.createAssignment(teacherAssignment(newTeacher, classA2, null));

        assertThat(created.validTo()).isEqualTo(LocalDate.of(2027, 5, 31));
        // Sau đó không nhận thêm lớp dạy chính ở cả đường PUT
        expectCode(
                () -> service.assignClassTeachers(
                        principal, classA1, new ClassTeachersRequest(List.of(teacher1, newTeacher), teacher1)),
                ApiCode.TEACHER_ALREADY_ASSIGNED);
    }

    @Test
    @DisplayName("AUTH-24: không kéo GV cơ sở khác, tài khoản khóa, năm đã kết thúc ⇒ từ chối ở /staff-assignments")
    void staffAssignmentDeniedCases() {
        expectCode(
                () -> staffAssignmentService.createAssignment(teacherAssignment(teacherB, classA2, TODAY.plusDays(7))),
                ApiCode.TEACHER_WRONG_CAMPUS);
        jdbc.update("UPDATE user_accounts SET status = 'INACTIVE' WHERE id = ?", teacher2);
        expectCode(
                () -> staffAssignmentService.createAssignment(teacherAssignment(teacher2, classA2, TODAY.plusDays(7))),
                ApiCode.TEACHER_ACCOUNT_LOCKED);
        jdbc.update("UPDATE school_years SET status = 'CLOSED' WHERE id = ?", year);
        entityManager.clear();
        expectCode(
                () -> staffAssignmentService.createAssignment(teacherAssignment(teacher1, classA2, TODAY.plusDays(7))),
                ApiCode.SCHOOL_YEAR_CLOSED);
    }

    @Test
    @DisplayName("AUTH-24: dạy thay bắt buộc ngày kết thúc và chỉ cho giáo viên")
    void substituteNeedsEndDateAndTeacherRole() {
        expectCode(
                () -> staffAssignmentService.createAssignment(substituteAssignment(teacher1, classA2, null)),
                ApiCode.SUBSTITUTE_END_DATE_REQUIRED);
        Long campus = jdbc.queryForObject("SELECT campus_id FROM classrooms WHERE id = ?", Long.class, classA2);
        expectCode(
                () -> staffAssignmentService.createAssignment(new NewStaffAssignment(
                        teacher3,
                        StaffRole.KITCHEN_STAFF,
                        campus,
                        null,
                        TODAY,
                        TODAY.plusDays(7),
                        principal.userId(),
                        true)),
                ApiCode.SUBSTITUTE_TEACHER_ONLY);
    }

    private NewStaffAssignment teacherAssignment(long teacherId, long classroomId, LocalDate validTo) {
        return new NewStaffAssignment(
                teacherId, StaffRole.TEACHER, null, classroomId, TODAY, validTo, principal.userId(), false);
    }

    // Dạy thay ở lớp A2 cho teacher3 (GV đứng lớp A2)
    private NewStaffAssignment substituteAssignment(long teacherId, long classroomId, LocalDate validTo) {
        return substituteFor(teacherId, classroomId, validTo, teacher3);
    }

    private NewStaffAssignment substituteFor(long teacherId, long classroomId, LocalDate validTo, Long replaced) {
        return new NewStaffAssignment(
                teacherId, StaffRole.TEACHER, null, classroomId, TODAY, validTo, principal.userId(), true, replaced);
    }

    @Test
    @DisplayName("SCH-04: chỉ cử đi dạy thay khi lớp của cô đó vẫn đủ 2 cô; đã có người thay thì được")
    void substituteMustLeaveHomeClassWithTwoTeachers() {
        LocalDate end = TODAY.plusDays(7);
        // A1 chỉ có teacher1 và teacher2
        expectCode(
                () -> staffAssignmentService.createAssignment(substituteAssignment(teacher1, classA2, end)),
                ApiCode.SUBSTITUTE_HOME_CLASS_SHORT);

        long cover = freeTeacher("teacherCover");
        StaffAssignmentResponse covering =
                staffAssignmentService.createAssignment(substituteFor(cover, classA1, end, teacher1));
        assertThat(staffAssignmentService
                        .createAssignment(substituteAssignment(teacher1, classA2, end))
                        .substitute())
                .isTrue();

        // Đang có cô đi dạy thay thì không kết thúc sớm đợt của người thay ở lớp gốc
        expectCode(
                () -> staffAssignmentService.endAssignment(covering.id(), TODAY),
                ApiCode.SUBSTITUTE_COVER_STILL_NEEDED);
    }

    @Test
    @DisplayName("SCH-04: người thay chỉ phủ một phần đợt đi thì vẫn chặn; lớp 3 cô cử được 1 người")
    void coverMustSpanWholeAbsence() {
        long cover = freeTeacher("teacherShortCover");
        staffAssignmentService.createAssignment(substituteFor(cover, classA1, TODAY.plusDays(1), teacher1));
        expectCode(
                () -> staffAssignmentService.createAssignment(
                        substituteAssignment(teacher1, classA2, TODAY.plusDays(7))),
                ApiCode.SUBSTITUTE_HOME_CLASS_SHORT);

        teacherOf(freeTeacher("teacherThirdA1"), classA1);
        assertThat(staffAssignmentService
                        .createAssignment(substituteAssignment(teacher2, classA2, TODAY.plusDays(7)))
                        .substitute())
                .isTrue();
    }

    @Test
    @DisplayName(
            "AUTH-24: danh sách lớp đánh dấu người dạy thay và vẫn báo thiếu giáo viên; sao chép năm không chép họ")
    void classListMarksSubstitutes() {
        long cover = freeTeacher("teacherList");
        staffAssignmentService.createAssignment(substituteFor(cover, classA2, TODAY.plusDays(7), teacher3));

        var a2 = classManagementService.getSchoolStructure(principal, year, null).classes().stream()
                .filter(c -> c.id().equals(classA2))
                .findFirst()
                .orElseThrow();

        assertThat(a2.teacherIds()).containsExactlyInAnyOrder(teacher3, cover);
        assertThat(a2.substituteTeacherIds()).containsExactly(cover);
        assertThat(a2.missingTeachers()).isEqualTo(1);
    }

    @Test
    @DisplayName("SCH-04: danh sách dạy thay nêu giáo viên không chọn được trong khoảng ngày")
    void substituteAvailabilityExplainsWhoCannotGo() {
        long busy = freeTeacher("teacherBusy");
        long free = freeTeacher("teacherIdle");
        staffAssignmentService.createAssignment(substituteFor(busy, classA2, TODAY.plusDays(7), teacher3));

        var unavailable = service.getUnavailableSubstitutes(principal, classA1, TODAY, TODAY.plusDays(3));

        assertThat(unavailable)
                .extracting(u -> u.teacherId(), u -> u.reason())
                .contains(
                        org.assertj.core.api.Assertions.tuple(busy, "Đang dạy thay lớp khác"),
                        org.assertj.core.api.Assertions.tuple(teacher1, "Đang đứng lớp này"),
                        org.assertj.core.api.Assertions.tuple(teacher3, "Lớp đang dạy sẽ thiếu giáo viên"));
        assertThat(unavailable).extracting(u -> u.teacherId()).doesNotContain(free);
    }

    @Test
    @DisplayName("AUTH-16: kết thúc sớm đợt dạy thay, đợt chưa bắt đầu thì hủy; phân công chính giữ nguyên")
    void substituteEndsEarlyOrIsCancelledBeforeStarting() {
        long cover = freeTeacher("teacherEnd");
        StaffAssignmentResponse running =
                staffAssignmentService.createAssignment(substituteFor(cover, classA2, TODAY.plusDays(7), teacher3));

        staffAssignmentService.endAssignment(running.id(), TODAY);
        assertThat(classRow(classA2).substitutes())
                .extracting(ClassTeachersResponse.Substitute::validTo)
                .containsExactly(TODAY);

        StaffAssignmentResponse upcoming = staffAssignmentService.createAssignment(new NewStaffAssignment(
                cover,
                StaffRole.TEACHER,
                null,
                classA2,
                TODAY.plusDays(14),
                TODAY.plusDays(16),
                principal.userId(),
                true,
                teacher3));
        assertThat(classRow(classA2).substitutes())
                .extracting(ClassTeachersResponse.Substitute::assignmentId)
                .contains(upcoming.id());

        staffAssignmentService.endAssignment(upcoming.id(), TODAY);

        assertThat(classRow(classA2).substitutes())
                .extracting(ClassTeachersResponse.Substitute::assignmentId)
                .containsExactly(running.id());
        assertThat(classRow(classA2).teacherIds()).containsExactly(teacher3);
    }

    @Test
    @DisplayName("AUTH-16, SCH-04: dạy thay phải chọn dạy thay cho GV đứng lớp; mỗi GV một người dạy thay cùng lúc")
    void substituteMustNameReplacedClassTeacher() {
        teacherOf(freeTeacher("teacherSpare"), classA1);
        LocalDate end = TODAY.plusDays(7);
        expectError(
                () -> staffAssignmentService.createAssignment(substituteFor(teacher1, classA2, end, null)),
                ApiCode.SUBSTITUTE_REPLACED_REQUIRED);
        // teacher2 không đứng lớp A2
        expectError(
                () -> staffAssignmentService.createAssignment(substituteFor(teacher1, classA2, end, teacher2)),
                ApiCode.SUBSTITUTE_REPLACED_NOT_IN_CLASS);
        // GV đứng lớp A2 không dạy thay cho lớp mình
        long teacher4 = user("teacher4");
        teacherOf(teacher4, classA2);
        expectError(
                () -> staffAssignmentService.createAssignment(substituteFor(teacher4, classA2, end, teacher3)),
                ApiCode.SUBSTITUTE_IS_CLASS_TEACHER);

        long free = freeTeacher("teacherFree");
        StaffAssignmentResponse created =
                staffAssignmentService.createAssignment(substituteFor(free, classA2, end, teacher3));
        assertThat(created.replacedTeacherId()).isEqualTo(teacher3);
        // Đã có người dạy thay cho teacher3 trong khoảng này
        long teacher5 = user("teacher5");
        jdbc.update("UPDATE user_accounts SET primary_role = 'TEACHER' WHERE id = ?", teacher5);
        expectError(
                () -> staffAssignmentService.createAssignment(substituteFor(teacher5, classA2, end, teacher3)),
                ApiCode.SUBSTITUTE_ALREADY_COVERED);
    }

    private long user(String username) {
        return insertId("INSERT INTO user_accounts (keycloak_user_id, username, full_name) VALUES ('kc-" + username
                + "', '" + username + "', '" + username + " IT') RETURNING id");
    }

    @Test
    @DisplayName("CFG-YR-05: GV và Tổ trưởng năm sau có quyền từ ngày mở chuẩn bị để soạn giáo án")
    void plannedYearAssignmentsStartFromPreparationDate() {
        long planned = insertId("INSERT INTO school_years (name, prep_date, start_date, end_date, status) "
                + "VALUES ('2027-2028', '2027-08-05', '2027-09-06', '2028-05-31', 'PLANNED') RETURNING id");
        long campusId = jdbc.queryForObject("SELECT campus_id FROM classrooms WHERE id = ?", Long.class, classA1);
        long plannedClass = insertId("INSERT INTO classrooms (campus_id, school_year_id, name, age_group_id, capacity)"
                + " VALUES (" + campusId + ", " + planned + ", 'Lớp A1 năm sau', " + ageGroup4 + ", 25) RETURNING id");
        jdbc.update(
                "INSERT INTO school_year_age_group_members (school_year_id, age_group_id, name, short_name, age_from_months, age_to_months, meal_sessions, max_class_size, nutrition_note) "
                        + "SELECT ?, id, name, short_name, age_from_months, age_to_months, meal_sessions, max_class_size, nutrition_note FROM age_groups",
                planned);
        LocalDate prep = LocalDate.of(2027, 8, 5);

        service.assignClassTeachers(principal, plannedClass, new ClassTeachersRequest(List.of(teacher1), teacher1));
        service.assignTeamLeader(principal, new TeamLeaderRequest(planned, ageGroup4, teacher2));

        assertThat(staffAssignmentService.hasActiveTeacherAssignment(teacher1, plannedClass, prep))
                .isTrue();
        assertThat(staffAssignmentService.hasActiveTeacherAssignment(teacher1, plannedClass, prep.minusDays(1)))
                .isFalse();
        assertThat(staffAssignmentService.findYearTeamLeaderIds(ageGroup4, planned, prep))
                .containsExactly(teacher2);
        assertThat(staffAssignmentService.findYearTeamLeaderIds(ageGroup4, planned, prep.minusDays(1)))
                .isEmpty();
        // Năm đang chạy không đổi: GV lớp hiện tại vẫn còn quyền
        assertThat(staffAssignmentService.hasActiveTeacherAssignment(teacher1, classA1, TODAY))
                .isTrue();
    }

    private long classroom(long campusId, String name) {
        return insertId("INSERT INTO classrooms (campus_id, school_year_id, name, age_group_id, capacity) VALUES ("
                + campusId + ", " + year + ", '" + name + "', " + ageGroup3 + ", 25) RETURNING id");
    }

    // Kết thúc mọi phân công của giáo viên từ hôm qua (để phân công sang lớp khác)
    private void endAssignments(long userId) {
        jdbc.update("UPDATE staff_assignments SET valid_to = ? WHERE user_id = ?", TODAY.minusDays(1), userId);
    }

    private void teacherOf(long userId, long classroomId) {
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, classroom_id, valid_from) "
                        + "VALUES (?, 'TEACHER', ?, '2026-09-01')",
                userId,
                classroomId);
    }

    private static void expectError(ThrowingCallable call, ApiCode apiCode) {
        assertThatThrownBy(call)
                .isInstanceOf(GlobalException.class)
                .extracting(ex -> ((GlobalException) ex).getApiCode().getHttpStatus())
                .isEqualTo(apiCode.getHttpStatus());
    }

    private static void expectCode(ThrowingCallable call, ApiCode apiCode) {
        assertThatThrownBy(call)
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(apiCode);
    }

    private long insertId(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    @Test
    @DisplayName(
            "Tổ trưởng chỉ có quyền ở nhóm tuổi mình trong đúng năm được phân công (valid_to trống không tràn năm)")
    void teamLeaderScopeFollowsSchoolYear() {
        long closed = insertId("INSERT INTO school_years (name, start_date, end_date, status) "
                + "VALUES ('2025-2026', '2025-09-01', '2026-05-31', 'CLOSED') RETURNING id");
        long planned = insertId("INSERT INTO school_years (name, start_date, end_date, status) "
                + "VALUES ('2027-2028', '2027-09-01', '2028-05-31', 'PLANNED') RETURNING id");
        // Dữ liệu thật hay để trống valid_to: teacher2 tổ trưởng năm nay, teacher1 năm sau, teacher3 năm trước
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, age_group_id, school_year_id, valid_from)"
                        + " VALUES (?, 'AGE_GROUP_TEAM_LEADER', ?, ?, '2026-09-01')",
                teacher2,
                ageGroup4,
                year);
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, age_group_id, school_year_id, valid_from)"
                        + " VALUES (?, 'AGE_GROUP_TEAM_LEADER', ?, ?, '2027-09-01')",
                teacher1,
                ageGroup4,
                planned);
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, age_group_id, school_year_id, valid_from,"
                        + " valid_to) VALUES (?, 'AGE_GROUP_TEAM_LEADER', ?, ?, '2025-09-01', '2026-05-31')",
                teacher3,
                ageGroup4,
                closed);

        assertThat(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(teacher2, year, TODAY))
                .containsExactly(ageGroup4);
        assertThat(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(teacher2, null, TODAY))
                .as("null = năm đang hoạt động")
                .containsExactly(ageGroup4);
        assertThat(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(teacher2, planned, TODAY))
                .isEmpty();
        assertThat(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(teacher2, closed, TODAY))
                .isEmpty();
        assertThat(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(teacher1, year, TODAY))
                .isEmpty();
        assertThat(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(teacher1, planned, TODAY))
                .as("năm sắp diễn ra: tổ trưởng năm đó (giai đoạn chuẩn bị)")
                .containsExactly(ageGroup4);
        assertThat(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(teacher3, closed, TODAY))
                .as("năm đã kết thúc: tổ trưởng năm đó vẫn xem lại được")
                .containsExactly(ageGroup4);
        assertThat(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(teacher3, year, TODAY))
                .isEmpty();

        // Năm đang chạy: phân công bắt đầu sau hôm nay chưa có quyền
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, age_group_id, school_year_id, valid_from)"
                        + " VALUES (?, 'AGE_GROUP_TEAM_LEADER', ?, ?, '2026-11-15')",
                teacher3,
                ageGroup4,
                year);
        assertThat(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(teacher3, year, TODAY))
                .isEmpty();
        assertThat(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(teacher3, year, LocalDate.of(2026, 11, 15)))
                .containsExactly(ageGroup4);

        assertThat(staffAssignmentService.findYearTeamLeaderIds(ageGroup4, year, TODAY))
                .containsExactly(teacher2);
        assertThat(staffAssignmentService.findYearTeamLeaderIds(ageGroup4, planned, LocalDate.of(2027, 10, 1)))
                .containsExactly(teacher1);
    }

    @Test
    @DisplayName("Phân công tổ trưởng cũ không ghi năm học, valid_to trống: chỉ thuộc năm đầu tiên tính từ valid_from")
    void legacyTeamLeaderWithoutYearStaysInItsYear() {
        long planned = insertId("INSERT INTO school_years (name, start_date, end_date, status) "
                + "VALUES ('2027-2028', '2027-09-01', '2028-05-31', 'PLANNED') RETURNING id");
        // teacher2: tổ trưởng MG lớn 2026-2027 nhập trước khi có school_year_id; teacher1: tổ trưởng 2027-2028
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, age_group_id, valid_from)"
                        + " VALUES (?, 'AGE_GROUP_TEAM_LEADER', ?, '2026-09-01')",
                teacher2,
                ageGroup4);
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, age_group_id, school_year_id, valid_from)"
                        + " VALUES (?, 'AGE_GROUP_TEAM_LEADER', ?, ?, '2027-09-01')",
                teacher1,
                ageGroup4,
                planned);

        assertThat(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(teacher2, year, TODAY))
                .containsExactly(ageGroup4);
        assertThat(staffAssignmentService.findScopedTeamLeaderAgeGroupIds(teacher2, planned, TODAY))
                .as("năm sau không còn là tổ trưởng")
                .isEmpty();
        assertThat(staffAssignmentService.findYearTeamLeaderIds(ageGroup4, planned, LocalDate.of(2027, 10, 1)))
                .containsExactly(teacher1);
        assertThat(service.getTeamLeaders(principal, planned).teamLeaders())
                .extracting(TeamLeaderResponse.Leader::userId)
                .containsExactly(teacher1);
        assertThat(service.getTeamLeaders(principal, year).teamLeaders())
                .extracting(TeamLeaderResponse.Leader::userId)
                .containsExactly(teacher2);
    }
}
