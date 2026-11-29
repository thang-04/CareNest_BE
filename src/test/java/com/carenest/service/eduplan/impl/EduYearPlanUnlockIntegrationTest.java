package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.carenest.dto.eduplan.YearPlanDetailResponse;
import com.carenest.dto.eduplan.YearPlanEditRequest;
import com.carenest.dto.eduplan.YearPlanRequest;
import com.carenest.dto.eduplan.YearPlanSummaryResponse;
import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.service.eduplan.EduOverdueBoardService;
import com.carenest.service.eduplan.EduYearPlanService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.EduPlanLevel;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Spec 005 FR-021, FR-021a: chỉ HT mở hạn kế hoạch năm/tổ chưa ban hành đã quá hạn; danh sách trả timeLock. */
@SpringBootTest(properties = "carenest.eduplan.plan-time-lock-enabled=true")
@Transactional
@Testcontainers(disabledWithoutDocker = true)
class EduYearPlanUnlockIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            return new EduTestClock(Instant.parse("2026-10-22T03:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
        }
    }

    @Autowired
    private EduYearPlanService service;

    @Autowired
    private EduOverdueBoardService overdueBoard;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    @Test
    void principalUnlocksOnlyUnreleasedOverduePlan() {
        long campus = id("INSERT INTO campuses (code, name) VALUES ('CS-A', 'Campus A') RETURNING id");
        // Năm học đã bắt đầu (01/09) ⇒ kế hoạch năm chưa ban hành đang quá hạn
        long year = id("INSERT INTO school_years (name, start_date, end_date, status) "
                + "VALUES ('2026-2027', '2026-09-01', '2027-05-31', 'ACTIVE') RETURNING id");
        long ageGroup = jdbc.queryForObject("SELECT id FROM age_groups WHERE code = 'ag-3'", Long.class);
        long domain = jdbc.queryForObject("SELECT id FROM edu_domains WHERE sort_order = 1", Long.class);
        CurrentUser vp = user("vp", CareNestRole.VICE_PRINCIPAL);
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, campus_id, valid_from) "
                        + "VALUES (?, 'VICE_PRINCIPAL', ?, '2026-09-01')",
                vp.userId(),
                campus);
        CurrentUser leader = user("leader", CareNestRole.TEACHER);
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, age_group_id, valid_from) "
                        + "VALUES (?, 'AGE_GROUP_TEAM_LEADER', ?, '2026-09-01')",
                leader.userId(),
                ageGroup);
        CurrentUser ht = user("ht", CareNestRole.PRINCIPAL);
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, valid_from) VALUES (?, 'PRINCIPAL', '2026-09-01')",
                ht.userId());
        jdbc.update("UPDATE edu_settings SET duration_policy = '{\"theme\":{\"minWeeks\":1,\"maxWeeks\":4},"
                + "\"branch\":{\"minWeeks\":1,\"maxWeeks\":2}}'::jsonb");
        UUID session = UUID.randomUUID();
        YearPlanDetailResponse draft = createYearPlanInConfiguredYear(
                vp, request(year, ageGroup, domain), new YearPlanEditRequest(session, 0L, UUID.randomUUID()));

        assertThat(service.getYearPlans(ht, year, null, null, Pageable.unpaged(), EduPlanLevel.SCHOOL_YEAR)
                        .items())
                .noneMatch(item -> item.id().equals(draft.id()));
        assertThat(overdue(ht, year, draft.id()).timeLock()).satisfies(lock -> {
            assertThat(lock.timeLocked()).isTrue();
            assertThat(lock.canUnlock()).isTrue();
            assertThat(lock.deadlineState()).isEqualTo(EduDeadline.OVERDUE);
        });
        assertThat(listed(vp, year, draft.id()).timeLock().canUnlock()).isFalse();
        // edu-list-paging: bảng quá hạn ghép + lọc + phân trang ở BE; số liệu danh sách trả riêng
        var board = overdueBoard.getOverdueBoard(
                ht, year, new EduOverdueBoardService.Filter("overdue", null, "ag-3", null, null, null, 0, 5));
        assertThat(board.overdueCount()).isEqualTo(1);
        assertThat(board.rows().items()).singleElement().satisfies(row -> {
            assertThat(row.path("key").asString()).isEqualTo("plan-" + draft.id());
            assertThat(row.path("kind").asString()).isEqualTo("SCHOOL_YEAR");
            assertThat(row.path("ageGroupId").asString()).isEqualTo("ag-3");
            assertThat(row.path("deadlineKind").asString()).isEqualTo("send");
        });
        assertThat(overdueBoard
                        .getOverdueBoard(
                                ht,
                                year,
                                new EduOverdueBoardService.Filter("overdue", null, null, null, "TEAM", null, 0, 5))
                        .rows()
                        .items())
                .isEmpty();
        assertThat(service.getYearPlanStats(vp, year, EduPlanLevel.SCHOOL_YEAR)).satisfies(stats -> {
            assertThat(stats.total()).isEqualTo(1);
            assertThat(stats.issued()).isZero();
            assertThat(stats.replaced()).isZero();
            assertThat(stats.ageGroupIdsWithPlan()).containsExactly(ageGroup);
        });
        assertCode(
                () -> service.unlockYearPlan(vp, draft.id(), "Lý do", LocalDate.of(2026, 10, 30)), ApiCode.FORBIDDEN);

        YearPlanDetailResponse unlocked = service.unlockYearPlan(ht, draft.id(), "Lý do", LocalDate.of(2026, 10, 30));
        assertThat(unlocked.timeLock().extendedTo()).isEqualTo(LocalDate.of(2026, 10, 30));
        assertThat(overdue(ht, year, draft.id()).timeLock().extendedTo()).isEqualTo(LocalDate.of(2026, 10, 30));
        assertThat(service.getOverdueYearPlan(ht, draft.id(), year).history()).singleElement();
        assertThat(overdueBoard
                        .getOverdueBoard(
                                ht,
                                year,
                                new EduOverdueBoardService.Filter("extended", null, null, null, null, null, 0, 5))
                        .rows()
                        .items())
                .singleElement()
                .satisfies(
                        row -> assertThat(row.path("extension").path("deadline").asString())
                                .isEqualTo("2026-10-30"));

        YearPlanDetailResponse sent = service.submitYearPlan(
                vp, draft.id(), null, new YearPlanEditRequest(session, unlocked.revision(), UUID.randomUUID()));
        service.issueYearPlan(
                ht, draft.id(), "Ban hành", new YearPlanEditRequest(null, sent.revision(), UUID.randomUUID()));
        // Hạn mở đã qua ⇒ bản đã ban hành khóa lại và không mở khóa nữa
        jdbc.update("UPDATE edu_plan_events SET deadline = '2026-10-21' WHERE action = 'unlock'");
        entityManager.clear();
        assertThat(listed(ht, year, draft.id()).timeLock()).satisfies(lock -> {
            assertThat(lock.timeLocked()).isTrue();
            assertThat(lock.canUnlock()).isFalse();
        });
        assertThat(service.getOverdueYearPlans(ht, year, null, null, Pageable.unpaged(), EduPlanLevel.SCHOOL_YEAR)
                        .items())
                .noneMatch(item -> item.id().equals(draft.id()));
        assertThatThrownBy(() -> service.unlockYearPlan(ht, draft.id(), "Lý do", LocalDate.of(2026, 10, 30)))
                .isInstanceOfSatisfying(GlobalException.class, ex -> {
                    assertThat(ex.getApiCode()).isEqualTo(ApiCode.INVALID_VALUE);
                    assertThat(ex.getMessage()).contains("đã ban hành");
                });
    }

    private YearPlanSummaryResponse listed(CurrentUser user, long year, Long planId) {
        return service
                .getYearPlans(user, year, null, null, Pageable.unpaged(), EduPlanLevel.SCHOOL_YEAR)
                .items()
                .stream()
                .filter(p -> p.id().equals(planId))
                .findFirst()
                .orElseThrow();
    }

    private YearPlanSummaryResponse overdue(CurrentUser user, long year, Long planId) {
        return service
                .getOverdueYearPlans(user, year, null, null, Pageable.unpaged(), EduPlanLevel.SCHOOL_YEAR)
                .items()
                .stream()
                .filter(p -> p.id().equals(planId))
                .findFirst()
                .orElseThrow();
    }

    private static YearPlanRequest request(long year, long ageGroup, long domain) {
        List<YearPlanRequest.Theme> themes = IntStream.rangeClosed(1, 9)
                .mapToObj(no -> {
                    LocalDate monday = LocalDate.of(2026, 9, 7).plusWeeks(no - 1);
                    return new YearPlanRequest.Theme(
                            "t-" + no, null, "Chủ đề " + no, "CĐ" + no, monday, monday.plusDays(4), "", "");
                })
                .toList();
        return new YearPlanRequest(
                year,
                ageGroup,
                "Kế hoạch năm học",
                "",
                List.of(new YearPlanRequest.Domain(
                        domain,
                        List.of(
                                new YearPlanRequest.Row(null, "group", "Kết quả mong đợi", List.of()),
                                new YearPlanRequest.Row(
                                        null,
                                        "goal",
                                        "Trẻ thực hiện đủ động tác",
                                        List.of(new YearPlanRequest.Content(null, "Hô hấp", List.of())))))),
                themes,
                List.of(),
                EduPlanLevel.SCHOOL_YEAR,
                null,
                List.of());
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ApiCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        GlobalException.class, ex -> assertThat(ex.getApiCode()).isEqualTo(code));
    }

    private CurrentUser user(String username, CareNestRole role) {
        long userId = id(
                "INSERT INTO user_accounts (keycloak_user_id, username, full_name) VALUES (?, ?, ?) RETURNING id",
                "kc-" + username,
                username,
                "Demo " + username);
        return new CurrentUser(
                userId,
                "kc-" + username,
                username,
                "Demo " + username,
                null,
                Set.of(role),
                com.carenest.security.TestPermissions.eduDefaultsOf(role));
    }

    private long id(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    /** EDU-55: kế hoạch năm chỉ nhận nhóm tuổi đã cấu hình cho năm học; dữ liệu test chèn thẳng nên gắn mọi nhóm tuổi vào năm. */
    private com.carenest.dto.eduplan.YearPlanDetailResponse createYearPlanInConfiguredYear(
            com.carenest.security.CurrentUser user,
            com.carenest.dto.eduplan.YearPlanRequest request,
            com.carenest.dto.eduplan.YearPlanEditRequest edit) {
        jdbc.update(
                "INSERT INTO school_year_age_group_members (school_year_id, age_group_id, name, short_name,"
                        + " age_from_months, age_to_months, meal_sessions, max_class_size, nutrition_note)"
                        + " SELECT y.id, g.id, g.name, g.short_name, g.age_from_months, g.age_to_months, g.meal_sessions,"
                        + " g.max_class_size, g.nutrition_note FROM school_years y CROSS JOIN age_groups g ON CONFLICT DO NOTHING");
        return EduTestClock.beforeThemes(testClock, request, () -> service.createYearPlan(user, request, edit));
    }

    @org.springframework.beans.factory.annotation.Autowired
    private java.time.Clock testClock;
}
