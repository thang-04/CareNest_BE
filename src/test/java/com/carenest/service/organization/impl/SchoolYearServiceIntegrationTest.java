package com.carenest.service.organization.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.carenest.dto.organization.SchoolYearDetailResponse;
import com.carenest.dto.organization.SchoolYearRequest;
import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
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

/** Vòng đời năm học trên PostgreSQL thật (V13: status, unique 1 năm ACTIVE, FK chặn xóa). Mỗi test rollback. Cần Docker. */
@SpringBootTest
@Transactional
@Testcontainers(disabledWithoutDocker = true)
class SchoolYearServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2027-08-30T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        }
    }

    @Autowired
    private SchoolYearService service;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    private CurrentUser principal;
    private long currentYear;

    @BeforeEach
    void setUp() {
        long principalId = insertId("INSERT INTO user_accounts (keycloak_user_id, username, full_name) "
                + "VALUES ('kc-principal', 'principal.it', 'Principal IT') RETURNING id");
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, valid_from) VALUES (?, 'PRINCIPAL', '2026-01-01')",
                principalId);
        principal = new CurrentUser(
                principalId, "kc-principal", "principal.it", "Principal IT", null, Set.of(CareNestRole.PRINCIPAL));
        currentYear = insertId("INSERT INTO school_years (name, start_date, end_date, status) "
                + "VALUES ('2026-2027', '2026-09-01', '2027-05-31', 'ACTIVE') RETURNING id");
    }

    @Test
    void createListActivateKeepsSingleActiveYear() {
        SchoolYearDetailResponse next = service.createSchoolYear(
                principal, new SchoolYearRequest("2027-2028", LocalDate.of(2027, 9, 5), LocalDate.of(2028, 5, 31)));
        assertThat(next.status()).isEqualTo(SchoolYearStatus.PLANNED);

        SchoolYearDetailResponse activated = service.activateSchoolYear(principal, next.id(), "2027-2028");

        assertThat(activated.status()).isEqualTo(SchoolYearStatus.ACTIVE);
        assertThat(statusOf(currentYear)).isEqualTo("CLOSED");
        Integer activeCount =
                jdbc.queryForObject("SELECT count(*) FROM school_years WHERE status = 'ACTIVE'", Integer.class);
        assertThat(activeCount).isEqualTo(1);

        List<SchoolYearDetailResponse> years = service.getSchoolYears(principal, null);
        assertThat(years).extracting(SchoolYearDetailResponse::name).containsExactly("2027-2028", "2026-2027");
    }

    @Test
    @DisplayName("CFG-YR-05: ngày mở chuẩn bị mặc định 1 tháng trước ngày bắt đầu, kẹp vào khoảng hợp lệ")
    void prepDateDefaultsIntoValidRange() {
        // Hôm nay 30/08/2027: 1 tháng trước 05/09/2027 là 05/08 đã qua ⇒ kẹp về hôm nay
        SchoolYearDetailResponse next = service.createSchoolYear(
                principal, new SchoolYearRequest("2027-2028", LocalDate.of(2027, 9, 5), LocalDate.of(2028, 5, 31)));
        assertThat(next.prepDate()).isEqualTo(LocalDate.of(2027, 8, 30));
        assertThat(next.preparing()).isTrue();
    }

    @Test
    @DisplayName("CFG-YR-05: ngày mở chuẩn bị phải trước ngày bắt đầu, sau năm trước, không trước hôm nay")
    void prepDateIsValidated() {
        SchoolYearDetailResponse next = service.createSchoolYear(
                principal, new SchoolYearRequest("2027-2028", LocalDate.of(2027, 9, 5), LocalDate.of(2028, 5, 31)));
        assertThatThrownBy(() -> service.updateSchoolYear(principal, next.id(), request(LocalDate.of(2027, 9, 5))))
                .isInstanceOf(GlobalException.class)
                .hasMessage(ApiCode.SCHOOL_YEAR_PREP_AFTER_START.format());
        assertThatThrownBy(() -> service.updateSchoolYear(principal, next.id(), request(LocalDate.of(2027, 5, 31))))
                .isInstanceOf(GlobalException.class)
                .hasMessage(ApiCode.SCHOOL_YEAR_PREP_BEFORE_PREVIOUS_END.format("2026-2027", "31/05/2027"));
        assertThatThrownBy(() -> service.updateSchoolYear(principal, next.id(), request(LocalDate.of(2027, 8, 20))))
                .isInstanceOf(GlobalException.class)
                .hasMessage(ApiCode.SCHOOL_YEAR_PREP_IN_PAST.format());
        SchoolYearDetailResponse later =
                service.updateSchoolYear(principal, next.id(), request(LocalDate.of(2027, 9, 1)));
        assertThat(later.prepDate()).isEqualTo(LocalDate.of(2027, 9, 1));
        assertThat(later.preparing()).isFalse();
        // Đổi ngày bắt đầu sớm lại làm ngày mở chuẩn bị đang có không còn hợp lệ ⇒ báo lỗi ngày mở chuẩn bị
        assertThatThrownBy(() -> service.updateSchoolYear(
                        principal,
                        next.id(),
                        new SchoolYearRequest("2027-2028", LocalDate.of(2027, 9, 1), LocalDate.of(2028, 5, 31), null)))
                .isInstanceOf(GlobalException.class)
                .hasMessage(ApiCode.SCHOOL_YEAR_PREP_AFTER_START.format());
    }

    @Test
    @DisplayName("CFG-YR-05: năm đã bắt đầu không đổi được ngày mở chuẩn bị")
    void prepDateLockedAfterYearStarted() {
        jdbc.update("UPDATE school_years SET prep_date = '2026-08-01' WHERE id = ?", currentYear);
        SchoolYearRequest changed = new SchoolYearRequest(
                "2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 9, 1), LocalDate.of(2026, 8, 15));
        assertThatThrownBy(() -> service.updateSchoolYear(principal, currentYear, changed))
                .isInstanceOf(GlobalException.class)
                .hasMessage(ApiCode.SCHOOL_YEAR_PREP_LOCKED.format());
        // Gửi lại đúng ngày cũ (đã qua) vẫn lưu được
        SchoolYearDetailResponse same = service.updateSchoolYear(
                principal,
                currentYear,
                new SchoolYearRequest(
                        "2026-2027", LocalDate.of(2026, 9, 1), LocalDate.of(2027, 9, 1), LocalDate.of(2026, 8, 1)));
        assertThat(same.prepDate()).isEqualTo(LocalDate.of(2026, 8, 1));
    }

    @Test
    @DisplayName(
            "CFG-YR-05: GV chỉ thấy năm sắp diễn ra từ ngày mở chuẩn bị, khi được phân công năm đó; HT thấy mọi năm")
    void teacherSeesPlannedYearOnlyFromPrepDate() {
        SchoolYearDetailResponse next = service.createSchoolYear(principal, request(LocalDate.of(2027, 9, 1)));
        long teacherId = insertId("INSERT INTO user_accounts (keycloak_user_id, username, full_name) "
                + "VALUES ('kc-t', 't.it', 'T') RETURNING id");
        CurrentUser teacher = new CurrentUser(teacherId, "kc-t", "t.it", "T", null, Set.of(CareNestRole.TEACHER));
        long campus = insertId("INSERT INTO campuses (code, name) VALUES ('CS-V', 'Campus V') RETURNING id");
        long ageGroup = jdbc.queryForObject("SELECT id FROM age_groups WHERE code = 'ag-3'", Long.class);
        long cls = insertId("INSERT INTO classrooms (campus_id, school_year_id, name, age_group_id, capacity) VALUES ("
                + campus + ", " + next.id() + ", 'Lớp V', " + ageGroup + ", 25) RETURNING id");
        teacherRow(teacherId, cls, "2027-09-01");

        assertThat(service.getSchoolYears(teacher, null))
                .extracting(SchoolYearDetailResponse::name)
                .containsExactly("2026-2027");
        assertThat(service.getSchoolYears(principal, null)).hasSize(2);
        assertThatThrownBy(() -> service.getSchoolYear(teacher, next.id()))
                .isInstanceOf(GlobalException.class)
                .hasMessage(ApiCode.SCHOOL_YEAR_NOT_FOUND.format());

        service.updateSchoolYear(principal, next.id(), request(LocalDate.of(2027, 8, 30)));
        // Phân công theo ngày mở chuẩn bị mới (30/08 = hôm nay) ⇒ GV được phân công thấy năm
        assertThat(service.getSchoolYears(teacher, null)).hasSize(2);
        assertThat(service.getSchoolYear(teacher, next.id()).id()).isEqualTo(next.id());

        // GV không có phân công năm sau vẫn không thấy năm đó
        long otherId = insertId("INSERT INTO user_accounts (keycloak_user_id, username, full_name) "
                + "VALUES ('kc-o', 'o.it', 'O') RETURNING id");
        CurrentUser other = new CurrentUser(otherId, "kc-o", "o.it", "O", null, Set.of(CareNestRole.TEACHER));
        assertThat(service.getSchoolYears(other, null))
                .extracting(SchoolYearDetailResponse::name)
                .containsExactly("2026-2027");
        assertThatThrownBy(() -> service.getSchoolYear(other, next.id()))
                .isInstanceOf(GlobalException.class)
                .hasMessage(ApiCode.SCHOOL_YEAR_NOT_FOUND.format());
    }

    @Test
    @DisplayName(
            "CFG-YR-05: PHT còn phân công điểm trường thấy năm sắp diễn ra từ ngày mở chuẩn bị (Cần chốt 18/11/2026)")
    void vicePrincipalSeesPlannedYearFromPrepDateWhileAssigned() {
        SchoolYearDetailResponse next = service.createSchoolYear(principal, request(LocalDate.of(2027, 9, 1)));
        long campus = insertId("INSERT INTO campuses (code, name) VALUES ('CS-P', 'Campus P') RETURNING id");
        long vpId = insertId("INSERT INTO user_accounts (keycloak_user_id, username, full_name) "
                + "VALUES ('kc-vp', 'vp.it', 'VP') RETURNING id");
        CurrentUser vp = new CurrentUser(vpId, "kc-vp", "vp.it", "VP", null, Set.of(CareNestRole.VICE_PRINCIPAL));
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, campus_id, valid_from) "
                        + "VALUES (?, 'VICE_PRINCIPAL', ?, '2026-09-01')",
                vpId,
                campus);
        // Chưa tới ngày mở chuẩn bị (01/09 > hôm nay 30/08) ⇒ PHT chưa thấy; HT vẫn thấy
        assertThat(service.getSchoolYears(vp, null))
                .extracting(SchoolYearDetailResponse::name)
                .containsExactly("2026-2027");
        assertThatThrownBy(() -> service.getSchoolYear(vp, next.id()))
                .isInstanceOf(GlobalException.class)
                .hasMessage(ApiCode.SCHOOL_YEAR_NOT_FOUND.format());
        assertThat(service.getSchoolYears(principal, null)).hasSize(2);

        service.updateSchoolYear(principal, next.id(), request(LocalDate.of(2027, 8, 30)));
        assertThat(service.getSchoolYears(vp, null)).hasSize(2);
        assertThat(service.getSchoolYear(vp, next.id()).id()).isEqualTo(next.id());

        // Phân công PHT đã kết thúc ⇒ chỉ còn thấy năm không phải năm sắp diễn ra, như danh sách lớp
        jdbc.update("UPDATE staff_assignments SET valid_to = '2027-08-01' WHERE user_id = ?", vpId);
        assertThat(service.getSchoolYears(vp, null))
                .extracting(SchoolYearDetailResponse::name)
                .containsExactly("2026-2027");
        assertThatThrownBy(() -> service.getSchoolYear(vp, next.id()))
                .isInstanceOf(GlobalException.class)
                .hasMessage(ApiCode.SCHOOL_YEAR_NOT_FOUND.format());
    }

    @Test
    @DisplayName("CFG-YR-05: đổi ngày bắt đầu năm sắp diễn ra giữ phân công tính từ ngày mở chuẩn bị")
    void movingPlannedYearStartKeepsPreparationAssignments() {
        SchoolYearDetailResponse next = service.createSchoolYear(
                principal,
                new SchoolYearRequest(
                        "2027-2028", LocalDate.of(2027, 9, 10), LocalDate.of(2028, 5, 31), LocalDate.of(2027, 9, 1)));
        long teacher = insertId("INSERT INTO user_accounts (keycloak_user_id, username, full_name) "
                + "VALUES ('kc-gv', 'gv.it', 'GV IT') RETURNING id");
        long campus = insertId("INSERT INTO campuses (code, name) VALUES ('CS-Y', 'Campus Y') RETURNING id");
        long ageGroup = jdbc.queryForObject("SELECT id FROM age_groups WHERE code = 'ag-3'", Long.class);
        long cls = insertId("INSERT INTO classrooms (campus_id, school_year_id, name, age_group_id, capacity) VALUES ("
                + campus + ", " + next.id() + ", 'Lớp Y', " + ageGroup + ", 25) RETURNING id");
        long fromPrep = teacherRow(teacher, cls, "2027-09-01");
        long legacy = teacherRow(teacher, cls, "2027-09-10");
        long later = teacherRow(teacher, cls, "2027-09-20");

        // Chỉ dời ngày bắt đầu: phân công từ ngày chuẩn bị giữ nguyên, dòng cũ ở ngày bắt đầu cũ về ngày chuẩn bị
        service.updateSchoolYear(
                principal,
                next.id(),
                new SchoolYearRequest(
                        "2027-2028", LocalDate.of(2027, 9, 12), LocalDate.of(2028, 5, 31), LocalDate.of(2027, 9, 1)));
        assertThat(validFrom(fromPrep)).isEqualTo(LocalDate.of(2027, 9, 1));
        assertThat(validFrom(legacy)).isEqualTo(LocalDate.of(2027, 9, 1));
        assertThat(validFrom(later)).isEqualTo(LocalDate.of(2027, 9, 20));

        // Đổi ngày mở chuẩn bị: phân công đang tính từ ngày chuẩn bị cũ theo ngày mới; phân công sau đó giữ nguyên
        service.updateSchoolYear(
                principal,
                next.id(),
                new SchoolYearRequest(
                        "2027-2028", LocalDate.of(2027, 9, 12), LocalDate.of(2028, 5, 31), LocalDate.of(2027, 9, 3)));
        assertThat(validFrom(fromPrep)).isEqualTo(LocalDate.of(2027, 9, 3));
        assertThat(validFrom(later)).isEqualTo(LocalDate.of(2027, 9, 20));
    }

    @Test
    @DisplayName("Năm đang chuẩn bị: đổi ngày bắt đầu không ghi đè phân công đã có hiệu lực")
    void movingPreparingYearStartKeepsStartedAssignments() {
        // Hôm nay 30/08/2027, năm sau mở chuẩn bị từ 20/08 ⇒ phân công từ 20/08 đã có hiệu lực
        long next = insertId("INSERT INTO school_years (name, prep_date, start_date, end_date) "
                + "VALUES ('2027-2028', '2027-08-20', '2027-09-10', '2028-05-31') RETURNING id");
        long teacher = insertId("INSERT INTO user_accounts (keycloak_user_id, username, full_name) "
                + "VALUES ('kc-gv2', 'gv.it2', 'GV IT 2') RETURNING id");
        long campus = insertId("INSERT INTO campuses (code, name) VALUES ('CS-Z', 'Campus Z') RETURNING id");
        long ageGroup = jdbc.queryForObject("SELECT id FROM age_groups WHERE code = 'ag-3'", Long.class);
        long cls = insertId("INSERT INTO classrooms (campus_id, school_year_id, name, age_group_id, capacity) VALUES ("
                + campus + ", " + next + ", 'Lớp Z', " + ageGroup + ", 25) RETURNING id");
        long started = teacherRow(teacher, cls, "2027-08-20");

        service.updateSchoolYear(
                principal,
                next,
                new SchoolYearRequest(
                        "2027-2028", LocalDate.of(2027, 9, 12), LocalDate.of(2028, 5, 31), LocalDate.of(2027, 8, 20)));

        assertThat(validFrom(started)).isEqualTo(LocalDate.of(2027, 8, 20));
    }

    private long teacherRow(long userId, long classroomId, String from) {
        return insertId(
                "INSERT INTO staff_assignments (user_id, staff_role, classroom_id, valid_from, valid_to)" + " VALUES ("
                        + userId + ", 'TEACHER', " + classroomId + ", '" + from + "', '2028-05-31') RETURNING id");
    }

    private LocalDate validFrom(long assignmentId) {
        return jdbc.queryForObject(
                "SELECT valid_from FROM staff_assignments WHERE id = ?", LocalDate.class, assignmentId);
    }

    private static SchoolYearRequest request(LocalDate prepDate) {
        return new SchoolYearRequest("2027-2028", LocalDate.of(2027, 9, 5), LocalDate.of(2028, 5, 31), prepDate);
    }

    @Test
    void overlappingYearIsRejected() {
        SchoolYearRequest overlapping =
                new SchoolYearRequest("2027-2028", LocalDate.of(2027, 5, 1), LocalDate.of(2028, 5, 31));

        assertThatThrownBy(() -> service.createSchoolYear(principal, overlapping))
                .isInstanceOf(GlobalException.class)
                .extracting(ex -> ((GlobalException) ex).getApiCode().getHttpStatus())
                .isEqualTo(ApiCode.CONFLICT.getHttpStatus());
    }

    @Test
    void newYearMustFollowTheLatestYear() {
        // Đang có 2026-2027: chỉ tạo được 2027-2028, không nhảy sang 2028-2029
        SchoolYearRequest skipped =
                new SchoolYearRequest("2028-2029", LocalDate.of(2028, 9, 5), LocalDate.of(2029, 5, 31));
        assertThatThrownBy(() -> service.createSchoolYear(principal, skipped))
                .isInstanceOf(GlobalException.class)
                .hasMessage(ApiCode.SCHOOL_YEAR_OUT_OF_SEQUENCE.format("2027-2028", "2026-2027"));

        service.createSchoolYear(
                principal, new SchoolYearRequest("2027-2028", LocalDate.of(2027, 9, 5), LocalDate.of(2028, 5, 31)));
        assertThat(service.findNextPlannedYear().name()).isEqualTo("2027-2028");
    }

    @Test
    void databaseRejectsSecondActiveYear() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO school_years (name, start_date, end_date, status) "
                        + "VALUES ('2030-2031', '2030-09-01', '2031-05-31', 'ACTIVE')"))
                .hasMessageContaining("uk_school_years_active");
    }

    @Test
    void deletePlannedYearAlsoDeletesItsClasses() {
        SchoolYearDetailResponse planned = service.createSchoolYear(
                principal, new SchoolYearRequest("2027-2028", LocalDate.of(2027, 9, 5), LocalDate.of(2028, 5, 31)));
        long campus = insertId("INSERT INTO campuses (code, name) VALUES ('CS-IT', 'Campus IT') RETURNING id");
        jdbc.update(
                "INSERT INTO classrooms (campus_id, school_year_id, name) VALUES (?, ?, 'Lớp IT')",
                campus,
                planned.id());

        service.deleteSchoolYear(principal, planned.id());

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM classrooms WHERE school_year_id = ?", Long.class, planned.id()))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM school_years WHERE id = ?", Long.class, planned.id()))
                .isZero();
    }

    @Test
    void deletesPlannedYearWithoutUsage() {
        SchoolYearDetailResponse planned = service.createSchoolYear(
                principal, new SchoolYearRequest("2027-2028", LocalDate.of(2027, 9, 5), LocalDate.of(2028, 5, 31)));

        service.deleteSchoolYear(principal, planned.id());

        Integer remaining =
                jdbc.queryForObject("SELECT count(*) FROM school_years WHERE id = ?", Integer.class, planned.id());
        assertThat(remaining).isZero();
    }

    @Test
    @DisplayName("Đã có đề xuất khen thưởng (mở từ ngày kết thúc HK II) thì khóa ngày HK II, HK I vẫn đổi được")
    void yearEndDataLocksSemesterTwoDates() {
        service.updateSemester(
                principal, currentYear, semesters("2026-09-01", "2027-01-15", "2027-01-18", "2027-05-31"));
        long campus = insertId("INSERT INTO campuses (code, name) VALUES ('CS-RW', 'Campus RW') RETURNING id");
        long classroom = jdbc.queryForObject(
                "INSERT INTO classrooms (campus_id, school_year_id, name) VALUES (?, ?, 'Lớp RW') RETURNING id",
                Long.class,
                campus,
                currentYear);
        jdbc.update(
                "INSERT INTO reward_lists (classroom_id, campus_id, school_year_id, status, created_by, updated_by,"
                        + " created_at, updated_at) VALUES (?, ?, ?, 'DRAFT', ?, ?, now(), now())",
                classroom,
                campus,
                currentYear,
                principal.userId(),
                principal.userId());

        assertThatThrownBy(() -> service.updateSemester(
                        principal, currentYear, semesters("2026-09-01", "2027-01-15", "2027-01-18", "2027-05-20")))
                .isInstanceOf(GlobalException.class)
                .extracting(ex -> ((GlobalException) ex).getApiCode())
                .isEqualTo(ApiCode.SEMESTER_DATES_LOCKED);
        assertThat(service.getSemesterLocks(principal, currentYear))
                .isEqualTo(new com.carenest.dto.organization.SemesterLockResponse(false, true));

        // HK I không bị khóa vì dữ liệu cuối năm, nhưng đã kết thúc theo thời gian nên cũng không đổi được
        assertThatThrownBy(() -> service.updateSemester(
                        principal, currentYear, semesters("2026-09-01", "2027-01-14", "2027-01-18", "2027-05-31")))
                .isInstanceOf(GlobalException.class)
                .extracting(ex -> ((GlobalException) ex).getApiCode())
                .isEqualTo(ApiCode.SEMESTER_STARTED);
    }

    @Test
    @DisplayName("EDU-76: kế hoạch học kỳ đã nộp, duyệt thì không dời ngày làm chủ đề đổi học kỳ hoặc dời hạn")
    void approvedSemesterPlanGuardsSemesterDates() {
        long year = insertId("INSERT INTO school_years (name, start_date, end_date, status) "
                + "VALUES ('2027-2028', '2027-09-06', '2028-05-31', 'PLANNED') RETURNING id");
        service.updateSemester(principal, year, semesters("2027-09-06", "2028-01-14", "2028-01-17", "2028-05-31"));
        long campus = insertId("INSERT INTO campuses (code, name) VALUES ('CS-SP', 'Campus SP') RETURNING id");
        long ageGroup = jdbc.queryForObject("SELECT id FROM age_groups WHERE code = 'ag-3'", Long.class);
        long classroom = insertId("INSERT INTO classrooms (campus_id, school_year_id, name, age_group_id) VALUES ("
                + campus + ", " + year + ", 'Lớp SP', " + ageGroup + ") RETURNING id");
        long source = com.carenest.support.YearPlanSource.published(jdbc, year, ageGroup, principal.userId());
        long plan = insertId(
                "INSERT INTO edu_team_plan_docs (curriculum_source_plan_id, code, school_year_id, age_group_id, title,"
                        + " status, created_by, version_no) VALUES (" + source + ", 'KH-SP', " + year + ", " + ageGroup
                        + ", 'KH', 'APPROVED', " + principal.userId() + ", 1) RETURNING id");
        jdbc.update(
                "INSERT INTO edu_themes (team_plan_id, sort_order, name, start_date, end_date)"
                        + " VALUES (?, 1, 'Tết', '2028-01-17', '2028-01-28')",
                plan);
        long doc = insertId("INSERT INTO edu_semester_packages (doc_key, classroom_id, team_plan_id, semester_no,"
                + " created_by, updated_by) VALUES ('sp-test', " + classroom + ", " + plan + ", 2, "
                + principal.userId() + ", " + principal.userId() + ") RETURNING id");

        // Hồ sơ còn nháp: đổi tự do
        service.updateSemester(principal, year, semesters("2027-09-06", "2028-01-14", "2028-01-18", "2028-05-31"));
        service.updateSemester(principal, year, semesters("2027-09-06", "2028-01-14", "2028-01-17", "2028-05-31"));
        jdbc.update("UPDATE edu_semester_packages SET status = 'APPROVED' WHERE id = ?", doc);
        // Đổi trạng thái bằng SQL: bỏ bản đã nạp trong phiên để đọc lại
        entityManager.clear();

        // Chủ đề Tết nhảy từ học kỳ II sang học kỳ I
        assertThatThrownBy(() -> service.updateSemester(
                        principal, year, semesters("2027-09-06", "2028-01-21", "2028-01-24", "2028-05-31")))
                .isInstanceOf(GlobalException.class)
                .hasMessageContaining("Tết")
                .extracting(ex -> ((GlobalException) ex).getApiCode())
                .isEqualTo(ApiCode.SEMESTER_PLAN_CONFLICT);
        // Dời ngày bắt đầu học kỳ II là dời hạn của hồ sơ đã duyệt
        assertThatThrownBy(() -> service.updateSemester(
                        principal, year, semesters("2027-09-06", "2028-01-12", "2028-01-13", "2028-05-31")))
                .isInstanceOf(GlobalException.class)
                .extracting(ex -> ((GlobalException) ex).getApiCode())
                .isEqualTo(ApiCode.SEMESTER_PLAN_CONFLICT);
        // Không chủ đề nào đổi học kỳ, ngày bắt đầu giữ nguyên: đổi được
        SchoolYearDetailResponse updated = service.updateSemester(
                principal, year, semesters("2027-09-06", "2028-01-12", "2028-01-17", "2028-05-26"));
        assertThat(updated.semester2End()).isEqualTo(LocalDate.of(2028, 5, 26));
    }

    private static com.carenest.dto.organization.SchoolYearSemesterRequest semesters(
            String s1Start, String s1End, String s2Start, String s2End) {
        return new com.carenest.dto.organization.SchoolYearSemesterRequest(
                LocalDate.parse(s1Start), LocalDate.parse(s1End), LocalDate.parse(s2Start), LocalDate.parse(s2End));
    }

    private String statusOf(long schoolYearId) {
        return jdbc.queryForObject("SELECT status FROM school_years WHERE id = ?", String.class, schoolYearId);
    }

    private long insertId(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
