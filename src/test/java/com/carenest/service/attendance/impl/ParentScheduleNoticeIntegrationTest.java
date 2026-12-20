package com.carenest.service.attendance.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.carenest.dto.organization.CutoffRequest;
import com.carenest.security.CurrentUser;
import com.carenest.service.organization.AttendanceCutoffService;
import com.carenest.utils.enums.CareNestRole;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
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

/** ATT-06, OBS-31: HT đổi hoặc hủy lịch đổi giờ của trường thì báo phụ huynh có con đang học. Hôm nay = 22/10/2026. */
@SpringBootTest
@Transactional
@Testcontainers(disabledWithoutDocker = true)
class ParentScheduleNoticeIntegrationTest {

    private static final LocalDate YEAR_START = LocalDate.of(2026, 9, 1);
    private static final LocalDate DECEMBER = LocalDate.of(2026, 12, 1);
    private static final LocalTime CUTOFF = LocalTime.of(8, 30);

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
    private AttendanceCutoffService service;

    @Autowired
    private JdbcTemplate jdbc;

    private CurrentUser principal;
    private long year;
    private long parent;

    @BeforeEach
    void setUp() {
        long principalId = user("principal.it");
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, valid_from) VALUES (?, 'PRINCIPAL', '2026-01-01')",
                principalId);
        principal = new CurrentUser(principalId, "kc-p", "principal.it", "P", null, Set.of(CareNestRole.PRINCIPAL));
        long campus = insertId("INSERT INTO campuses (code, name, is_main) VALUES ('CS-A', 'A', TRUE) RETURNING id");
        year = insertId("INSERT INTO school_years (name, start_date, end_date, status) "
                + "VALUES ('2026-2027', '2026-09-01', '2027-05-31', 'ACTIVE') RETURNING id");
        com.carenest.support.YearAgeGroupFixture.apply(jdbc, year);
        long ageGroup = jdbc.queryForObject("SELECT id FROM age_groups WHERE code = 'ag-3'", Long.class);
        long classroom = insertId("INSERT INTO classrooms (campus_id, school_year_id, name, age_group_id) VALUES ("
                + campus + ", " + year + ", 'Lớp A', " + ageGroup + ") RETURNING id");
        parent = user("parent.it");
        // Phụ huynh có hai con đang học chỉ nhận một thông báo
        link(parent, child("Bé thử một", classroom, null), "0900000009");
        link(parent, child("Bé thử hai", classroom, null), "0900000009");
        // Trẻ đã rời lớp trước hôm nay
        link(user("left.it"), child("Bé thử ba", classroom, "2026-10-01"), "0900000008");
        service.saveCutoff(principal, year, new CutoffRequest(CUTOFF, YEAR_START, null));
    }

    @Test
    @DisplayName("Lần đặt đầu của năm không báo phụ huynh")
    void firstSettingIsSilent() {
        assertThat(notices()).isEmpty();
    }

    @Test
    @DisplayName("Đổi giờ: chỉ phụ huynh có con đang học nhận một thông báo, nêu đúng giờ thay đổi")
    void changeNotifiesParentsOfCurrentChildrenWithChangedTimesOnly() {
        service.saveCutoff(principal, year, dropoffFrom(DECEMBER, LocalTime.of(6, 45), "Giờ mùa đông"));

        assertThat(notices()).singleElement().satisfies(n -> {
            assertThat(n.get("user_id")).isEqualTo(parent);
            assertThat(n.get("title")).isEqualTo("Trường đổi giờ từ 01/12/2026");
            assertThat(n.get("body"))
                    .isEqualTo("Trường mở cửa đón bé: 06:30 đổi thành 06:45\nCác giờ khác giữ nguyên.");
            assertThat(n.get("child_id")).isNull();
        });
    }

    @Test
    @DisplayName("Chỉ sửa ghi chú hoặc lưu lại giờ cũ cho ngày khác: không báo phụ huynh")
    void sameTimesAreSilent() {
        service.saveCutoff(principal, year, new CutoffRequest(CUTOFF, DECEMBER, "Nhắc lại"));

        assertThat(notices()).isEmpty();
    }

    @Test
    @DisplayName("Đổi đủ mười giờ: thông báo còn nguyên, không bị cắt ở 500 ký tự")
    void everyTimeChangedStillFits() {
        service.saveCutoff(
                principal,
                year,
                new CutoffRequest(
                        LocalTime.of(8, 45),
                        DECEMBER,
                        null,
                        LocalTime.of(14, 15),
                        LocalTime.of(6, 45),
                        LocalTime.of(7, 15),
                        LocalTime.of(11, 15),
                        LocalTime.of(13, 45),
                        LocalTime.of(15, 15),
                        LocalTime.of(15, 10),
                        LocalTime.of(17, 10),
                        LocalTime.of(17, 15)));

        String body = (String) notices().getFirst().get("body");
        assertThat(body.lines()).hasSize(10).allMatch(line -> line.contains(" đổi thành "));
        assertThat(body).doesNotContain("…").doesNotContain("Các giờ khác giữ nguyên");
    }

    @Test
    @DisplayName("Hủy lịch đổi giờ, hoặc lưu lại giờ cũ cho ngày đã hẹn: báo phụ huynh là trường không đổi giờ")
    void cancelledOrRevertedChangeNotifiesParents() {
        LocalDate january = LocalDate.of(2027, 1, 4);
        service.saveCutoff(principal, year, dropoffFrom(DECEMBER, LocalTime.of(6, 45), null));
        service.cancelScheduledCutoff(principal, year, DECEMBER);
        service.saveCutoff(principal, year, dropoffFrom(january, LocalTime.of(6, 45), null));
        service.saveCutoff(principal, year, dropoffFrom(january, LocalTime.of(6, 30), null));

        assertThat(notices())
                .extracting(n -> n.get("title"))
                .containsExactly(
                        "Trường đổi giờ từ 01/12/2026",
                        "Trường không đổi giờ từ 01/12/2026",
                        "Trường đổi giờ từ 04/01/2027",
                        "Trường không đổi giờ từ 04/01/2027");
        assertThat(notices().get(1).get("body"))
                .isEqualTo("Lịch đổi giờ đã báo trước đó không còn áp dụng. Giờ đưa đón bé giữ như cũ.");
    }

    @Test
    @DisplayName("Đổi giờ của năm sắp diễn ra: chưa báo phụ huynh")
    void plannedYearIsSilent() {
        long next = insertId("INSERT INTO school_years (name, start_date, end_date, status) "
                + "VALUES ('2027-2028', '2027-09-01', '2028-05-31', 'PLANNED') RETURNING id");
        service.saveCutoff(principal, next, new CutoffRequest(CUTOFF, LocalDate.of(2027, 9, 1), null));
        service.saveCutoff(principal, next, dropoffFrom(LocalDate.of(2027, 11, 1), LocalTime.of(6, 45), null));

        assertThat(notices()).isEmpty();
    }

    private static CutoffRequest dropoffFrom(LocalDate from, LocalTime dropoff, String note) {
        return new CutoffRequest(CUTOFF, from, note, null, dropoff, null, null, null, null, null, null, null);
    }

    private List<Map<String, Object>> notices() {
        return jdbc.queryForList(
                "SELECT user_id, title, body, child_id FROM notifications WHERE type = 'CUTOFF_CHANGED' ORDER BY id");
    }

    private long user(String username) {
        return insertId("INSERT INTO user_accounts (keycloak_user_id, username, full_name) VALUES ('kc-" + username
                + "', '" + username + "', '" + username + "') RETURNING id");
    }

    private long child(String name, long classroom, String leftOn) {
        long child = insertId("INSERT INTO children (code, full_name, date_of_birth, gender, status, enrolled_on) "
                + "VALUES ('IT' || substr(md5(random()::text), 1, 12), '" + name
                + "', '2022-01-01', 'MALE', 'ACTIVE', '2026-09-01') RETURNING id");
        jdbc.update(
                "INSERT INTO enrollments (child_id, classroom_id, valid_from, valid_to)"
                        + " VALUES (?, ?, '2026-09-01', ?::date)",
                child,
                classroom,
                leftOn);
        return child;
    }

    private void link(long userId, long childId, String phone) {
        jdbc.update(
                "INSERT INTO child_guardians (user_id, child_id, position, full_name, relationship, phone, citizen_id,"
                        + " linked_at) VALUES (?, ?, 0, 'Mẹ (giả)', 'MOTHER', ?, '000000000009', now())",
                userId,
                childId,
                phone);
    }

    private long insertId(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
