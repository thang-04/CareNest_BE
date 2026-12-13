package com.carenest.repository.child;

import static org.assertj.core.api.Assertions.assertThat;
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

/** V282: hồ sơ hành chính và khai báo sức khỏe (1–1 với trẻ) chuyển vào cột của {@code children}. Cần Docker. */
@Testcontainers(disabledWithoutDocker = true)
class ChildProfileMergeMigrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    private JdbcTemplate jdbc;

    @Test
    @DisplayName("CHD-05, CHD-06: V282 chép hồ sơ và khai báo vào children rồi xoá 2 bảng cũ")
    void movesProfileAndDeclarationIntoChildren() {
        FluentConfiguration config = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration");
        config.target("281").load().migrate();
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        long declarer = id("INSERT INTO user_accounts (keycloak_user_id, username, full_name)"
                + " VALUES ('kc-m1', 'merge.m1', 'Người khai') RETURNING id");
        long full = child("HS28001");
        long empty = child("HS28002");
        jdbc.update(
                "INSERT INTO child_profiles (child_id, id_number, premature, gestation_weeks, ethnicity, beneficiary,"
                        + " blood_type, address_province, address_ward, address_street)"
                        + " VALUES (?, '001122334455', 'YES', 34, 'Kinh', 'Không', 'O', 'Hà Nội', 'Cầu Giấy', '1 Phố A')",
                full);
        jdbc.update(
                "INSERT INTO child_health_declarations (child_id, allergies_state, diet_state, diet_text,"
                        + " other_notes_state, self_history_state, self_history_text, family_history_state,"
                        + " tb_contact_state, tb_contact_date, declared_by, declared_at)"
                        + " VALUES (?, 'REPORTED', 'REPORTED', 'Ăn chay', 'NOT_PROVIDED', 'REPORTED', 'Hen',"
                        + " 'NONE_REPORTED', 'REPORTED', '2026-08-15', ?, '2026-09-01T08:00:00Z')",
                full,
                declarer);

        config.target("282").load().migrate();

        Map<String, Object> moved = jdbc.queryForMap(
                "SELECT id_number, premature, gestation_weeks, ethnicity, payment_source, address_street,"
                        + " allergies_state, diet_text, self_history_text, tb_contact_date::text AS tb,"
                        + " health_declared_by, health_declared_at::text AS declared_at FROM children WHERE id = ?",
                full);
        assertThat(moved)
                .containsEntry("id_number", "001122334455")
                .containsEntry("premature", "YES")
                .containsEntry("gestation_weeks", 34)
                .containsEntry("ethnicity", "Kinh")
                .containsEntry("payment_source", "BHYT")
                .containsEntry("address_street", "1 Phố A")
                .containsEntry("allergies_state", "REPORTED")
                .containsEntry("diet_text", "Ăn chay")
                .containsEntry("self_history_text", "Hen")
                .containsEntry("tb", "2026-08-15")
                .containsEntry("health_declared_by", declarer);
        assertThat((String) moved.get("declared_at")).startsWith("2026-09-01");
        assertThat(jdbc.queryForMap("SELECT premature, allergies_state FROM children WHERE id = ?", empty))
                .containsEntry("premature", null)
                .containsEntry("allergies_state", null);
        assertThat(jdbc.queryForObject(
                        "SELECT to_regclass('child_profiles') IS NULL AND to_regclass('child_health_declarations') IS NULL",
                        Boolean.class))
                .isTrue();

        // Ràng buộc cũ vẫn giữ trên children: sinh non phải có tuần thai, khai "Có" phải có nội dung.
        assertThatThrownBy(() -> jdbc.update("UPDATE children SET gestation_weeks = NULL WHERE id = ?", full))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE children SET diet_text = NULL WHERE id = ?", full))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Hồ sơ phải đủ nhóm cột bắt buộc khi đã có.
        assertThatThrownBy(() -> jdbc.update("UPDATE children SET premature = 'NO' WHERE id = ?", empty))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(
                        () -> jdbc.update("UPDATE children SET allergies_state = 'NONE_REPORTED' WHERE id = ?", empty))
                .isInstanceOf(DataIntegrityViolationException.class);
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
