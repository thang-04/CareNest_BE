package com.carenest.repository.child;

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

/** V284: lịch sử khai báo sức khỏe chuyển vào {@code child_history}, phân biệt bằng cột {@code category}. Cần Docker. */
@Testcontainers(disabledWithoutDocker = true)
class ChildHistoryMergeMigrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    private JdbcTemplate jdbc;

    @Test
    @DisplayName("CHD-06: V284 chép lịch sử khai báo vào child_history (category HEALTH_DECLARATION) rồi xoá bảng cũ")
    void movesDeclarationHistoryIntoChildHistory() {
        FluentConfiguration config = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration");
        config.target("283").load().migrate();
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        long user = id("INSERT INTO user_accounts (keycloak_user_id, username, full_name)"
                + " VALUES ('kc-h1', 'history.h1', 'Người sửa') RETURNING id");
        long child = id("INSERT INTO children (code, full_name, date_of_birth, gender, status, enrolled_on)"
                + " VALUES ('HS28101', 'Trẻ', '2022-01-01', 'FEMALE', 'ACTIVE', '2026-09-01') RETURNING id");
        jdbc.update(
                "INSERT INTO child_history (child_id, action, user_id, created_at)"
                        + " VALUES (?, 'ENROLLED', ?, '2026-09-01T08:00:00Z')",
                child,
                user);
        jdbc.update(
                "INSERT INTO child_health_declaration_history (child_id, action, user_id, note, allergy_change,"
                        + " history_change, created_at) VALUES (?, 'UPDATED', ?, 'Phụ huynh bổ sung',"
                        + " '{\"from\":{\"state\":\"NONE_REPORTED\"},\"to\":{\"state\":\"REPORTED\"}}'::jsonb, NULL,"
                        + " '2026-09-02T08:00:00Z')",
                child,
                user);

        config.target("284").load().migrate();

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT category, action, note, changes->'allergy'->'to'->>'state' AS allergy_to,"
                        + " (changes->'history') IS NOT NULL AS has_history FROM child_history WHERE child_id = ? ORDER BY created_at",
                child);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("category", "PROFILE").containsEntry("action", "ENROLLED");
        assertThat(rows.get(1))
                .containsEntry("category", "HEALTH_DECLARATION")
                .containsEntry("action", "UPDATED")
                .containsEntry("note", "Phụ huynh bổ sung")
                .containsEntry("allergy_to", "REPORTED")
                .containsEntry("has_history", false);
        assertThat(jdbc.queryForObject("SELECT to_regclass('child_health_declaration_history') IS NULL", Boolean.class))
                .isTrue();

        // Mỗi loại chỉ nhận đúng tập hành động của mình.
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO child_history (child_id, category, action, user_id) VALUES (?, 'PROFILE', 'DECLARED', ?)",
                        child,
                        user))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO child_history (child_id, category, action, user_id)"
                                + " VALUES (?, 'HEALTH_DECLARATION', 'WITHDRAWN', ?)",
                        child,
                        user))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private long id(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }
}
