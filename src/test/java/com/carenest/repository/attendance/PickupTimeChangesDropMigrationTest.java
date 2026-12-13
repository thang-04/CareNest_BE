package com.carenest.repository.attendance;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** V286: bỏ sửa giờ trả trẻ (10/12/2026) nên bỏ bảng lịch sử sửa giờ; giờ trả đã lưu giữ nguyên. Cần Docker. */
@Testcontainers(disabledWithoutDocker = true)
class PickupTimeChangesDropMigrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @Test
    @DisplayName("PCK-04: V286 xoá pickup_time_changes, pickup_records giữ nguyên")
    void dropsPickupTimeChanges() {
        FluentConfiguration config = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration");
        config.target("285").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(
                new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        assertThat(jdbc.queryForObject("SELECT to_regclass('pickup_time_changes') IS NOT NULL", Boolean.class))
                .isTrue();

        config.target("286").load().migrate();

        assertThat(jdbc.queryForObject("SELECT to_regclass('pickup_time_changes') IS NULL", Boolean.class))
                .isTrue();
        assertThat(jdbc.queryForObject("SELECT to_regclass('pickup_records') IS NOT NULL", Boolean.class))
                .isTrue();
    }
}
