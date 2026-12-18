package com.carenest.repository.organization;

import static org.assertj.core.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Bộ dữ liệu dev (db/dev, sinh bởi scripts/dev/gen-dev-dataset.mjs): nạp sạch, nhất quán, chạy lại không đổi, phủ mọi bảng. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DevSeedIntegrationTest {
    private static final String SCHEMA = "dev_dataset";
    // Mỗi file một truy vấn trả (tên kiểm, số vi phạm); tách file vì mỗi phần có CTE riêng
    private static final List<String> INVARIANT_FILES =
            List.of("invariants.sql", "kitchen-invariants.sql", "year-invariants.sql");

    // Bảng không seed có chủ đích: cần file media/S3 (ảnh bữa, chữ ký, đính kèm, phiếu kiểm thực ký), token/OTP phát
    // sinh lúc chạy, hoặc nghiệp vụ đã bỏ (phiếu theo dõi sau khám, HLT-16)
    private static final Set<String> EMPTY_BY_DESIGN = Set.of(
            "flyway_schema_history",
            "auth_tokens",
            "device_tokens",
            // Không tạo tệp S3 hoặc lịch sử giao tới thiết bị khi chưa có token thật.
            "announcement_attachments",
            "notification_push_deliveries",
            // Hàng chờ email: seed có dòng thì worker gửi thư tới địa chỉ giả
            "notification_email_deliveries",
            // EduDomainBootstrap fills this table at application startup, outside Flyway.
            "edu_plan_defaults",
            // Only changes or deletions of existing review events populate the archive.
            "edu_plan_event_archive",
            // EduRagSeedLoader nạp kho RAG từ classpath lúc khởi động, ngoài Flyway.
            "edu_rag_chunks",
            "meal_photos",
            "inspection_sheets",
            "health_follow_ups",
            "health_follow_up_events",
            "health_follow_up_images",
            "edu_resource_attachments",
            // Không seed kế hoạch giáo dục (năm học, tổ, hồ sơ lớp, đánh giá theo chủ đề): Tiền chốt
            // 08/12/2026 xóa để test lại theo nghiệp vụ chuẩn (R__dev_04_education.sql)
            "daily_activity_results",
            "edu_breaks",
            "edu_content_theme_ticks",
            "edu_day_plans",
            "edu_goal_contents",
            "edu_branches",
            "edu_plan_documents",
            "edu_plan_events",
            "edu_plan_expected_results",
            "edu_plan_goals",
            "edu_plan_sub_domains",
            "edu_resource_item_tags",
            "edu_team_plans",
            "edu_team_review_items",
            "edu_theme_plans",
            "edu_themes",
            "edu_week_plans",
            "edu_year_plans",
            "evaluation_unlocks",
            "theme_evaluations",
            // Hiệu ứng của đơn nghỉ ghi lúc chạy khi đơn áp vào điểm danh (V201); đơn seed không có dòng nên hủy theo
            // cách cũ (revertLegacy)
            "leave_attendance_effects",
            // Bản đánh giá đã thay chỉ ghi khi GV xác nhận lại (V210)
            "evaluation_revisions");

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @Autowired
    JdbcTemplate jdbc;

    @BeforeAll
    void loadDataset() {
        flyway().migrate();
    }

    @Test
    @DisplayName(
            "Bộ dữ liệu dev nhất quán: phân công, người nhận tài khoản, điểm danh–đơn nghỉ–đón trẻ, đánh giá, sức khỏe")
    void datasetSatisfiesInvariants() throws IOException {
        Map<String, Long> violations = new LinkedHashMap<>();
        for (String file : INVARIANT_FILES) {
            String sql = new ClassPathResource("dev-seed/" + file).getContentAsString(StandardCharsets.UTF_8);
            jdbc.execute((ConnectionCallback<Void>) connection -> {
                try (Statement st = connection.createStatement()) {
                    st.execute("set search_path to " + SCHEMA);
                    try (ResultSet rs = st.executeQuery(sql)) {
                        while (rs.next()) {
                            violations.put(file + ":" + rs.getString(1), rs.getLong(2));
                        }
                    }
                    st.execute("set search_path to public");
                }
                return null;
            });
        }

        assertThat(violations).isNotEmpty();
        assertThat(violations)
                .allSatisfy((check, count) -> assertThat(count).as(check).isZero());
    }

    @Test
    @DisplayName("Mọi bảng nghiệp vụ có dữ liệu (trừ bảng media/token/chưa tới kỳ), vào màn nào cũng có dữ liệu")
    void datasetFillsEveryBusinessTable() {
        List<String> empty = tables().stream()
                .filter(t -> !EMPTY_BY_DESIGN.contains(t))
                .filter(t -> count(t) == 0)
                .toList();

        assertThat(empty).isEmpty();
        assertThat(count("edu_plan_event_archive")).isZero();
        assertThat(count("announcement_attachments")).isZero();
        assertThat(count("notification_push_deliveries")).isZero();
        assertThat(count("notification_email_deliveries")).isZero();
        assertThat(jdbc.queryForList("SELECT key FROM public.edu_plan_defaults", String.class))
                .contains("config_reset", "day_template");
        assertThat(count("user_accounts")).isGreaterThan(200);
        assertThat(count("children")).isGreaterThan(200);
    }

    @Test
    @DisplayName("Nhóm nhà trẻ ag-0, ag-1 có định lượng món và cấu hình dinh dưỡng như ag-2 (dựng lại DB không mất)")
    void nurseryAgeGroupsHaveRecipesAndConfigs() {
        for (String code : List.of("ag-0", "ag-1")) {
            Long recipes = jdbc.queryForObject(
                    "select count(*) from " + SCHEMA + ".dish_ingredients d join " + SCHEMA
                            + ".age_groups g on g.id = d.age_group_id where g.code = ?",
                    Long.class,
                    code);
            Long configs = jdbc.queryForObject(
                    "select count(*) from " + SCHEMA + ".age_group_meal_configs c join " + SCHEMA
                            + ".age_groups g on g.id = c.age_group_id where g.code = ?",
                    Long.class,
                    code);
            assertThat(recipes).as(code + " định lượng").isPositive();
            assertThat(configs).as(code + " cấu hình").isPositive();
        }
    }

    @Test
    @DisplayName("Chạy lại seed (đổi checksum) không nhân đôi dữ liệu")
    void rerunKeepsRowCounts() {
        Map<String, Long> before = rowCounts();
        jdbc.update("update " + SCHEMA + ".flyway_schema_history set checksum = 0 where script like 'R__dev_%'");
        flyway().migrate();

        Map<String, Long> after = rowCounts();
        after.remove("flyway_schema_history");
        before.remove("flyway_schema_history");
        assertThat(after).isEqualTo(before);
    }

    @Test
    @DisplayName("Seed chuẩn hóa các phiên bản định mức đang áp dụng trên dev")
    void rerunBackfillsLegacyActiveNormVersions() throws IOException {
        String sql = new ClassPathResource("db/dev/R__dev_02_catalog.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (Statement st = connection.createStatement()) {
                st.execute("set local search_path to " + SCHEMA);
                st.execute("update age_group_meal_configs c set effective_from = date '2026-11-24', "
                        + "daily_kcal_min = case when g.code = 'ag-2' then 980 else 1290 end, "
                        + "daily_kcal_max = case when g.code = 'ag-2' then 980 else 1290 end, "
                        + "kcal_min = case when g.code = 'ag-2' then 588 else 645 end, "
                        + "kcal_max = case when g.code = 'ag-2' then 686 else 709.5 end, "
                        + "applied_protein_pct = null, applied_lipid_pct = null, applied_glucid_pct = null, "
                        + "service_fee = 0, budget_tolerance_pct = 5, updated_at = c.created_at "
                        + "from age_groups g where g.id = c.age_group_id "
                        + "and g.code in ('ag-2', 'ag-4', 'ag-5') and c.effective_from = date '2026-08-24'");
                st.execute("update age_group_meal_configs c set effective_from = date '2026-11-24', "
                        + "daily_kcal_min = 700, daily_kcal_max = 700, kcal_min = 350, kcal_max = 385, "
                        + "lipid_pct_min = 30, lipid_pct_max = 40, glucid_pct_min = 47, glucid_pct_max = 50, "
                        + "applied_protein_pct = 14, applied_lipid_pct = 36, applied_glucid_pct = 50, "
                        + "service_fee = 0, budget_tolerance_pct = 5, updated_at = c.created_at "
                        + "from age_groups g where g.id = c.age_group_id "
                        + "and g.code = 'ag-3' and c.effective_from = date '2026-08-24'");
                st.execute(sql);
                try (ResultSet rs = st.executeQuery("select count(*) from age_group_meal_configs c "
                        + "join age_groups g on g.id = c.age_group_id "
                        + "where c.effective_from = date '2026-11-24' and g.code in ('ag-2', 'ag-3', 'ag-4', 'ag-5') "
                        + "and (c.applied_protein_pct <> case when g.code = 'ag-2' then 15 else 14 end "
                        + "or c.applied_lipid_pct <> case when g.code = 'ag-2' then 35 else 26 end "
                        + "or c.applied_glucid_pct <> case when g.code = 'ag-2' then 50 else 60 end "
                        + "or c.applied_protein_pct is null or c.applied_lipid_pct is null "
                        + "or c.applied_glucid_pct is null or c.service_fee <> 5000 "
                        + "or c.budget_tolerance_pct <> 10 "
                        + "or c.daily_kcal_min <> case when g.code = 'ag-2' then 1000 else 1230 end "
                        + "or c.daily_kcal_max <> case when g.code = 'ag-2' then 1100 else 1320 end)")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getLong(1)).isZero();
                }
            } finally {
                connection.rollback();
                connection.setAutoCommit(autoCommit);
            }
            return null;
        });
    }

    @Test
    @DisplayName("Seed không cấp sẵn việc cho PHT; chạy lại gỡ dòng seed cũ ghi tên HT, giữ việc HT giao thật")
    void rerunRemovesSeededViceGrants() throws IOException {
        String vp = "(select id from user_accounts where keycloak_user_id = '00000000-0000-4000-a000-000000000003')";
        String principal =
                "(select id from user_accounts where keycloak_user_id = '00000000-0000-4000-a000-000000000002')";
        String seedReason = "Phó hiệu trưởng phụ trách dinh dưỡng quản lý danh mục bán trú toàn trường";
        String sql = new ClassPathResource("db/dev/R__dev_01_people_structure.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (Statement st = connection.createStatement()) {
                st.execute("set local search_path to " + SCHEMA);
                try (ResultSet rs = st.executeQuery("select count(*) from permission_grants where user_id = " + vp)) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getLong(1)).as("PHT mặc định chưa được giao").isZero();
                }
                // Dev đang có dòng seed cũ (kèm lịch sử) và một việc HT giao thật trên màn Phân công PHT
                st.execute(
                        "insert into permission_grants (user_id, permission_code, effect, scope, reason, granted_by) "
                                + "values (" + vp + ", 'NUTRITION_MANAGE', 'GRANT', 'CAMPUS', '" + seedReason + "', "
                                + principal + "), (" + vp
                                + ", 'MENU_MANAGE', 'GRANT', 'CAMPUS', 'HT giao lập thực đơn', "
                                + principal + ")");
                st.execute("insert into audit_events (entity_type, entity_id, action, reason, changes, actor_id, at) "
                        + "values ('PERMISSION', " + vp + ", 'NUTRITION_MANAGE', '" + seedReason + "', '{}'::jsonb, "
                        + principal + ", now())");
                st.execute(sql);
                try (ResultSet rs = st.executeQuery(
                        "select string_agg(permission_code, ',') from permission_grants where user_id = " + vp)) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).isEqualTo("MENU_MANAGE");
                }
                try (ResultSet rs =
                        st.executeQuery("select count(*) from audit_events where entity_type = 'PERMISSION' "
                                + "and entity_id = " + vp + " and action = 'NUTRITION_MANAGE'")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getLong(1)).isZero();
                }
            } finally {
                connection.rollback();
                connection.setAutoCommit(autoCommit);
            }
            return null;
        });
    }

    @Test
    @DisplayName("Seed bỏ hai nhóm tuổi thử nghiệm OA và LN khi không còn dữ liệu nghiệp vụ liên quan")
    void rerunRemovesUnusedLegacyAgeGroups() throws IOException {
        String sql = new ClassPathResource("db/dev/R__dev_02_catalog.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try (Statement st = connection.createStatement()) {
                st.execute("set local search_path to " + SCHEMA);
                st.execute(
                        "insert into age_groups (code, name, short_name, sort_order, age_from_months, age_to_months) "
                                + "values ('legacy-oa', 'OA', 'OA', 90, 1, 3), ('legacy-ln', 'LN', 'LN', 91, 3, 24)");
                st.execute("insert into age_group_meal_configs (age_group_id, effective_from, meal_price) "
                        + "select id, date '2026-11-24', case when name = 'OA' then 220000 else 32000 end "
                        + "from age_groups where code in ('legacy-oa', 'legacy-ln')");
                long classId;
                long originalAgeGroupId;
                try (ResultSet rs = st.executeQuery("select id, age_group_id from classrooms "
                        + "where age_group_id is not null order by id limit 1")) {
                    assertThat(rs.next()).isTrue();
                    classId = rs.getLong(1);
                    originalAgeGroupId = rs.getLong(2);
                }
                st.execute("update classrooms set age_group_id = "
                        + "(select id from age_groups where code = 'legacy-oa') where id = " + classId);
                st.execute(sql);
                try (ResultSet rs = st.executeQuery(
                        "select count(*) from age_groups " + "where code in ('legacy-oa', 'legacy-ln')")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getLong(1)).isEqualTo(2);
                }
                st.execute("update classrooms set age_group_id = " + originalAgeGroupId + " where id = " + classId);
                st.execute(sql);
                try (ResultSet rs = st.executeQuery(
                        "select count(*) from age_groups " + "where code in ('legacy-oa', 'legacy-ln')")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getLong(1)).isZero();
                }
            } finally {
                connection.rollback();
                connection.setAutoCommit(autoCommit);
            }
            return null;
        });
    }

    @Test
    @DisplayName("Không còn tài khoản/dữ liệu demo cũ: tên đăng nhập là SĐT, không tên chứa Demo")
    void datasetHasNoDemoIdentities() {
        assertThat(jdbc.queryForObject(
                        "select count(*) from " + SCHEMA
                                + ".user_accounts where username !~ '^0[0-9]{9}$' and username not in ('admin', 'principal', 'viceprincipal', 'teacher1', 'teacher2', 'parent1', 'parent2', 'kitchen')"
                                + " or full_name ilike '%demo%'",
                        Long.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from " + SCHEMA + ".children where full_name ilike '%demo%'", Long.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "select count(*) from " + SCHEMA + ".campuses where name ilike '%demo%'", Long.class))
                .isZero();
    }

    @Test
    @DisplayName("CHD-11: dữ liệu dev có đủ trường hợp tiếp nhận năm sau")
    void datasetCoversNextYearIntakeCases() {
        String s = SCHEMA + ".";
        assertThat(jdbc.queryForObject(
                        "select count(distinct a.campus_id) from " + s
                                + "planned_admissions a where a.status = 'PLACED'",
                        Long.class))
                .as("đăng ký đã có lớp ở từng điểm trường")
                .isEqualTo(jdbc.queryForObject("select count(*) from " + s + "campuses", Long.class));
        assertThat(jdbc.queryForObject(
                        "select count(*) from " + s + "planned_admissions a join " + s
                                + "children ch on ch.id = a.child_id where a.status = 'PENDING' and not ch.meal_registered",
                        Long.class))
                .as("đăng ký chưa có lớp, trẻ không báo ăn")
                .isPositive();
        assertThat(jdbc.queryForObject(
                        "select count(*) from " + s + "planned_admissions a join " + s
                                + "children ch on ch.id = a.child_id where a.status = 'CANCELLED' and ch.status = 'LEFT'",
                        Long.class))
                .as("đăng ký đã hủy, trẻ thôi học")
                .isPositive();
        assertThat(jdbc.queryForObject(
                        "select count(*) from " + s + "planned_admissions a join " + s
                                + "school_years y on y.id = a.school_year_id where a.start_date > y.start_date",
                        Long.class))
                .as("đăng ký bắt đầu muộn hơn đầu năm")
                .isPositive();
        assertThat(jdbc.queryForObject(
                        "select count(distinct a.child_id) from " + s + "planned_admissions a"
                                + " join " + s + "child_guardians g on g.child_id = a.child_id and g.account_recipient"
                                + " join " + s
                                + "child_guardians o on o.user_id = g.user_id and o.account_recipient and o.child_id <> a.child_id"
                                + " join " + s + "children oc on oc.id = o.child_id and oc.status = 'ACTIVE'"
                                + " join " + s + "enrollments e on e.child_id = oc.id and e.valid_to is null"
                                + " where a.status in ('PENDING', 'PLACED') and g.user_id is not null",
                        Long.class))
                .as("trẻ năm sau dùng chung tài khoản với trẻ đang học")
                .isPositive();
        assertThat(jdbc.queryForObject(
                        "select count(*) from " + s
                                + "planned_admissions a where a.status in ('PENDING', 'PLACED') and ("
                                + "not exists (select 1 from " + s
                                + "children p where p.id = a.child_id and p.premature is not null)"
                                + " or not exists (select 1 from " + s
                                + "children d where d.id = a.child_id and d.allergies_state is not null)"
                                + " or (select count(*) from " + s
                                + "child_guardians g where g.child_id = a.child_id and g.account_recipient) <> 1)",
                        Long.class))
                .as("đăng ký đang mở thiếu hồ sơ, khai báo hoặc người nhận tài khoản")
                .isZero();
    }

    @Test
    @DisplayName("CHD-08: mọi hồ sơ trẻ trong dữ liệu dev đều có tuần thai khi sinh")
    void everyProfileHasGestationWeeks() {
        assertThat(jdbc.queryForObject(
                        "select count(*) from " + SCHEMA
                                + ".children where premature is not null and gestation_weeks is null",
                        Long.class))
                .isZero();
    }

    @Test
    @DisplayName("Mục 2: mọi trẻ đã có lớp trong dữ liệu dev đều có ngày bắt đầu đi học")
    void everyEnrolledChildHasStartDate() {
        assertThat(jdbc.queryForObject(
                        "select count(*) from " + SCHEMA + ".children c where c.start_date is null"
                                + " and exists (select 1 from " + SCHEMA + ".enrollments e where e.child_id = c.id)",
                        Long.class))
                .isZero();
    }

    private Map<String, Long> rowCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        tables().forEach(t -> counts.put(t, count(t)));
        return counts;
    }

    private List<String> tables() {
        return jdbc.queryForList(
                "select table_name from information_schema.tables where table_schema = ? and table_type = 'BASE TABLE'"
                        + " order by table_name",
                String.class,
                SCHEMA);
    }

    private long count(String table) {
        return jdbc.queryForObject("select count(*) from " + SCHEMA + "." + table, Long.class);
    }

    private Flyway flyway() {
        return Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .schemas(SCHEMA)
                .locations("classpath:db/migration", "classpath:db/dev")
                .load();
    }
}
