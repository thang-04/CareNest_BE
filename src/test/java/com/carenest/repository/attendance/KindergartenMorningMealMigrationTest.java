package com.carenest.repository.attendance;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
class KindergartenMorningMealMigrationTest {
    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    private JdbcTemplate jdbc;

    @Test
    @DisplayName("V217: bỏ phụ sáng của lớp mẫu giáo ở ngày chưa xác nhận; nhà trẻ và ngày đã xác nhận giữ nguyên")
    void removesMorningMealOnlyFromUnconfirmedKindergartenDays() {
        var config = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration");
        config.target("216").load().migrate();
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        long campus = id("INSERT INTO campuses (code,name) VALUES ('MEAL','Demo') RETURNING id");
        long year = id("INSERT INTO school_years (name,start_date,end_date,status) VALUES"
                + " ('2026-2027','2026-09-01','2027-05-31','ACTIVE') RETURNING id");
        long teacher = id("INSERT INTO user_accounts (keycloak_user_id,username,full_name)"
                + " VALUES ('meal-demo','meal-demo','Demo') RETURNING id");
        long kindergarten = classroom(campus, year, "ag-3", "Mầm");
        long nursery = classroom(campus, year, "ag-2", "Nhà trẻ");
        long open = record(kindergarten, campus, teacher, "2026-10-28", "A");
        long confirmed = record(kindergarten, campus, teacher, "2026-10-29", "B");
        long young = record(nursery, campus, teacher, "2026-10-28", "C");
        long openBook = book(campus, year, "2026-10-28", "PENDING_CONFIRMATION");
        long confirmedBook = book(campus, year, "2026-10-29", "CONFIRMED");
        line(openBook, kindergarten);
        line(openBook, nursery);
        line(confirmedBook, kindergarten);

        config.target("217").load().migrate();

        assertThat(meals(open)).isEqualTo("LUNCH,AFTERNOON");
        assertThat(meals(confirmed)).isEqualTo("MORNING,LUNCH,AFTERNOON");
        assertThat(meals(young)).isEqualTo("MORNING,LUNCH,AFTERNOON");
        assertThat(jdbc.queryForList("SELECT meal_count_id || ':' || classroom_id FROM meal_count_lines", String.class))
                .containsExactlyInAnyOrder(openBook + ":" + nursery, confirmedBook + ":" + kindergarten);
    }

    private long classroom(long campus, long year, String code, String name) {
        long group = id("SELECT id FROM age_groups WHERE code = ?", code);
        jdbc.update(
                "INSERT INTO school_year_age_group_members (school_year_id, age_group_id, name, short_name,"
                        + " age_from_months, age_to_months, meal_sessions, max_class_size, nutrition_note)"
                        + " SELECT ?, id, name, short_name, age_from_months, age_to_months, meal_sessions,"
                        + " max_class_size, nutrition_note FROM age_groups WHERE id = ? ON CONFLICT DO NOTHING",
                year,
                group);
        return id(
                "INSERT INTO classrooms (campus_id,school_year_id,name,age_group_id) VALUES (?,?,?,?) RETURNING id",
                campus,
                year,
                name,
                group);
    }

    private long record(long classroom, long campus, long teacher, String date, String suffix) {
        long child = id(
                "INSERT INTO children (code,full_name,date_of_birth,gender,status,enrolled_on)"
                        + " VALUES (?,'Demo','2023-01-01','MALE','ACTIVE','2026-09-01') RETURNING id",
                "V217" + suffix);
        return id(
                "INSERT INTO attendance_records"
                        + " (child_id,classroom_id,campus_id,date,status,meals,recorded_by,recorded_at)"
                        + " VALUES (?,?,?,?::date,'PRESENT','MORNING,LUNCH,AFTERNOON',?,now()) RETURNING id",
                child,
                classroom,
                campus,
                date,
                teacher);
    }

    private long book(long campus, long year, String date, String status) {
        return id(
                "INSERT INTO meal_counts (campus_id,school_year_id,date,session,status,aggregated_at)"
                        + " VALUES (?,?,?::date,'MORNING',?,now()) RETURNING id",
                campus,
                year,
                date,
                status);
    }

    private void line(long book, long classroom) {
        jdbc.update(
                "INSERT INTO meal_count_lines"
                        + " (meal_count_id,classroom_id,pending,present,absent,missing,normal,substitute)"
                        + " VALUES (?,?,false,1,0,0,1,0)",
                book,
                classroom);
    }

    private String meals(long record) {
        return jdbc.queryForObject("SELECT meals FROM attendance_records WHERE id = ?", String.class, record);
    }

    private long id(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }
}
