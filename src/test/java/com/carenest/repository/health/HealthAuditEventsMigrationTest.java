package com.carenest.repository.health;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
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

/** V284: lịch sử đợt khám và lịch sử sửa số đo gộp thành {@code health_audit_events}. Cần Docker. */
@Testcontainers(disabledWithoutDocker = true)
class HealthAuditEventsMigrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    private JdbcTemplate jdbc;

    @Test
    @DisplayName("HLT-13: V284 chép lịch sử đợt (kể cả tự đóng) và lịch sử sửa số đo rồi xoá 2 bảng cũ")
    void movesCampaignHistoryAndMeasurementEdits() {
        FluentConfiguration config = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration");
        config.target("283").load().migrate();
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        long user = id("INSERT INTO user_accounts (keycloak_user_id, username, full_name)"
                + " VALUES ('kc-a1', 'audit.a1', 'Y tế') RETURNING id");
        long campus = id("INSERT INTO campuses (code, name) VALUES ('CS-AU', 'AU') RETURNING id");
        long year = id("INSERT INTO school_years (name, start_date, end_date)"
                + " VALUES ('AU-26', '2026-09-01', '2027-05-31') RETURNING id");
        long classroom = id(
                "INSERT INTO classrooms (campus_id, school_year_id, name) VALUES (?, ?, 'AU1') RETURNING id",
                campus,
                year);
        long child = id("INSERT INTO children (code, full_name, date_of_birth, gender, status, enrolled_on)"
                + " VALUES ('HS28201', 'Trẻ', '2022-01-01', 'FEMALE', 'ACTIVE', '2026-09-01') RETURNING id");
        long campaign = id(
                "INSERT INTO health_check_campaigns (kind, campus_id, name, start_date, end_date, examiner, note,"
                        + " created_by) VALUES ('MEASUREMENT', ?, 'Cân đo', '2026-10-01', '2026-10-10', '', '', ?)"
                        + " RETURNING id",
                campus,
                user);
        long measurement = id(
                "INSERT INTO health_measurements (child_id, campaign_id, classroom_id, date, height_cm, weight_kg,"
                        + " measured_by, published_at) VALUES (?, ?, ?, '2026-10-02', 95.0, 14.0, ?, now()) RETURNING id",
                child,
                campaign,
                classroom,
                user);
        jdbc.update(
                "INSERT INTO health_check_campaign_history (campaign_id, action, user_id, created_at)"
                        + " VALUES (?, 'CREATED', ?, '2026-09-30T08:00:00Z'), (?, 'CLOSED', NULL, '2026-10-11T00:05:00Z')",
                campaign,
                user,
                campaign);
        jdbc.update(
                "INSERT INTO health_measurement_edits (measurement_id, user_id, reason, changes, created_at)"
                        + " VALUES (?, ?, 'Nhập nhầm', '[{\"field\":\"weightKg\"}]'::jsonb, '2026-10-03T08:00:00Z')",
                measurement,
                user);

        config.target("284").load().migrate();

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT event_type, action, campaign_id, measurement_id, user_id, reason, changes::text AS changes"
                        + " FROM health_audit_events ORDER BY created_at");
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0))
                .containsEntry("event_type", "CAMPAIGN")
                .containsEntry("action", "CREATED")
                .containsEntry("campaign_id", campaign)
                .containsEntry("measurement_id", null);
        assertThat(rows.get(1))
                .containsEntry("event_type", "MEASUREMENT_EDIT")
                .containsEntry("action", "EDIT")
                .containsEntry("measurement_id", measurement)
                .containsEntry("campaign_id", null)
                .containsEntry("reason", "Nhập nhầm");
        assertThat((String) rows.get(1).get("changes")).contains("weightKg");
        assertThat(rows.get(2)).containsEntry("action", "CLOSED").containsEntry("user_id", null);
        assertThat(jdbc.queryForObject(
                        "SELECT to_regclass('health_check_campaign_history') IS NULL"
                                + " AND to_regclass('health_measurement_edits') IS NULL",
                        Boolean.class))
                .isTrue();

        // Sửa số đo phải có người, lý do, nội dung; mỗi loại trỏ đúng một đối tượng.
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO health_audit_events (event_type, measurement_id, action, user_id, changes)"
                                + " VALUES ('MEASUREMENT_EDIT', ?, 'EDIT', ?, '[]')",
                        measurement,
                        user))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO health_audit_events (event_type, campaign_id, measurement_id, action, user_id)"
                                + " VALUES ('CAMPAIGN', ?, ?, 'UPDATED', ?)",
                        campaign,
                        measurement,
                        user))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private long id(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }
}
