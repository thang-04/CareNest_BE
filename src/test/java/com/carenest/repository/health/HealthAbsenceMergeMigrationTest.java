package com.carenest.repository.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** V286: trẻ vắng khám/cân đo thành dòng {@code health_measurements} có {@code absent = true}. Cần Docker. */
@Testcontainers(disabledWithoutDocker = true)
class HealthAbsenceMergeMigrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    private JdbcTemplate jdbc;

    @Test
    @DisplayName("HLT-13: V286 chép trẻ vắng thành dòng absent, không số đo, ngày = ngày đóng đợt, người = người đóng")
    void movesAbsencesIntoMeasurements() {
        FluentConfiguration config = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration");
        config.target("285").load().migrate();
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        long user = id("INSERT INTO user_accounts (keycloak_user_id, username, full_name)"
                + " VALUES ('kc-v1', 'absent.v1', 'Y tế') RETURNING id");
        long campus = id("INSERT INTO campuses (code, name) VALUES ('CS-AB', 'AB') RETURNING id");
        long year = id("INSERT INTO school_years (name, start_date, end_date)"
                + " VALUES ('AB-26', '2026-09-01', '2027-05-31') RETURNING id");
        long classroom = id(
                "INSERT INTO classrooms (campus_id, school_year_id, name) VALUES (?, ?, 'AB1') RETURNING id",
                campus,
                year);
        long measured = child("HS28301");
        long absentManual = child("HS28302");
        long absentAuto = child("HS28303");
        long manual = campaign(campus, user, "Cân đo tay", "2026-10-05T10:00:00Z", user);
        long auto = campaign(campus, user, "Cân đo tự đóng", "2026-11-10T17:05:00Z", null);
        jdbc.update(
                "INSERT INTO health_measurements (child_id, campaign_id, classroom_id, date, height_cm, weight_kg,"
                        + " measured_by, published_at) VALUES (?, ?, ?, '2026-10-02', 95.0, 14.0, ?, now())",
                measured,
                manual,
                classroom,
                user);
        jdbc.update(
                "INSERT INTO health_check_absences (campaign_id, child_id, classroom_id) VALUES (?, ?, ?), (?, ?, ?)",
                manual,
                absentManual,
                classroom,
                auto,
                absentAuto,
                classroom);

        // Một trẻ vừa có số đo vừa nằm trong danh sách vắng của cùng đợt.
        jdbc.update(
                "INSERT INTO health_check_absences (campaign_id, child_id, classroom_id) VALUES (?, ?, ?)",
                manual,
                measured,
                classroom);

        config.target("286").load().migrate();

        assertThat(jdbc.queryForObject(
                        "SELECT NOT absent AND height_cm = 95 AND weight_kg = 14 AND published_at IS NOT NULL"
                                + " FROM health_measurements WHERE child_id = ? AND campaign_id = ?",
                        Boolean.class,
                        measured,
                        manual))
                .isTrue();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_measurements WHERE NOT absent", Long.class))
                .isEqualTo(1L);
        Map<String, Object> byHand = jdbc.queryForMap(
                "SELECT date::text AS d, measured_by, height_cm, weight_kg, published_at, classroom_id"
                        + " FROM health_measurements WHERE absent AND child_id = ?",
                absentManual);
        assertThat(byHand)
                .containsEntry("d", "2026-10-05")
                .containsEntry("measured_by", user)
                .containsEntry("height_cm", null)
                .containsEntry("weight_kg", null)
                .containsEntry("published_at", null)
                .containsEntry("classroom_id", classroom);
        // Tự đóng lúc 00:05 ngày 11/11 giờ Việt Nam: ngày theo giờ Việt Nam, không có người
        assertThat(jdbc.queryForMap(
                        "SELECT date::text AS d, measured_by FROM health_measurements WHERE absent AND child_id = ?",
                        absentAuto))
                .containsEntry("d", "2026-11-11")
                .containsEntry("measured_by", null);
        assertThat(jdbc.queryForObject("SELECT to_regclass('health_check_absences') IS NULL", Boolean.class))
                .isTrue();

        // Dòng vắng không có số đo; dòng đo phải có người đo.
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE health_measurements SET weight_kg = 14 WHERE absent AND child_id = ?", absentManual))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() ->
                        jdbc.update("UPDATE health_measurements SET measured_by = NULL WHERE child_id = ?", measured))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Vắng ở đợt này nhưng có số đo cùng ngày ở đợt khác: không bị chặn.
        long other = campaign(campus, user, "Cân đo khác", null, null);
        assertThatCode(() -> jdbc.update(
                        "INSERT INTO health_measurements (child_id, campaign_id, classroom_id, date, height_cm,"
                                + " weight_kg, measured_by, published_at) VALUES (?, ?, ?, '2026-10-05', 96.0, 14.5, ?, now())",
                        absentManual,
                        other,
                        classroom,
                        user))
                .doesNotThrowAnyException();
    }

    private long campaign(long campus, long user, String name, String closedAt, Long closedBy) {
        return id(
                "INSERT INTO health_check_campaigns (kind, campus_id, name, start_date, end_date, examiner, note,"
                        + " created_by, closed_at, closed_by)"
                        + " VALUES ('MEASUREMENT', ?, ?, '2026-10-01', '2026-11-10', '', '', ?, ?::timestamptz, ?)"
                        + " RETURNING id",
                campus,
                name,
                user,
                closedAt,
                closedBy);
    }

    private long child(String code) {
        return id(
                "INSERT INTO children (code, full_name, date_of_birth, gender, status, enrolled_on)"
                        + " VALUES (?, 'Trẻ', '2022-01-01', 'FEMALE', 'ACTIVE', '2026-09-01') RETURNING id",
                code);
    }

    private long id(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }
}
