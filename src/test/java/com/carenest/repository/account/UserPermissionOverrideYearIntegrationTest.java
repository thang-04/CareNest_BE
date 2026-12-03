package com.carenest.repository.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.carenest.entity.account.UserPermissionOverride;
import com.carenest.service.account.impl.PermissionYearExpiry;
import com.carenest.utils.enums.PermissionEffect;
import com.carenest.utils.enums.PermissionScope;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** AUTH-30: việc giao riêng chỉ có hiệu lực trong năm đang hoạt động; năm đóng thì ghi lịch sử rồi xoá. Cần Docker. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class UserPermissionOverrideYearIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 29);

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserPermissionOverrideRepository overrides;

    @Autowired
    private PermissionYearExpiry expiry;

    private Long userId;
    private Long closedYear;
    private Long activeYear;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM audit_events WHERE entity_type = 'PERMISSION'");
        jdbc.update("DELETE FROM permission_grants WHERE user_id IS NOT NULL");
        jdbc.update("DELETE FROM school_years");
        userId = insert("INSERT INTO user_accounts (keycloak_user_id, username, full_name) " + "VALUES ('yr-"
                + System.nanoTime() + "', 'yr-" + System.nanoTime() + "', 'Test') RETURNING id");
        closedYear = insert("INSERT INTO school_years (name, start_date, end_date, status, closed_at, closed_by) "
                + "VALUES ('T-25', '2025-09-01', '2026-05-31', 'CLOSED', now(), " + userId + ") RETURNING id");
        activeYear = insert("INSERT INTO school_years (name, start_date, end_date, status) "
                + "VALUES ('T-26', '2026-09-01', '2027-05-31', 'ACTIVE') RETURNING id");
    }

    @Test
    @DisplayName("AUTH-30: chỉ tính dòng giao riêng của năm đang hoạt động")
    void onlyActiveYearRowsAreEffective() {
        overrides.save(row("MENU_MANAGE", closedYear));
        overrides.save(row("STOCK_MANAGE", activeYear));

        List<UserPermissionOverride> effective = overrides.findEffectiveByUserId(userId, TODAY);

        assertThat(effective)
                .extracting(UserPermissionOverride::getPermissionCode)
                .containsExactly("STOCK_MANAGE");
        assertThat(overrides.findByUserId(userId)).hasSize(2);
    }

    @Test
    @DisplayName(
            "AUTH-30: năm đóng ⇒ ghi lịch sử hết hạn với người đóng năm rồi xoá dòng, dòng năm hoạt động giữ nguyên")
    void expiryWritesHistoryAndDeletesClosedYearRows() {
        overrides.save(row("MENU_MANAGE", closedYear));
        overrides.save(row("STOCK_MANAGE", activeYear));

        expiry.expireClosedYears();

        assertThat(overrides.findByUserId(userId))
                .extracting(UserPermissionOverride::getPermissionCode)
                .containsExactly("STOCK_MANAGE");
        Integer logs = jdbc.queryForObject(
                "SELECT count(*) FROM audit_events WHERE entity_type = 'PERMISSION' AND entity_id = ? "
                        + "AND action = 'MENU_MANAGE' AND changes ->> 'beforeState' = 'GRANT' "
                        + "AND changes ->> 'afterState' = 'INHERIT' AND actor_id = ? "
                        + "AND reason = 'Hết hạn cùng năm học T-25'",
                Integer.class,
                userId,
                userId);
        assertThat(logs).isEqualTo(1);
    }

    @Test
    @DisplayName("AUTH-30: dòng của năm đã đóng không vướng unique khi HT giao lại cùng mã quyền cho năm mới")
    void expiringForUserFreesUniqueSlot() {
        overrides.save(row("MENU_MANAGE", closedYear));

        assertThat(expiry.expireForUser(userId)).isEqualTo(1);
        overrides.save(row("MENU_MANAGE", activeYear));

        assertThat(overrides.findEffectiveByUserId(userId, TODAY)).hasSize(1);
    }

    @Test
    @DisplayName("AUTH-30: việc giữ cho năm sắp tới chỉ có hiệu lực từ ngày chuẩn bị")
    void plannedYearRowsAreEffectiveFromPrepDate() {
        Long nextYear = insert("INSERT INTO school_years (name, start_date, end_date, status, prep_date) "
                + "VALUES ('T-27', '2027-09-01', '2028-05-31', 'PLANNED', '2027-08-01') RETURNING id");
        overrides.save(row("MENU_MANAGE", nextYear));

        assertThat(overrides.findEffectiveByUserId(userId, LocalDate.of(2027, 7, 31)))
                .isEmpty();
        assertThat(overrides.findEffectiveByUserId(userId, LocalDate.of(2027, 8, 1)))
                .extracting(UserPermissionOverride::getPermissionCode)
                .containsExactly("MENU_MANAGE");
    }

    @Test
    @DisplayName("AUTH-30: ngày chuẩn bị bỏ trống ⇒ tính từ 1 tháng trước ngày bắt đầu năm")
    void plannedYearWithoutPrepDateFallsBackToOneMonthBeforeStart() {
        Long nextYear = insert("INSERT INTO school_years (name, start_date, end_date, status) "
                + "VALUES ('T-27', '2027-09-01', '2028-05-31', 'PLANNED') RETURNING id");
        overrides.save(row("STOCK_MANAGE", nextYear));

        assertThat(overrides.findEffectiveByUserId(userId, LocalDate.of(2027, 7, 31)))
                .isEmpty();
        assertThat(overrides.findEffectiveByUserId(userId, LocalDate.of(2027, 8, 1)))
                .hasSize(1);
    }

    private UserPermissionOverride row(String code, Long yearId) {
        UserPermissionOverride override = UserPermissionOverride.create(
                userId, code, PermissionEffect.GRANT, PermissionScope.SCHOOL, "x", userIdForGrantor());
        override.assignSchoolYear(yearId);
        return override;
    }

    // granted_by phải khác user_id (CHECK ck_permission_grants_user_row)
    private Long userIdForGrantor() {
        return insert("INSERT INTO user_accounts (keycloak_user_id, username, full_name) " + "VALUES ('gr-"
                + System.nanoTime() + "', 'gr-" + System.nanoTime() + "', 'Grantor') RETURNING id");
    }

    private Long insert(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
