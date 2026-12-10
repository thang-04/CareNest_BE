package com.carenest.repository.meals;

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
class FreshForecastChildTablesMigrationTest {
    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    private JdbcTemplate jdbc;

    @Test
    @DisplayName("V238: bỏ dòng sĩ số/hàng khô trỏ tới nhóm tuổi hoặc thực phẩm đã xóa, trùng hoặc số lượng 0")
    void skipsOrphanDuplicateAndEmptyItems() {
        var config = Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("classpath:db/migration");
        config.target("237").load().migrate();
        jdbc = new JdbcTemplate(
                new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        long campus = id("INSERT INTO campuses (code,name) VALUES ('FF','Demo') RETURNING id");
        long group = id("SELECT min(id) FROM age_groups");
        long deletedGroup = id("SELECT max(id) + 1000 FROM age_groups");
        long food = id("INSERT INTO foods (code, name, food_group, unit, purchase_unit, purchase_unit_size,"
                + " unit_price, kcal, protein, lipid, glucid, nutrient_source, storage, origin)"
                + " VALUES ('FF01', 'Đường', 'OTHER', 'g', 'kg', 1000, 20000, 387, 0, 0, 99.8, 'TEST', 'DRY', 'PLANT')"
                + " RETURNING id");
        long deletedFood = food + 1000;
        long forecast = id(
                "INSERT INTO fresh_forecasts (campus_id,period_from,period_to,counts,dry_order)"
                        + " VALUES (?,'2026-12-07','2026-12-11',?::jsonb,?::jsonb) RETURNING id",
                campus,
                "[{\"ageGroupId\":%d,\"enrolledCount\":9,\"expectedCount\":8},".formatted(deletedGroup)
                        + "{\"ageGroupId\":%d,\"enrolledCount\":20,\"expectedCount\":18},".formatted(group)
                        + "{\"ageGroupId\":%d,\"enrolledCount\":1,\"expectedCount\":1}]".formatted(group),
                "[{\"foodId\":%d,\"quantity\":3},".formatted(deletedFood)
                        + "{\"foodId\":%d,\"quantity\":0},".formatted(food)
                        + "{\"foodId\":%d,\"quantity\":2.5}]".formatted(food));

        config.target("238").load().migrate();

        assertThat(jdbc.queryForList(
                        "SELECT sort_order || ':' || age_group_id || ':' || enrolled_count || ':' || expected_count"
                                + " FROM fresh_forecast_counts WHERE forecast_id = ? ORDER BY sort_order",
                        String.class,
                        forecast))
                .containsExactly("0:" + group + ":20:18");
        assertThat(jdbc.queryForList(
                        "SELECT sort_order || ':' || food_id || ':' || quantity"
                                + " FROM fresh_forecast_dry_orders WHERE forecast_id = ? ORDER BY sort_order",
                        String.class,
                        forecast))
                .containsExactly("0:" + food + ":2.50");
    }

    private long id(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }
}
