package com.carenest.service.meals.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.carenest.dto.meals.DayBalanceRequest;
import com.carenest.dto.meals.DayBoardResponse;
import com.carenest.dto.meals.DryIntakeRequest;
import com.carenest.dto.meals.FreshCheckRequest;
import com.carenest.dto.meals.FreshCheckResponse;
import com.carenest.dto.meals.FreshForecastRequest;
import com.carenest.dto.meals.FreshForecastResponse;
import com.carenest.dto.meals.FreshForecastUpdateRequest;
import com.carenest.dto.meals.SchoolForecastRequest;
import com.carenest.dto.meals.StockReceiptResponse;
import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.security.TestPermissions;
import com.carenest.service.meals.DayBalanceService;
import com.carenest.service.meals.DayBoardService;
import com.carenest.service.meals.FreshGoodsService;
import com.carenest.service.meals.SchoolForecastService;
import com.carenest.service.meals.StockReceiptService;
import com.carenest.support.MovableClock;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.FreshCheckHandling;
import com.carenest.utils.enums.FreshCheckLock;
import com.carenest.utils.enums.FreshCheckResult;
import com.carenest.utils.enums.FreshCheckSource;
import com.carenest.utils.enums.Permission;
import com.carenest.utils.enums.StockReceiptStatus;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Hàng tươi (L4): bản dự trù theo kỳ (NUT-07), kiểm nhận 2 lần (NUT-12), trạng thái trên trang Bán trú hôm nay. */
@SpringBootTest
@Transactional
@Testcontainers(disabledWithoutDocker = true)
class FreshGoodsIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 9);
    private static final LocalDate FRIDAY = MONDAY.plusDays(4);
    private static final LocalDate DRAFT_MONDAY = MONDAY.plusWeeks(1);
    private static final LocalDate NO_MENU_MONDAY = MONDAY.plusWeeks(2);
    private static final MovableClock CLOCK = new MovableClock();

    /** Kiểm nhận chỉ ghi được trong ngày: test dời "hôm nay" sang ngày đang kiểm. */
    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        Clock freshTestClock() {
            return CLOCK;
        }
    }

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @Autowired
    private FreshGoodsService freshService;

    @Autowired
    private SchoolForecastService schoolForecastService;

    @Autowired
    private DayBoardService dayBoardService;

    @Autowired
    private StockReceiptService stockReceiptService;

    @Autowired
    private DayBalanceService balanceService;

    @Autowired
    private Clock clock;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    private CurrentUser principal;
    private CurrentUser vp;
    private long campus;
    private long year;
    private long classroom;
    private long ag3;
    private long rice;
    private long oil;
    private long pork;
    private long veg;

    @BeforeEach
    void setUp() {
        today(MONDAY);
        campus = insertId("INSERT INTO campuses (code, name, is_main) VALUES ('CS-F', 'Cơ sở F', TRUE) RETURNING id");
        ag3 = jdbc.queryForObject("SELECT id FROM age_groups WHERE code = 'ag-3'", Long.class);
        year = insertId("INSERT INTO school_years (name, start_date, end_date, status) "
                + "VALUES ('2026-2027', '2026-09-01', '2027-05-31', 'ACTIVE') RETURNING id");
        attachCampusesToYear(year);
        classroom = insertId("INSERT INTO classrooms (campus_id, school_year_id, name, age_group_id) VALUES (" + campus
                + ", " + year + ", 'Lớp F', " + ag3 + ") RETURNING id");
        // Hai trẻ đang học nhóm ag-3 ở điểm trường
        for (String name : List.of("Trẻ A", "Trẻ B")) {
            long child = insertId(
                    "INSERT INTO children (code, full_name, date_of_birth, gender, status, enrolled_on) VALUES ('IT' || substr(md5(random()::text), 1, 12), '"
                            + name + "', '2022-06-01', 'MALE', 'ACTIVE', CURRENT_DATE) RETURNING id");
            jdbc.update(
                    "INSERT INTO enrollments (child_id, classroom_id, valid_from) VALUES (?, ?, '2026-09-01')",
                    child,
                    classroom);
        }
        // Gạo kho khô; thịt tươi không thải bỏ; rau tươi thải bỏ 20% ⇒ mua = ăn ÷ 0,8
        rice = food("GAO", "Gạo", "DRY", "20", "PLANT");
        oil = food("DAU", "Dầu ăn", "DRY", "0", "PLANT");
        pork = food("THIT", "Thịt", "FRESH", "0", "ANIMAL");
        veg = food("RAU", "Rau", "FRESH", "20", "PLANT");
        long com = dish("COM", "Cơm", rice, 60);
        long thit = dish("THITRIM", "Thịt rim", pork, 40);
        long rau = dish("RAUXAO", "Rau xào", veg, 50);
        week(MONDAY, "PUBLISHED", com, thit, rau);
        week(DRAFT_MONDAY, "DRAFT", com, thit, rau);
        principal = user("principal", CareNestRole.PRINCIPAL);
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, valid_from) VALUES (?, 'PRINCIPAL', '2026-01-01')",
                principal.userId());
        vp = user("vp", CareNestRole.VICE_PRINCIPAL);
        jdbc.update(
                "INSERT INTO staff_assignments (user_id, staff_role, campus_id, valid_from) "
                        + "VALUES (?, 'VICE_PRINCIPAL', ?, '2026-01-01')",
                vp.userId(),
                campus);
    }

    private void attachCampusesToYear(long schoolYearId) {
        jdbc.update(
                "INSERT INTO school_year_campus_members (school_year_id, campus_id, code, name, short_name, address, phone, status) "
                        + "SELECT ?, id, code, name, short_name, address, phone, status FROM campuses",
                schoolYearId);
    }

    @Test
    @DisplayName("NUT-07/CHD-13: dự trù không đếm trẻ không báo ăn")
    void previewCountsOnlyMealRegisteredChildren() {
        jdbc.update("UPDATE children SET meal_registered = FALSE WHERE full_name = 'Trẻ B'");

        FreshForecastResponse preview = freshService.previewForecast(principal, request(MONDAY, FRIDAY, null));

        assertThat(preview.counts()).singleElement().satisfies(c -> {
            assertThat(c.ageGroupId()).isEqualTo(ag3);
            assertThat(c.enrolledCount()).isEqualTo(1);
            assertThat(c.expectedCount()).isEqualTo(1);
        });
    }

    @Test
    @DisplayName(
            "NUT-07: ngày có bữa chưa cân đối lần 1 ⇒ xem trước không có lượng, đánh dấu ngày thiếu; lưu bị chặn (6146)")
    void forecastNeedsBalanceRoundOne() {
        setOff(FRIDAY);

        FreshForecastResponse unbalanced = freshService.previewForecast(principal, request(MONDAY, FRIDAY, null));

        assertThat(unbalanced.lines()).isEmpty();
        assertThat(unbalanced.counts()).singleElement().satisfies(c -> {
            assertThat(c.enrolledCount()).isEqualTo(2);
            assertThat(c.expectedCount()).isEqualTo(2);
        });
        assertThat(unbalanced.days())
                .extracting(d -> d.date(), d -> d.off(), d -> d.balanceMissing())
                .contains(tuple(MONDAY, false, true), tuple(FRIDAY, true, false));
        expectCode(
                () -> freshService.createForecast(principal, request(MONDAY, FRIDAY, null)),
                ApiCode.FRESH_FORECAST_BALANCE_MISSING);

        balance(MONDAY, MONDAY, 1);
        expectCode(
                () -> freshService.createForecast(principal, request(MONDAY, FRIDAY, null)),
                ApiCode.FRESH_FORECAST_BALANCE_MISSING);
        assertThat(freshService
                        .createForecast(principal, request(MONDAY, MONDAY, null))
                        .id())
                .isNotNull();
    }

    @Test
    @DisplayName(
            "NUT-07: lượng và số trẻ dự kiến theo bản cân đối lần 1; số dự kiến client gửi bị bỏ qua; chỉ hàng tươi")
    void forecastFollowsBalanceRoundOne() {
        setOff(FRIDAY);
        balance(MONDAY, FRIDAY, 1);

        FreshForecastResponse preview =
                freshService.previewForecast(principal, request(MONDAY, FRIDAY, List.of(count(9))));

        assertThat(preview.id()).isNull();
        assertThat(preview.counts()).singleElement().satisfies(c -> {
            assertThat(c.ageGroupId()).isEqualTo(ag3);
            assertThat(c.enrolledCount()).isEqualTo(2);
            assertThat(c.expectedCount()).isEqualTo(1);
        });
        assertThat(preview.days()).noneMatch(FreshForecastResponse.FreshForecastDay::balanceMissing);
        // Thứ Hai–Năm (thứ Sáu nghỉ): thịt 40 g và rau 62,5 g mỗi ngày đều đặt 0,1 kg. Tổng kỳ cộng từ 4 ngày.
        assertThat(preview.lines())
                .extracting(
                        l -> l.food().code(),
                        l -> l.totalQty().intValue(),
                        l -> l.byDate().size())
                .containsExactlyInAnyOrder(tuple("THIT", 400, 4), tuple("RAU", 400, 4));
        assertThat(preview.lines())
                .filteredOn(l -> "THIT".equals(l.food().code()))
                .singleElement()
                .satisfies(l -> assertThat(l.byDate())
                        .extracting(d -> d.date(), d -> d.quantity().intValue())
                        .contains(tuple(MONDAY, 100))
                        .doesNotContain(tuple(FRIDAY, 100)));
    }

    @Test
    @DisplayName("NUT-12: lưu 1,2 kg khi cần 1,234 kg, đọc lại bản chốt và kiểm nhận cùng lượng")
    void measuredOrderIsPersistedInTenths() {
        jdbc.update("UPDATE dish_ingredients SET grams_per_child = 617 WHERE food_id = ?", pork);
        FreshForecastResponse confirmed = forecast(MONDAY, MONDAY, 2);
        entityManager.flush();
        entityManager.clear();
        assertThat(jdbc.queryForObject(
                        "SELECT quantity FROM fresh_forecast_lines WHERE forecast_id=? AND food_id=? AND menu_date=?",
                        BigDecimal.class,
                        confirmed.id(),
                        pork,
                        MONDAY))
                .isEqualByComparingTo("1200");
        assertThat(qty(freshService.getForecast(principal, confirmed.id()), "THIT", MONDAY))
                .isEqualTo(1200);
        assertThat(freshService
                        .getChecks(principal, campus, MONDAY)
                        .rounds()
                        .getFirst()
                        .lines())
                .filteredOn(line -> line.food().id().equals(pork))
                .singleElement()
                .satisfies(line -> assertThat(line.expectedQty()).isEqualByComparingTo("1200"));
    }

    @Test
    @DisplayName("NUT-07: đơn vị mua đếm được ⇒ bản dự trù làm tròn lên nguyên đơn vị dù cân đối chưa làm tròn")
    void forecastRoundsCountablePurchaseUnitUp() {
        jdbc.update("UPDATE foods SET purchase_unit = 'hộp 150 g', purchase_unit_size = 150 WHERE id = ?", pork);

        FreshForecastResponse created = forecast(MONDAY, MONDAY, 1);

        // Thịt 1 × 40 g ⇒ 1 hộp 150 g; rau 62,5 g đặt 0,1 kg
        assertThat(created.lines())
                .extracting(
                        l -> l.food().code(),
                        l -> l.totalQty().stripTrailingZeros().toPlainString())
                .containsExactlyInAnyOrder(tuple("THIT", "150"), tuple("RAU", "100"));
        // Cùng cách làm tròn khi so lại với bản cân đối nên bản vừa chốt không có chênh lệch
        assertThat(freshService.getForecast(principal, created.id()).supplierDiffs())
                .isEmpty();
    }

    @Test
    @DisplayName("NUT-12: nháp tính lại theo cân đối lần 1 mỗi lần xem; chốt thì đóng băng số, lệch sau đó báo NCC")
    void draftFollowsBalanceAndConfirmFreezes() {
        jdbc.update("UPDATE dish_ingredients SET grams_per_child = 80 WHERE food_id = ?", pork);
        FreshForecastResponse draft = draft(MONDAY, FRIDAY, 2);
        assertThat(draft.status()).isEqualTo("DRAFT");
        assertThat(draft.confirmedAt()).isNull();
        assertThat(draft.supplierDiffs()).isEmpty();
        assertThat(qty(draft, "THIT", MONDAY)).isEqualTo(200);

        balance(MONDAY, MONDAY, 1);
        assertThat(qty(freshService.getForecast(principal, draft.id()), "THIT", MONDAY))
                .isEqualTo(100);
        entityManager.flush();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM fresh_forecast_lines WHERE forecast_id = ?", Integer.class, draft.id()))
                .isZero();

        FreshForecastResponse confirmed = freshService.confirmForecast(principal, draft.id());
        assertThat(confirmed.status()).isEqualTo("CONFIRMED");
        assertThat(confirmed.confirmedBy()).isEqualTo(principal.userId());
        assertThat(confirmed.confirmedAt()).isNotNull();
        assertThat(confirmed.deletable()).isFalse();
        assertThat(qty(confirmed, "THIT", MONDAY)).isEqualTo(100);

        balance(MONDAY, MONDAY, 2);
        entityManager.clear();
        FreshForecastResponse frozen = freshService.getForecast(principal, draft.id());
        assertThat(qty(frozen, "THIT", MONDAY)).isEqualTo(100);
        assertThat(frozen.supplierDiffs())
                .extracting(
                        d -> d.date(),
                        d -> d.food().code(),
                        d -> d.orderedQty().intValue(),
                        d -> d.neededQty().intValue(),
                        d -> d.diffQty().intValue())
                .contains(tuple(MONDAY, "THIT", 100, 200, 100));
        assertThat(freshService.getForecasts(principal, campus)).singleElement().satisfies(f -> {
            assertThat(f.status()).isEqualTo("CONFIRMED");
            assertThat(f.confirmedAt()).isNotNull();
            assertThat(f.deletable()).isFalse();
        });
    }

    @Test
    @DisplayName("NUT-12: chênh lệch cần báo NCC chỉ ngày từ hôm nay chưa kiểm nhận lần 1")
    void supplierDiffsOnlyForOpenFutureDays() {
        jdbc.update("UPDATE dish_ingredients SET grams_per_child = 80 WHERE food_id = ?", pork);
        LocalDate tuesday = MONDAY.plusDays(1);
        FreshForecastResponse confirmed = forecast(MONDAY, tuesday, 1);
        freshService.recordCheck(
                principal,
                campus,
                MONDAY,
                1,
                check(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.ENOUGH)));

        balance(MONDAY, tuesday, 2);
        entityManager.clear();

        assertThat(freshService.getForecast(principal, confirmed.id()).supplierDiffs())
                .isNotEmpty()
                .extracting(d -> d.date())
                .containsOnly(tuesday);
        today(tuesday.plusDays(1));
        assertThat(freshService.getForecast(principal, confirmed.id()).supplierDiffs())
                .isEmpty();
    }

    @Test
    @DisplayName("NUT-12: một ngày một điểm trường một bản dự trù; kỳ chồng bị từ chối, xóa nháp thì lập lại được")
    void overlappingForecastIsRejected() {
        FreshForecastResponse existing = draft(MONDAY, FRIDAY, 2);
        LocalDate wednesday = MONDAY.plusDays(2);

        assertThatThrownBy(() -> freshService.createForecast(principal, request(wednesday, wednesday, null)))
                .isInstanceOf(GlobalException.class)
                .hasMessageContaining("09/11 – 13/11")
                .extracting("apiCode")
                .isEqualTo(ApiCode.FRESH_FORECAST_PERIOD_OVERLAP);

        freshService.deleteForecast(principal, existing.id());
        entityManager.flush();
        assertThat(freshService
                        .createForecast(principal, request(wednesday, wednesday, null))
                        .id())
                .isNotNull();
    }

    @Test
    @DisplayName("NUT-12: nháp sửa ghi chú và hàng khô, xóa được; đã chốt không sửa, không chốt lại, không xóa")
    void draftEditConfirmAndDeleteRules() {
        FreshForecastResponse draft = draft(MONDAY, MONDAY, 2);
        assertThat(draft.dryOrderEdited()).isFalse();

        FreshForecastResponse edited = freshService.updateForecast(
                principal, draft.id(), new FreshForecastUpdateRequest(" Soát lần 2 ", List.of(dryOrder(rice, "500"))));
        assertThat(edited.note()).isEqualTo("Soát lần 2");
        assertThat(edited.dryOrderEdited()).isTrue();
        assertThat(edited.dryOrder())
                .extracting(line -> line.food().id(), FreshForecastResponse.DryOrderLine::quantity)
                .containsExactly(tuple(rice, new BigDecimal("500.00")));
        // Sửa lại cùng thực phẩm: cập nhật dòng đã có, không đụng khóa duy nhất (bản, thực phẩm)
        freshService.updateForecast(
                principal, draft.id(), new FreshForecastUpdateRequest("Soát lần 2", List.of(dryOrder(rice, "700"))));
        entityManager.flush();
        assertThat(jdbc.queryForObject(
                        "SELECT quantity FROM fresh_forecast_lines WHERE forecast_id = ? AND menu_date IS NULL",
                        BigDecimal.class,
                        draft.id()))
                .isEqualByComparingTo("700");

        FreshForecastResponse reset =
                freshService.updateForecast(principal, draft.id(), new FreshForecastUpdateRequest("Soát lần 2", null));
        assertThat(reset.dryOrderEdited()).isFalse();
        expectCode(
                () -> freshService.updateForecast(
                        principal,
                        draft.id(),
                        new FreshForecastUpdateRequest("Soát lần 2", List.of(dryOrder(pork, "100")))),
                ApiCode.STOCK_FOOD_NOT_DRY);

        FreshForecastResponse confirmed = freshService.confirmForecast(principal, draft.id());
        assertThat(confirmed.note()).isEqualTo("Soát lần 2");
        expectCode(() -> freshService.confirmForecast(principal, draft.id()), ApiCode.FRESH_FORECAST_NOT_DRAFT);
        expectCode(
                () -> freshService.updateForecast(principal, draft.id(), new FreshForecastUpdateRequest("x", null)),
                ApiCode.FRESH_FORECAST_NOT_DRAFT);
        expectCode(() -> freshService.deleteForecast(principal, draft.id()), ApiCode.FRESH_FORECAST_NOT_DRAFT);

        FreshForecastResponse other = draft(MONDAY.plusDays(1), FRIDAY, 2);
        freshService.deleteForecast(principal, other.id());
        entityManager.flush();
        assertThat(freshService.getForecasts(principal, campus))
                .extracting(f -> f.id())
                .containsExactly(draft.id());
    }

    @Test
    @DisplayName("NUT-12: nháp có ngày mất cân đối lần 1 vẫn mở được, đánh dấu ngày thiếu; chốt bị chặn (6146)")
    void draftWithLostBalanceStillOpensButCannotConfirm() {
        LocalDate tuesday = MONDAY.plusDays(1);
        FreshForecastResponse draft = draft(MONDAY, tuesday, 2);

        jdbc.update("DELETE FROM day_balances WHERE balance_date = ?", tuesday);
        entityManager.clear();

        FreshForecastResponse reread = freshService.getForecast(principal, draft.id());
        assertThat(reread.days())
                .extracting(d -> d.date(), d -> d.balanceMissing())
                .contains(tuple(MONDAY, false), tuple(tuesday, true));
        expectCode(() -> freshService.confirmForecast(principal, draft.id()), ApiCode.FRESH_FORECAST_BALANCE_MISSING);
    }

    @Test
    @DisplayName("NUT-12: kỳ đã kết thúc thì không chốt được (6052)")
    void confirmRejectsEndedPeriod() {
        FreshForecastResponse draft = draft(MONDAY, MONDAY, 1);
        today(MONDAY.plusDays(1));

        expectCode(() -> freshService.confirmForecast(principal, draft.id()), ApiCode.FRESH_FORECAST_PERIOD_PAST);
    }

    @Test
    @DisplayName("NUT-12: công bố thực đơn tự lập một bản nháp mỗi điểm trường; công bố lại không lập thêm")
    void publishCreatesDraftOncePerCampus() {
        balance(MONDAY, FRIDAY, 2);

        freshService.createForecastsForPublishedWeek(MONDAY, principal.userId());
        freshService.createForecastsForPublishedWeek(MONDAY, principal.userId());

        assertThat(freshService.getForecasts(principal, campus)).singleElement().satisfies(f -> {
            assertThat(f.status()).isEqualTo("DRAFT");
            assertThat(f.note()).isEqualTo("Lập tự động khi công bố thực đơn");
            assertThat(f.foodCount()).isEqualTo(2);
            assertThat(f.deletable()).isTrue();
        });
    }

    @Test
    @DisplayName(
            "NUT-07: tuần nháp cân đối rồi thì tính; tuần chưa có thực đơn đánh dấu thiếu thực đơn, không lập được")
    void draftWeekCountsAndMissingMenuHasNoLines() {
        FreshForecastResponse draft =
                freshService.previewForecast(principal, request(DRAFT_MONDAY, DRAFT_MONDAY.plusDays(6), null));
        assertThat(draft.lines()).isEmpty();
        assertThat(draft.days()).hasSize(7);
        assertThat(draft.days())
                .extracting(
                        d -> d.date().getDayOfWeek().getValue(),
                        d -> d.off(),
                        d -> d.planStatus(),
                        d -> d.balanceMissing())
                .contains(
                        tuple(1, false, "DRAFT", true), tuple(6, true, "DRAFT", false), tuple(7, true, "DRAFT", false));

        balance(DRAFT_MONDAY, DRAFT_MONDAY, 2);
        assertThat(freshService
                        .previewForecast(principal, request(DRAFT_MONDAY, DRAFT_MONDAY, null))
                        .lines())
                .hasSize(2);

        FreshForecastResponse none =
                freshService.previewForecast(principal, request(NO_MENU_MONDAY, NO_MENU_MONDAY.plusDays(4), null));
        assertThat(none.lines()).isEmpty();
        assertThat(none.days()).extracting(d -> d.planStatus()).containsOnly("NONE");
        assertThat(none.days()).noneMatch(FreshForecastResponse.FreshForecastDay::balanceMissing);
        assertThat(none.days()).allMatch(FreshForecastResponse.FreshForecastDay::menuMissing);
        expectCode(
                () -> freshService.createForecast(principal, request(NO_MENU_MONDAY, NO_MENU_MONDAY.plusDays(4), null)),
                ApiCode.FRESH_FORECAST_MENU_MISSING);
    }

    @Test
    @DisplayName("Kỳ dự trù: ngày bắt đầu sau ngày kết thúc hoặc quá 31 ngày ⇒ 6041; đúng 31 ngày được")
    void periodIsValidated() {
        expectCode(
                () -> freshService.previewForecast(principal, request(FRIDAY, MONDAY, null)),
                ApiCode.FRESH_FORECAST_PERIOD_INVALID);
        expectCode(
                () -> freshService.previewForecast(principal, request(MONDAY, MONDAY.plusDays(31), null)),
                ApiCode.FRESH_FORECAST_PERIOD_INVALID);
        assertThat(freshService
                        .previewForecast(principal, request(MONDAY, MONDAY.plusDays(30), null))
                        .days())
                .hasSize(31);
    }

    @Test
    @DisplayName(
            "NUT-12: lần 1 cần nhận = dòng bản dự trù đã chốt của ngày; thiếu dòng, thực phẩm lạ, trùng ⇒ 6043; ghi đè tại chỗ")
    void roundOneUsesForecastLines() {
        FreshCheckResponse before = freshService.getChecks(principal, campus, MONDAY);
        assertThat(before.rounds().getFirst().available()).isFalse();
        assertThat(before.rounds().getFirst().unavailableReason())
                .isEqualTo("Chưa có bản dự trù hàng tươi cho ngày này");
        expectCode(
                () -> freshService.recordCheck(
                        principal, campus, MONDAY, 1, check(line(pork, FreshCheckResult.ENOUGH))),
                ApiCode.FRESH_CHECK_NOT_AVAILABLE);

        FreshForecastResponse latest = forecast(MONDAY, FRIDAY, 1);

        FreshCheckResponse pending = freshService.getChecks(principal, campus, MONDAY);
        FreshCheckResponse.FreshCheckRound round1 = pending.rounds().getFirst();
        assertThat(round1.available()).isTrue();
        assertThat(round1.recorded()).isFalse();
        assertThat(round1.source()).isEqualTo(FreshCheckSource.FORECAST);
        assertThat(round1.forecastId()).isEqualTo(latest.id());
        assertThat(round1.lines())
                .extracting(l -> l.food().code(), l -> l.expectedQty().intValue(), l -> l.result())
                .containsExactlyInAnyOrder(tuple("THIT", 100, null), tuple("RAU", 100, null));

        expectCode(
                () -> freshService.recordCheck(
                        principal, campus, MONDAY, 1, check(line(pork, FreshCheckResult.ENOUGH))),
                ApiCode.FRESH_CHECK_LINES_MISMATCH);
        expectCode(
                () -> freshService.recordCheck(
                        principal,
                        campus,
                        MONDAY,
                        1,
                        check(
                                line(pork, FreshCheckResult.ENOUGH),
                                line(veg, FreshCheckResult.ENOUGH),
                                line(rice, FreshCheckResult.ENOUGH))),
                ApiCode.FRESH_CHECK_LINES_MISMATCH);
        expectCode(
                () -> freshService.recordCheck(
                        principal,
                        campus,
                        MONDAY,
                        1,
                        check(
                                line(pork, FreshCheckResult.ENOUGH),
                                line(pork, FreshCheckResult.SHORT),
                                line(veg, FreshCheckResult.ENOUGH))),
                ApiCode.FRESH_CHECK_LINES_MISMATCH);

        FreshCheckResponse recorded = freshService.recordCheck(
                principal,
                campus,
                MONDAY,
                1,
                check(
                        new FreshCheckRequest.FreshCheckLineInput(
                                pork, new BigDecimal("38.50"), FreshCheckResult.SHORT, " Thiếu chút ", null),
                        line(veg, FreshCheckResult.ENOUGH)));
        assertThat(recorded.rounds().getFirst().recorded()).isTrue();
        assertThat(recorded.rounds().getFirst().checkedBy()).isEqualTo(principal.userId());
        assertThat(recorded.rounds().getFirst().lines())
                .extracting(l -> l.food().code(), l -> l.result(), l -> l.note())
                .containsExactlyInAnyOrder(
                        tuple("THIT", FreshCheckResult.SHORT, "Thiếu chút"), tuple("RAU", FreshCheckResult.ENOUGH, ""));
        // Dòng "Đủ" để trống thực nhận ⇒ lưu bằng số cần nhận; dòng có nhập giữ nguyên số đã nhập
        assertThat(recorded.rounds().getFirst().lines())
                .extracting(
                        l -> l.food().code(),
                        l -> l.receivedQty() == null ? null : l.receivedQty().intValue())
                .containsExactlyInAnyOrder(tuple("THIT", 38), tuple("RAU", 100));
        assertThat(recorded.rounds().get(1).recorded()).isFalse();

        // Ghi đè: sửa tại chỗ, không nhân đôi dòng
        FreshCheckResponse overwritten = freshService.recordCheck(
                principal,
                campus,
                MONDAY,
                1,
                check(line(pork, FreshCheckResult.OVER), line(veg, FreshCheckResult.SHORT)));
        assertThat(overwritten.rounds().getFirst().lines())
                .extracting(l -> l.food().code(), l -> l.result(), l -> l.receivedQty())
                .containsExactlyInAnyOrder(
                        tuple("THIT", FreshCheckResult.OVER, BigDecimal.ONE),
                        tuple("RAU", FreshCheckResult.SHORT, BigDecimal.ONE));
        // Thiếu mà để trống số thực nhận ⇒ từ chối, không lưu NULL để biên bản tự điền số cần nhận
        expectCode(
                () -> freshService.recordCheck(
                        principal,
                        campus,
                        MONDAY,
                        1,
                        check(
                                new FreshCheckRequest.FreshCheckLineInput(
                                        pork, null, FreshCheckResult.SHORT, null, null),
                                line(veg, FreshCheckResult.ENOUGH))),
                ApiCode.FRESH_CHECK_HANDLING_INVALID);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fresh_checks", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fresh_check_lines", Integer.class))
                .isEqualTo(2);

        // INS-01: nhà cung cấp của lần giao ghi kèm kiểm nhận; không có thì bỏ; không tồn tại ⇒ 6025
        long supplier = jdbc.queryForObject(
                "INSERT INTO suppliers (name, phone, address, delivery_person)"
                        + " VALUES ('Cơ sở Hòa Phát', '0901234567', '12 Lê Lợi', 'Anh Nam') RETURNING id",
                Long.class);
        FreshCheckResponse withSupplier = freshService.recordCheck(
                principal,
                campus,
                MONDAY,
                1,
                new FreshCheckRequest(
                        "",
                        List.of(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.ENOUGH)),
                        supplier));
        assertThat(withSupplier.rounds().getFirst().supplier()).satisfies(s -> {
            assertThat(s.id()).isEqualTo(supplier);
            assertThat(s.name()).isEqualTo("Cơ sở Hòa Phát");
            assertThat(s.phone()).isEqualTo("0901234567");
            assertThat(s.deliveryPerson()).isEqualTo("Anh Nam");
        });
        assertThat(withSupplier.rounds().get(1).supplier()).isNull();
        expectCode(
                () -> freshService.recordCheck(
                        principal,
                        campus,
                        MONDAY,
                        1,
                        new FreshCheckRequest(
                                "",
                                List.of(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.ENOUGH)),
                                -1L)),
                ApiCode.SUPPLIER_NOT_FOUND);
        assertThat(freshService
                        .recordCheck(
                                principal,
                                campus,
                                MONDAY,
                                1,
                                check(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.ENOUGH)))
                        .rounds()
                        .getFirst()
                        .supplier())
                .isNull();
    }

    @Test
    @DisplayName("NUT-12: ngày có bản dự trù còn nháp ⇒ chặn kiểm nhận lần 1, kèm id bản nháp; chốt xong thì kiểm được")
    void roundOneBlockedWhileDraft() {
        FreshForecastResponse draft = draft(MONDAY, FRIDAY, 2);

        FreshCheckResponse.FreshCheckRound blocked =
                freshService.getChecks(principal, campus, MONDAY).rounds().getFirst();
        assertThat(blocked.available()).isFalse();
        assertThat(blocked.unavailableReason()).isEqualTo("Bản dự trù chưa chốt, chốt bản dự trù trước khi kiểm nhận");
        assertThat(blocked.source()).isEqualTo(FreshCheckSource.FORECAST);
        assertThat(blocked.forecastId()).isEqualTo(draft.id());
        assertThat(blocked.lines()).isEmpty();
        expectCode(
                () -> freshService.recordCheck(
                        principal,
                        campus,
                        MONDAY,
                        1,
                        check(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.ENOUGH))),
                ApiCode.FRESH_CHECK_NOT_AVAILABLE);

        freshService.confirmForecast(principal, draft.id());
        FreshCheckResponse.FreshCheckRound open =
                freshService.getChecks(principal, campus, MONDAY).rounds().getFirst();
        assertThat(open.available()).isTrue();
        assertThat(open.unavailableReason()).isNull();
        assertThat(open.forecastId()).isEqualTo(draft.id());
    }

    @Test
    @DisplayName(
            "NUT-12: lần 1 cần nhận theo cân đối lần 1 mới nhất, kèm số đã chốt; đã ghi thì giữ số cần nhận lúc ghi")
    void roundOneExpectsLatestBalanceAndShowsConfirmed() {
        jdbc.update("UPDATE dish_ingredients SET grams_per_child = 80 WHERE food_id = ?", pork);
        FreshForecastResponse confirmed = forecast(MONDAY, MONDAY, 1);
        int confirmedVeg = qty(confirmed, "RAU", MONDAY);

        // Cân đối về 0 trẻ: thực phẩm chỉ còn trong bản chốt vẫn hiện, cần nhận 0 (NCC có thể vẫn giao)
        balance(MONDAY, MONDAY, 0);
        assertThat(freshService
                        .getChecks(principal, campus, MONDAY)
                        .rounds()
                        .getFirst()
                        .lines())
                .extracting(
                        l -> l.food().code(),
                        l -> l.expectedQty().intValue(),
                        l -> l.confirmedQty().intValue())
                .containsExactlyInAnyOrder(tuple("THIT", 0, 100), tuple("RAU", 0, confirmedVeg));

        balance(MONDAY, MONDAY, 2);
        FreshCheckResponse.FreshCheckRound pending =
                freshService.getChecks(principal, campus, MONDAY).rounds().getFirst();
        assertThat(pending.available()).isTrue();
        assertThat(pending.forecastId()).isEqualTo(confirmed.id());
        assertThat(pending.lines())
                .filteredOn(l -> "THIT".equals(l.food().code()))
                .singleElement()
                .satisfies(l -> {
                    assertThat(l.expectedQty()).isEqualByComparingTo("200");
                    assertThat(l.confirmedQty()).isEqualByComparingTo("100");
                });

        FreshCheckResponse recorded = freshService.recordCheck(
                principal,
                campus,
                MONDAY,
                1,
                check(
                        new FreshCheckRequest.FreshCheckLineInput(
                                pork, new BigDecimal("200"), FreshCheckResult.ENOUGH, null, null),
                        line(veg, FreshCheckResult.ENOUGH)));
        assertThat(recorded.rounds().getFirst().lines())
                .filteredOn(l -> "THIT".equals(l.food().code()))
                .singleElement()
                .satisfies(l -> {
                    assertThat(l.result()).isEqualTo(FreshCheckResult.ENOUGH);
                    assertThat(l.expectedQty()).isEqualByComparingTo("200");
                    assertThat(l.confirmedQty()).isEqualByComparingTo("100");
                });

        balance(MONDAY, MONDAY, 1);
        entityManager.clear();
        assertThat(freshService
                        .getChecks(principal, campus, MONDAY)
                        .rounds()
                        .getFirst()
                        .lines())
                .filteredOn(l -> "THIT".equals(l.food().code()))
                .singleElement()
                .satisfies(l -> assertThat(l.expectedQty()).isEqualByComparingTo("200"));
        // Ghi đè lần 1 vẫn theo số cần nhận đã chụp lúc ghi
        assertThat(freshService
                        .recordCheck(
                                principal,
                                campus,
                                MONDAY,
                                1,
                                check(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.ENOUGH)))
                        .rounds()
                        .getFirst()
                        .lines())
                .filteredOn(l -> "THIT".equals(l.food().code()))
                .singleElement()
                .satisfies(l -> assertThat(l.expectedQty()).isEqualByComparingTo("200"));
    }

    @Test
    @DisplayName("NUT-12: ngày không còn cân đối lần 1 ⇒ lần 1 cần nhận theo bản đã chốt")
    void roundOneFallsBackToConfirmedWithoutBalance() {
        jdbc.update("UPDATE dish_ingredients SET grams_per_child = 80 WHERE food_id = ?", pork);
        forecast(MONDAY, MONDAY, 2);
        entityManager.flush();
        jdbc.update("DELETE FROM day_balances WHERE balance_date = ? AND round = 1", MONDAY);
        entityManager.clear();

        assertThat(freshService
                        .getChecks(principal, campus, MONDAY)
                        .rounds()
                        .getFirst()
                        .lines())
                .filteredOn(l -> "THIT".equals(l.food().code()))
                .singleElement()
                .satisfies(l -> {
                    assertThat(l.expectedQty()).isEqualByComparingTo("200");
                    assertThat(l.confirmedQty()).isEqualByComparingTo("200");
                });
    }

    @Test
    @DisplayName("NUT-12: bản nháp cũng tính là có bản dự trù ⇒ lần 2 chờ kiểm nhận lần 1")
    void roundTwoWaitsForConfirmedForecast() {
        draft(MONDAY, MONDAY, 2);
        long count = insertCount("CONFIRMED");
        addLine(count, 2);
        balanceService.saveBalance(principal, MONDAY, 2, new DayBalanceRequest(null, null, null, null, false, null));
        entityManager.flush();

        FreshCheckResponse.FreshCheckRound round2 =
                freshService.getChecks(principal, campus, MONDAY).rounds().get(1);
        assertThat(round2.available()).isFalse();
        assertThat(round2.unavailableReason()).isEqualTo("Chưa kiểm nhận lần 1");
        assertThat(round2.lines()).allSatisfy(l -> assertThat(l.confirmedQty()).isNull());
    }

    @Test
    @DisplayName("NUT-12: bản dự trù phủ hôm nay còn nháp ⇒ chặn kiểm nhận hàng khô, không hiện đơn đặt")
    void dryIntakeBlockedWhileDraft() {
        LocalDate today = LocalDate.now(clock);
        draft(today, today.plusDays(4), 2);

        expectCode(
                () -> freshService.recordDryIntake(
                        principal, campus, today, intake(supplier(), intakeLine(rice, "L1", "100", true, null))),
                ApiCode.FRESH_FORECAST_NOT_CONFIRMED);
        FreshCheckResponse.DryIntake dry =
                freshService.getChecks(principal, campus, today).dry();
        assertThat(dry.forecastId()).isNull();
        assertThat(dry.orders()).isEmpty();
    }

    @Test
    @DisplayName("NUT-12: bản đã chốt làm căn cứ kiểm nhận không xóa được; bản nháp xóa được; danh sách mới nhất trước")
    void deletingConfirmedForecastIsBlocked() {
        FreshForecastResponse first = forecast(MONDAY, MONDAY, 2);
        FreshForecastResponse second = draft(MONDAY.plusDays(1), FRIDAY, 2);
        assertThat(freshService.getForecasts(vp, campus))
                .extracting(f -> f.id(), f -> f.foodCount(), f -> f.status(), f -> f.deletable())
                .containsExactly(tuple(second.id(), 2, "DRAFT", true), tuple(first.id(), 2, "CONFIRMED", false));
        assertThat(freshService.getForecast(vp, first.id()).lines()).hasSize(2);

        freshService.recordCheck(
                principal,
                campus,
                MONDAY,
                1,
                check(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.ENOUGH)));
        entityManager.flush();
        expectCode(() -> freshService.deleteForecast(principal, first.id()), ApiCode.FRESH_FORECAST_NOT_DRAFT);

        freshService.deleteForecast(principal, second.id());
        entityManager.flush();
        entityManager.clear();
        assertThat(jdbc.queryForObject("SELECT forecast_id FROM fresh_checks", Long.class))
                .isEqualTo(first.id());
        assertThat(freshService.getForecasts(vp, campus))
                .extracting(f -> f.id())
                .containsExactly(first.id());
        expectCode(() -> freshService.deleteForecast(principal, second.id()), ApiCode.FRESH_FORECAST_NOT_FOUND);
    }

    @Test
    @DisplayName("NUT-12: kỳ dự trù bắt đầu trước hôm nay bị chặn; bắt đầu hôm nay được")
    void forecastCannotStartInPast() {
        today(MONDAY.plusDays(1));
        expectCode(() -> forecast(MONDAY, FRIDAY, 2), ApiCode.FRESH_FORECAST_PERIOD_PAST);
        assertThat(forecast(MONDAY.plusDays(1), FRIDAY, 2).id()).isNotNull();
    }

    @Test
    @DisplayName(
            "NUT-12: lần 2 cần thực đơn công bố, ngày không nghỉ và suất đã xác nhận; cần nhận = nhu cầu hàng tươi theo suất chốt")
    void roundTwoNeedsConfirmedServings() {
        // Chưa có sổ báo ăn
        FreshCheckResponse.FreshCheckRound waiting =
                freshService.getChecks(principal, campus, MONDAY).rounds().get(1);
        assertThat(waiting.available()).isFalse();
        assertThat(waiting.unavailableReason()).isEqualTo("Suất ăn của ngày chưa được xác nhận");
        assertThat(waiting.source()).isEqualTo(FreshCheckSource.CONFIRMED_SERVINGS);
        expectCode(
                () -> freshService.recordCheck(principal, campus, MONDAY, 2, check()),
                ApiCode.FRESH_CHECK_NOT_AVAILABLE);

        // Sổ có nhưng chưa xác nhận
        long count = insertCount("PENDING_CONFIRMATION");
        addLine(count, 10);
        expectCode(
                () -> freshService.recordCheck(principal, campus, MONDAY, 2, check()),
                ApiCode.FRESH_CHECK_NOT_AVAILABLE);

        // Tuần nháp, ngày chưa có thực đơn công bố
        FreshCheckResponse.FreshCheckRound draftRound =
                freshService.getChecks(principal, campus, DRAFT_MONDAY).rounds().get(1);
        assertThat(draftRound.available()).isFalse();
        assertThat(draftRound.unavailableReason()).isEqualTo("Thực đơn tuần chưa công bố");
        today(DRAFT_MONDAY);
        expectCode(
                () -> freshService.recordCheck(principal, campus, DRAFT_MONDAY, 2, check()),
                ApiCode.FRESH_CHECK_NOT_AVAILABLE);
        today(MONDAY);

        // Ngày nghỉ
        setOff(FRIDAY);
        entityManager.flush();
        entityManager.clear();
        assertThat(freshService
                        .getChecks(principal, campus, FRIDAY)
                        .rounds()
                        .get(1)
                        .unavailableReason())
                .isEqualTo("Ngày nghỉ, không phục vụ bữa");
        entityManager.flush();
        entityManager.clear();

        // Xác nhận suất 10: thịt 10 × 40 g; rau 10 × 50 g ÷ 0,8; gạo (khô) không có
        jdbc.update("UPDATE meal_counts SET status = 'CONFIRMED', confirmed_at = now() WHERE id = ?", count);
        FreshCheckResponse.FreshCheckRound ready =
                freshService.getChecks(principal, campus, MONDAY).rounds().get(1);
        assertThat(ready.available()).isTrue();
        assertThat(ready.unavailableReason()).isNull();
        assertThat(ready.forecastId()).isNull();
        assertThat(ready.lines())
                .extracting(l -> l.food().code(), l -> l.expectedQty().intValue())
                .containsExactlyInAnyOrder(tuple("THIT", 400), tuple("RAU", 600));

        FreshCheckResponse recorded = freshService.recordCheck(
                principal,
                campus,
                MONDAY,
                2,
                check(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.SHORT)));
        assertThat(recorded.rounds().get(1).recorded()).isTrue();
        assertThat(recorded.rounds().get(1).lines())
                .extracting(l -> l.food().code(), l -> l.result())
                .containsExactlyInAnyOrder(
                        tuple("THIT", FreshCheckResult.ENOUGH), tuple("RAU", FreshCheckResult.SHORT));
        // Lần 2 không gắn bản dự trù và không ảnh hưởng lần 1
        assertThat(recorded.rounds().get(1).forecastId()).isNull();
        assertThat(recorded.rounds().getFirst().recorded()).isFalse();
    }

    @Test
    @DisplayName("NUT-12: lần 2 với đơn vị mua đếm được ⇒ lượng cần nhận làm tròn lên nguyên đơn vị")
    void roundTwoRoundsCountablePurchaseUnitUp() {
        jdbc.update("UPDATE foods SET purchase_unit = 'hộp 150 g', purchase_unit_size = 150 WHERE id = ?", pork);
        long count = insertCount("PENDING_CONFIRMATION");
        addLine(count, 10);
        jdbc.update("UPDATE meal_counts SET status = 'CONFIRMED', confirmed_at = now() WHERE id = ?", count);

        FreshCheckResponse.FreshCheckRound ready =
                freshService.getChecks(principal, campus, MONDAY).rounds().get(1);

        // Thịt 10 × 40 g = 400 g ⇒ 3 hộp 150 g = 450 g; rau 625 g đặt 0,6 kg
        assertThat(ready.lines())
                .extracting(l -> l.food().code(), l -> l.expectedQty().intValue())
                .containsExactlyInAnyOrder(tuple("THIT", 450), tuple("RAU", 600));
    }

    @Test
    @DisplayName("AUTH-20: PHT bị thu hồi STOCK_MANAGE xem dự trù, kiểm nhận được nhưng lưu/xóa/ghi bị chặn (6033)")
    void writesNeedStockManage() {
        CurrentUser revoked = withPermissions(vp, TestPermissions.without(vp.permissions(), Permission.STOCK_MANAGE));
        FreshForecastResponse saved = forecast(MONDAY, MONDAY, 2);
        FreshForecastResponse pending = draft(MONDAY.plusDays(1), MONDAY.plusDays(1), 2);
        balance(MONDAY.plusDays(2), FRIDAY, 2);

        expectCode(
                () -> freshService.createForecast(revoked, request(MONDAY.plusDays(2), FRIDAY, null)),
                ApiCode.STOCK_ACCESS_DENIED);
        expectCode(() -> freshService.deleteForecast(revoked, saved.id()), ApiCode.STOCK_ACCESS_DENIED);
        expectCode(
                () -> freshService.updateForecast(revoked, pending.id(), new FreshForecastUpdateRequest("", null)),
                ApiCode.STOCK_ACCESS_DENIED);
        expectCode(() -> freshService.confirmForecast(revoked, pending.id()), ApiCode.STOCK_ACCESS_DENIED);
        expectCode(
                () -> freshService.recordCheck(
                        revoked,
                        campus,
                        MONDAY,
                        1,
                        check(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.ENOUGH))),
                ApiCode.STOCK_ACCESS_DENIED);

        assertThat(freshService.getForecasts(revoked, campus)).hasSize(2);
        FreshForecastResponse viewed = freshService.getForecast(revoked, saved.id());
        assertThat(viewed.canManage()).isFalse();
        assertThat(freshService
                        .previewForecast(revoked, request(MONDAY, FRIDAY, null))
                        .canManage())
                .isFalse();
        FreshCheckResponse checks = freshService.getChecks(revoked, campus, MONDAY);
        assertThat(checks.canManage()).isFalse();
        assertThat(checks.rounds().getFirst().lines()).hasSize(2);

        CurrentUser granted = withPermissions(vp, Set.of(Permission.STOCK_MANAGE));
        assertThat(freshService
                        .createForecast(granted, request(MONDAY.plusDays(2), FRIDAY, null))
                        .canManage())
                .isTrue();
        assertThat(freshService
                        .recordCheck(
                                granted,
                                campus,
                                MONDAY,
                                1,
                                check(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.ENOUGH)))
                        .rounds()
                        .getFirst()
                        .recorded())
                .isTrue();
    }

    @Test
    @DisplayName("Kiểm nhận chỉ ghi/sửa trong ngày: qua ngày thì khóa, ngày chưa tới thì chặn, vẫn xem được")
    void checksLockOutsideToday() {
        forecast(MONDAY, FRIDAY, 2);
        FreshCheckRequest enough = check(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.ENOUGH));
        assertThat(freshService.getChecks(principal, campus, MONDAY).editable()).isTrue();
        freshService.recordCheck(principal, campus, MONDAY, 1, enough);

        // Ngày chưa tới
        expectCode(
                () -> freshService.recordCheck(principal, campus, MONDAY.plusDays(1), 1, enough),
                ApiCode.FRESH_CHECK_DATE_LOCKED);

        // Sang hôm sau: bản hôm qua chỉ còn xem
        today(MONDAY.plusDays(1));
        FreshCheckResponse yesterday = freshService.getChecks(principal, campus, MONDAY);
        assertThat(yesterday.editable()).isFalse();
        assertThat(yesterday.lockReason()).isEqualTo(FreshCheckLock.NOT_TODAY);
        assertThat(yesterday.rounds().getFirst().recorded()).isTrue();
        expectCode(
                () -> freshService.recordCheck(
                        principal,
                        campus,
                        MONDAY,
                        1,
                        check(line(pork, FreshCheckResult.SHORT), line(veg, FreshCheckResult.ENOUGH))),
                ApiCode.FRESH_CHECK_DATE_LOCKED);
        assertThat(freshService
                        .getChecks(principal, campus, MONDAY)
                        .rounds()
                        .getFirst()
                        .lines())
                .extracting(FreshCheckResponse.FreshCheckLine::result)
                .containsOnly(FreshCheckResult.ENOUGH);
    }

    @Test
    @DisplayName("Ký M1 tươi khóa kiểm nhận cả hai lần; Sửa lại biên bản (về nháp) thì mở lại")
    void signedFreshSheetLocksChecks() {
        forecast(MONDAY, FRIDAY, 2);
        FreshCheckRequest enough = check(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.ENOUGH));
        freshService.recordCheck(principal, campus, MONDAY, 1, enough);
        jdbc.update(
                "INSERT INTO inspection_sheets (campus_id, sheet_date, tab, status, signature)"
                        + " VALUES (?, ?, 'FRESH', 'SIGNED', '{}'::jsonb)",
                campus,
                MONDAY);
        // Biên bản khác (M1 khô) đã ký không ảnh hưởng
        jdbc.update(
                "INSERT INTO inspection_sheets (campus_id, sheet_date, tab, status, signature)"
                        + " VALUES (?, ?, 'DRY', 'SIGNED', '{}'::jsonb)",
                campus,
                MONDAY.plusDays(1));

        FreshCheckResponse signed = freshService.getChecks(principal, campus, MONDAY);
        assertThat(signed.editable()).isFalse();
        // Bán trú hôm nay báo M1 tươi đã ký của đúng ngày
        assertThat(board(principal, MONDAY).m1FreshSigned()).isTrue();
        assertThat(board(principal, MONDAY.plusDays(1)).m1FreshSigned()).isFalse();
        assertThat(signed.lockReason()).isEqualTo(FreshCheckLock.M1_SIGNED);
        expectCode(() -> freshService.recordCheck(principal, campus, MONDAY, 1, enough), ApiCode.FRESH_CHECK_SIGNED);
        expectCode(() -> freshService.recordCheck(principal, campus, MONDAY, 2, check()), ApiCode.FRESH_CHECK_SIGNED);

        jdbc.update(
                "UPDATE inspection_sheets SET status = 'DRAFT', signature = NULL"
                        + " WHERE campus_id = ? AND sheet_date = ? AND tab = 'FRESH'",
                campus,
                MONDAY);
        assertThat(freshService.getChecks(principal, campus, MONDAY).lockReason())
                .isNull();
        freshService.recordCheck(
                principal,
                campus,
                MONDAY,
                1,
                check(line(pork, FreshCheckResult.SHORT), line(veg, FreshCheckResult.ENOUGH)));
    }

    @Test
    @DisplayName("Điểm trường không tồn tại ⇒ 404; lần kiểm ngoài 1|2 bị từ chối")
    void rejectsUnknownCampusAndRound() {
        expectCode(
                () -> freshService.previewForecast(
                        principal, new FreshForecastRequest(-1L, MONDAY, FRIDAY, null, null)),
                ApiCode.CAMPUS_NOT_FOUND);
        expectCode(() -> freshService.recordCheck(principal, -1L, MONDAY, 1, check()), ApiCode.CAMPUS_NOT_FOUND);
        expectCode(() -> freshService.recordCheck(principal, campus, MONDAY, 3, check()), ApiCode.BAD_REQUEST);
    }

    @Test
    @DisplayName(
            "Hub: freshReceiptStatus theo NO_FORECAST → ROUND1_PENDING → ROUND1_DONE → ROUND2_PENDING → DONE; ngày nghỉ DAY_OFF")
    void dayBoardFreshStatus() {
        assertThat(freshStatus(MONDAY)).isEqualTo("NO_FORECAST");

        forecast(MONDAY, FRIDAY, 2);
        assertThat(freshStatus(MONDAY)).isEqualTo("ROUND1_PENDING");

        freshService.recordCheck(
                principal,
                campus,
                MONDAY,
                1,
                check(line(pork, FreshCheckResult.ENOUGH), line(veg, FreshCheckResult.ENOUGH)));
        // Suất chưa xác nhận ⇒ chưa kiểm lần 2 được
        assertThat(freshStatus(MONDAY)).isEqualTo("ROUND1_DONE");

        long count = insertCount("CONFIRMED");
        addLine(count, 10);
        assertThat(freshStatus(MONDAY)).isEqualTo("ROUND2_PENDING");

        // Ngày đã cân đối lần 1 thì lần 2 theo cân đối lần 2: chênh với hàng đã nhận lần 1 chọn giữ dùng
        balanceService.saveBalance(principal, MONDAY, 2, new DayBalanceRequest(null, null, null, null, false, null));
        freshService.recordCheck(principal, campus, MONDAY, 2, check(keep(pork), keep(veg)));
        assertThat(freshStatus(MONDAY)).isEqualTo("DONE");
        assertThat(freshStatus(MONDAY.plusDays(1))).isEqualTo("ROUND1_PENDING");

        // Thứ Bảy và ngày nghỉ của tuần
        assertThat(freshStatus(MONDAY.plusDays(5))).isEqualTo("DAY_OFF");
        setOff(FRIDAY);
        entityManager.flush();
        entityManager.clear();
        assertThat(freshStatus(FRIDAY)).isEqualTo("DAY_OFF");
        assertThat(board(vp, MONDAY).foodSampleStatus()).isEqualTo("NONE");
    }

    @Test
    @DisplayName("NUT-12: bản dự trù lưu lượng hàng khô đặt PHT sửa; chỉ nhận thực phẩm kho khô, không trùng")
    void forecastStoresEditedDryOrder() {
        LocalDate today = LocalDate.now(clock);
        balance(today, today.plusDays(6), 2);

        FreshForecastResponse saved = freshService.createForecast(
                principal, dryOrderRequest(today, dryOrder(rice, "1534"), dryOrder(oil, "0")));

        FreshForecastResponse draft = freshService.getForecast(principal, saved.id());
        assertThat(draft.dryOrderEdited()).isTrue();
        assertThat(draft.dryOrder())
                .extracting(line -> line.food().id(), FreshForecastResponse.DryOrderLine::quantity)
                .containsExactly(tuple(rice, new BigDecimal("1500.00")));
        expectCode(
                () -> freshService.updateForecast(
                        principal, saved.id(), new FreshForecastUpdateRequest("", List.of(dryOrder(pork, "100")))),
                ApiCode.STOCK_FOOD_NOT_DRY);
        expectCode(
                () -> freshService.updateForecast(
                        principal,
                        saved.id(),
                        new FreshForecastUpdateRequest("", List.of(dryOrder(rice, "100"), dryOrder(rice, "200")))),
                ApiCode.DRY_ORDER_INVALID);

        // Chốt giữ đúng lượng hàng khô đã sửa tay
        freshService.confirmForecast(principal, saved.id());
        entityManager.flush();
        entityManager.clear();
        assertThat(freshService.getForecast(principal, saved.id()).dryOrder())
                .extracting(line -> line.food().id(), FreshForecastResponse.DryOrderLine::quantity)
                .containsExactly(tuple(rice, new BigDecimal("1500.00")));
    }

    @Test
    @DisplayName(
            "NUT-11/NUT-12: đợt hàng khô ⇒ phiếu đã xác nhận từ dòng đạt; đã nhận cộng dồn theo kỳ, hủy phiếu thì giảm")
    void dryIntakeCreatesConfirmedReceiptAndTracksReceived() {
        LocalDate today = LocalDate.now(clock);
        balance(today, today.plusDays(6), 2);
        long forecastId = freshService
                .createForecast(principal, dryOrderRequest(today, dryOrder(rice, "3000")))
                .id();
        freshService.confirmForecast(principal, forecastId);
        long supplier = supplier();

        FreshCheckResponse first = freshService.recordDryIntake(
                principal,
                campus,
                today,
                intake(
                        supplier,
                        intakeLine(rice, "L1", "1000", true, null),
                        intakeLine(oil, "D1", "500", true, null),
                        intakeLine(rice, "L2", "200", false, " Trả lại NCC ")));

        assertThat(first.dry().forecastId()).isEqualTo(forecastId);
        assertThat(first.dry().receipts()).singleElement().satisfies(receipt -> {
            assertThat(receipt.status()).isEqualTo(StockReceiptStatus.CONFIRMED);
            assertThat(receipt.fromIntake()).isTrue();
            assertThat(receipt.forecastId()).isEqualTo(forecastId);
            assertThat(receipt.lines())
                    .extracting(StockReceiptResponse.ReceiptLine::lotNo)
                    .containsExactlyInAnyOrder("L1", "D1");
            assertThat(receipt.rejectedLines()).singleElement().satisfies(rejected -> {
                assertThat(rejected.food().id()).isEqualTo(rice);
                assertThat(rejected.note()).isEqualTo("Trả lại NCC");
            });
        });
        assertThat(first.dry().orders())
                .extracting(o -> o.food().id(), FreshCheckResponse.DryOrderStatus::ordered, o -> o.received())
                .containsExactlyInAnyOrder(
                        tuple(rice, new BigDecimal("3000.00"), new BigDecimal("1000.00")),
                        tuple(oil, null, new BigDecimal("500.00")));
        assertThat(stockBalance(rice)).isEqualByComparingTo("1000");

        freshService.recordDryIntake(
                principal, campus, today, intake(supplier, intakeLine(rice, "L3", "2000", true, null)));
        assertThat(ricePart(freshService.getChecks(principal, campus, today)).received())
                .isEqualByComparingTo("3000");

        stockReceiptService.cancelReceipt(
                principal, first.dry().receipts().getFirst().id(), "Ghi nhầm lô");
        FreshCheckResponse afterCancel = freshService.getChecks(principal, campus, today);
        assertThat(ricePart(afterCancel).received()).isEqualByComparingTo("2000");
        assertThat(afterCancel.dry().receipts())
                .extracting(StockReceiptResponse::status)
                .containsExactly(StockReceiptStatus.CANCELLED, StockReceiptStatus.CONFIRMED);
    }

    @Test
    @DisplayName("NUT-11: dòng không đạt phải có biện pháp xử lý, chỉ ghi trong ngày, cần STOCK_MANAGE")
    void dryIntakeRejectsInvalidRequests() {
        LocalDate today = LocalDate.now(clock);
        long supplier = supplier();

        expectCode(
                () -> freshService.recordDryIntake(
                        principal, campus, today, intake(supplier, intakeLine(rice, "L1", "100", false, " "))),
                ApiCode.DRY_INTAKE_NOTE_REQUIRED);
        expectCode(
                () -> freshService.recordDryIntake(
                        principal,
                        campus,
                        today.minusDays(1),
                        intake(supplier, intakeLine(rice, "L1", "100", true, null))),
                ApiCode.DRY_INTAKE_NOT_TODAY);
        expectCode(
                () -> freshService.recordDryIntake(
                        withPermissions(vp, Set.of()),
                        campus,
                        today,
                        intake(supplier, intakeLine(rice, "L1", "100", true, null))),
                ApiCode.STOCK_ACCESS_DENIED);
        expectCode(
                () -> freshService.recordDryIntake(
                        principal, campus, today, intake(supplier, intakeLine(pork, "T1", "100", true, null))),
                ApiCode.STOCK_FOOD_NOT_DRY);
    }

    @Test
    @DisplayName("NUT-12: ngày không có bản dự trù vẫn nhận hàng khô, mọi dòng là ngoài đơn")
    void dryIntakeWithoutForecast() {
        LocalDate today = LocalDate.now(clock);

        FreshCheckResponse response = freshService.recordDryIntake(
                principal, campus, today, intake(supplier(), intakeLine(rice, "L1", "100", true, null)));

        assertThat(response.dry().forecastId()).isNull();
        assertThat(response.dry().orders()).isEmpty();
        assertThat(response.dry().receipts()).singleElement().satisfies(receipt -> {
            assertThat(receipt.forecastId()).isNull();
            assertThat(receipt.lines()).hasSize(1);
        });
    }

    private FreshCheckResponse.DryOrderStatus ricePart(FreshCheckResponse response) {
        return response.dry().orders().stream()
                .filter(o -> o.food().id().equals(rice))
                .findFirst()
                .orElseThrow();
    }

    private BigDecimal stockBalance(long foodId) {
        return jdbc.queryForObject(
                "SELECT COALESCE(SUM(m.quantity), 0) FROM stock_movements m JOIN stock_receipt_lines l ON l.id = m.lot_id"
                        + " JOIN stock_receipts r ON r.id = l.receipt_id WHERE r.campus_id = ? AND l.food_id = ?",
                BigDecimal.class,
                campus,
                foodId);
    }

    private long supplier() {
        return insertId("INSERT INTO suppliers (name, phone, address, delivery_person)"
                + " VALUES ('NCC khô', '0901234567', '12 Lê Lợi', 'Anh Nam') RETURNING id");
    }

    private FreshForecastRequest dryOrderRequest(LocalDate from, FreshForecastRequest.DryOrderInput... order) {
        return new FreshForecastRequest(campus, from, from.plusDays(6), "", null, List.of(order));
    }

    private static FreshForecastRequest.DryOrderInput dryOrder(long foodId, String quantity) {
        return new FreshForecastRequest.DryOrderInput(foodId, new BigDecimal(quantity));
    }

    private static DryIntakeRequest intake(long supplierId, DryIntakeRequest.DryIntakeLineInput... lines) {
        return new DryIntakeRequest(supplierId, "", List.of(lines));
    }

    private DryIntakeRequest.DryIntakeLineInput intakeLine(
            long foodId, String lotNo, String quantity, boolean passed, String note) {
        return new DryIntakeRequest.DryIntakeLineInput(
                foodId,
                lotNo,
                LocalDate.now(clock).plusMonths(6),
                new BigDecimal(quantity),
                new BigDecimal("20000"),
                passed,
                note);
    }

    private String freshStatus(LocalDate date) {
        return board(principal, date).freshReceiptStatus();
    }

    private DayBoardResponse.CampusBoard board(CurrentUser user, LocalDate date) {
        return dayBoardService.getDayBoard(user, date, campus).campuses().stream()
                .filter(c -> c.campusId().equals(campus))
                .findFirst()
                .orElseThrow();
    }

    /** Cân đối lần 1 với {@code children} trẻ ag-3 của điểm trường cho các ngày có bữa từ hôm nay trong kỳ. */
    private void balance(LocalDate from, LocalDate to, int children) {
        LocalDate today = LocalDate.now(clock);
        freshService.previewForecast(principal, request(from, to, null)).days().stream()
                .filter(d ->
                        !d.off() && !"NONE".equals(d.planStatus()) && !d.date().isBefore(today))
                .forEach(d -> {
                    entityManager.flush();
                    List<Long> versions = jdbc.queryForList(
                            "SELECT row_version FROM day_balances WHERE balance_date = ? AND round = 1",
                            Long.class,
                            d.date());
                    balanceService.saveBalance(
                            principal,
                            d.date(),
                            1,
                            new DayBalanceRequest(
                                    versions.isEmpty() ? null : versions.getFirst(),
                                    List.of(new DayBalanceRequest.CountInput(campus, ag3, children)),
                                    null,
                                    null,
                                    false,
                                    null));
                });
        entityManager.flush();
    }

    /** Bản dự trù đã chốt: cân đối với số trẻ dự kiến, lập nháp rồi chốt. */
    private FreshForecastResponse forecast(LocalDate from, LocalDate to, int children) {
        return freshService.confirmForecast(principal, draft(from, to, children).id());
    }

    /** Bản dự trù nháp lấy số trẻ từ cân đối lần 1 ⇒ cân đối với số trẻ dự kiến rồi mới lập. */
    private FreshForecastResponse draft(LocalDate from, LocalDate to, int children) {
        balance(from, to, children);
        return freshService.createForecast(principal, request(from, to, null));
    }

    /** Lượng của thực phẩm {@code code} trong ngày {@code date}; không có dòng ⇒ null. */
    private static Integer qty(FreshForecastResponse forecast, String code, LocalDate date) {
        return forecast.lines().stream()
                .filter(l -> code.equals(l.food().code()))
                .flatMap(l -> l.byDate().stream())
                .filter(d -> d.date().equals(date))
                .map(d -> d.quantity().intValue())
                .findFirst()
                .orElse(null);
    }

    @Test
    @DisplayName("NUT-07: PHT dinh dưỡng lập dự trù cơ sở khác nhưng không được ghi kiểm hàng")
    void nutritionManagerCreatesForecastAcrossCampusesWithoutStockPermission() {
        balance(MONDAY, FRIDAY, 2);
        long other = insertId(
                "INSERT INTO campuses (code, name, is_main) VALUES ('CS-OTHER', 'Cơ sở khác', FALSE) RETURNING id");
        CurrentUser nutrition = withPermissions(vp, Set.of(Permission.MENU_MANAGE));
        FreshForecastResponse saved =
                freshService.createForecast(nutrition, new FreshForecastRequest(other, MONDAY, FRIDAY, "", null));
        assertThat(saved.campusId()).isEqualTo(other);
        assertThat(saved.canManage()).isTrue();
        assertThat(saved.deletable()).isFalse();
        expectCode(() -> freshService.recordCheck(nutrition, other, MONDAY, 1, null), ApiCode.STOCK_ACCESS_DENIED);
        expectCode(() -> freshService.deleteForecast(nutrition, saved.id()), ApiCode.STOCK_ACCESS_DENIED);
        // Sửa nháp và chốt cùng quyền với lập
        assertThat(freshService.confirmForecast(nutrition, saved.id()).status()).isEqualTo("CONFIRMED");
    }

    @Test
    @DisplayName("NUT-07: lập bổ sung lặp lại giữ cùng bản dự trù, bản đã có không thay thế")
    void schoolEnsurePreservesExistingAndRepeatedRequest() {
        balance(MONDAY, FRIDAY, 2);
        CurrentUser nutrition = withPermissions(vp, Set.of(Permission.MENU_MANAGE));
        SchoolForecastRequest input = new SchoolForecastRequest(campus, MONDAY.plusDays(2), MONDAY, FRIDAY);
        var first = schoolForecastService.ensureForecast(nutrition, input);
        var second = schoolForecastService.ensureForecast(nutrition, input);
        assertThat(second.id()).isEqualTo(first.id());
        assertThat(freshService.getForecasts(nutrition, campus)).hasSize(1);
        var school = schoolForecastService.getSchoolForecast(nutrition, MONDAY.plusDays(2), MONDAY, FRIDAY);
        var item = school.campuses().stream()
                .filter(c -> c.campusId().equals(campus))
                .findFirst()
                .orElseThrow();
        assertThat(item.saved()).isTrue();
        assertThat(item.forecast().id()).isEqualTo(first.id());
        assertThat(item.canCreate()).isFalse();
    }

    @Test
    @DisplayName("NUT-07: dự trù cả trường chọn bản phủ ngày xem và chỉ cộng ngày trong kỳ xem")
    void schoolViewResolvesCoveringForecastAndClipsTotal() {
        forecast(MONDAY, MONDAY, 2);
        var latest = forecast(MONDAY.plusDays(1), FRIDAY, 2);
        entityManager.flush();
        var school = schoolForecastService.getSchoolForecast(
                principal, MONDAY.plusDays(2), MONDAY.plusDays(2), MONDAY.plusDays(2));
        var item = school.campuses().stream()
                .filter(c -> c.campusId().equals(campus))
                .findFirst()
                .orElseThrow();
        assertThat(item.forecast().id()).isEqualTo(latest.id());
        assertThat(school.lines()).isNotEmpty();
        school.lines().forEach(line -> {
            assertThat(line.byDate()).allSatisfy(d -> assertThat(d.date()).isEqualTo(MONDAY.plusDays(2)));
            assertThat(line.totalQty())
                    .isEqualByComparingTo(
                            line.byDate().stream().map(d -> d.quantity()).reduce(BigDecimal.ZERO, BigDecimal::add));
        });
    }

    @Test
    @DisplayName("NUT-07: thiếu cân đối và ngày quá khứ không cho lập bổ sung")
    void schoolEnsureRequiresBalanceAndRejectsPast() {
        var school = schoolForecastService.getSchoolForecast(principal, MONDAY, MONDAY, FRIDAY);
        var item = school.campuses().stream()
                .filter(c -> c.campusId().equals(campus))
                .findFirst()
                .orElseThrow();
        assertThat(item.saved()).isFalse();
        assertThat(item.canCreate()).isFalse();
        expectCode(
                () -> schoolForecastService.ensureForecast(
                        principal, new SchoolForecastRequest(campus, MONDAY, MONDAY, FRIDAY)),
                ApiCode.FRESH_FORECAST_BALANCE_MISSING);
        today(MONDAY.plusDays(1));
        expectCode(
                () -> schoolForecastService.ensureForecast(
                        principal, new SchoolForecastRequest(campus, MONDAY, MONDAY, FRIDAY)),
                ApiCode.FRESH_FORECAST_PERIOD_PAST);
    }

    @Test
    @DisplayName("NUT-07: không có quyền và phân công hết hiệu lực không được lập cả trường")
    void schoolEnsureRejectsNoPermissionAndInactiveAssignment() {
        var input = new SchoolForecastRequest(campus, MONDAY, MONDAY, FRIDAY);
        expectCode(
                () -> schoolForecastService.ensureForecast(withPermissions(vp, Set.of()), input),
                ApiCode.STOCK_ACCESS_DENIED);
        jdbc.update("UPDATE staff_assignments SET valid_to = '2026-11-08' WHERE user_id = ?", vp.userId());
        expectCode(
                () -> schoolForecastService.ensureForecast(withPermissions(vp, Set.of(Permission.MENU_MANAGE)), input),
                ApiCode.CAMPUS_ACCESS_DENIED);
    }

    private FreshForecastRequest request(
            LocalDate from, LocalDate to, List<FreshForecastRequest.FreshForecastCountInput> counts) {
        return new FreshForecastRequest(campus, from, to, " Ghi chú ", counts);
    }

    private FreshForecastRequest.FreshForecastCountInput count(int expected) {
        return new FreshForecastRequest.FreshForecastCountInput(ag3, expected);
    }

    private static void today(LocalDate date) {
        CLOCK.set(date, LocalTime.of(9, 0));
    }

    /** Đồng hồ dời được; dùng chung cho cả lớp test nên mỗi test đặt lại ở {@code setUp}. */
    private static FreshCheckRequest check(FreshCheckRequest.FreshCheckLineInput... lines) {
        return new FreshCheckRequest("", List.of(lines), null);
    }

    private static FreshCheckRequest.FreshCheckLineInput keep(long foodId) {
        return new FreshCheckRequest.FreshCheckLineInput(foodId, null, null, null, null, FreshCheckHandling.KEEP, null);
    }

    // Thiếu/thừa bắt buộc ghi số thực nhận; "Đủ" để trống ⇒ lấy số cần nhận
    private static FreshCheckRequest.FreshCheckLineInput line(long foodId, FreshCheckResult result) {
        BigDecimal received = result == FreshCheckResult.ENOUGH ? null : BigDecimal.ONE;
        return new FreshCheckRequest.FreshCheckLineInput(foodId, received, result, null, null);
    }

    private void setOff(LocalDate date) {
        // Ngày nghỉ = ngày không có món
        jdbc.update("DELETE FROM meal_plan_items WHERE menu_date = ?", date);
    }

    private long insertCount(String status) {
        return insertId("INSERT INTO meal_counts (campus_id, school_year_id, date, session, status, aggregated_at,"
                + " confirmed_at) VALUES (" + campus + ", " + year + ", '" + MONDAY + "', 'LUNCH', '" + status
                + "', now(), " + ("CONFIRMED".equals(status) ? "now()" : "NULL") + ") RETURNING id");
    }

    private void addLine(long countId, int normal) {
        jdbc.update(
                "INSERT INTO meal_count_lines (meal_count_id, classroom_id, pending, present, absent, missing, normal,"
                        + " substitute) VALUES (?, ?, FALSE, ?, 0, 0, ?, 0)",
                countId,
                classroom,
                normal,
                normal);
    }

    /** Thứ Hai–Sáu: bữa trưa khối mẫu giáo gồm cơm, thịt rim, rau xào. */
    private void week(LocalDate start, String status, long... dishes) {
        long week = insertId("INSERT INTO meal_plans (week_start, status, published_at) VALUES ('" + start + "', '"
                + status + "', " + ("PUBLISHED".equals(status) ? "now()" : "NULL") + ") RETURNING id");
        for (int i = 0; i < 5; i++) {
            LocalDate day = start.plusDays(i);
            for (long dish : dishes) {
                jdbc.update(
                        "INSERT INTO meal_plan_items (week_id, menu_date, session, menu_block, dish_id)"
                                + " VALUES (?, ?, 'LUNCH', 'KINDERGARTEN', ?)",
                        week,
                        day,
                        dish);
            }
        }
    }

    private long food(String code, String name, String storage, String wastePct, String origin) {
        long foodId = insertId(
                "INSERT INTO foods (code, name, food_group, unit, purchase_unit, purchase_unit_size, unit_price,"
                        + " kcal, protein, lipid, glucid, nutrient_source, waste_pct, storage, origin) VALUES ('" + code
                        + "', '" + name + "', 'OTHER', 'g', 'kg', 1000, 20000, 100, 5, 1, 10, 'TEST', " + wastePct
                        + ", '"
                        + storage + "', '" + origin + "') RETURNING id");
        return foodId;
    }

    private long dish(String code, String name, long foodId, int grams) {
        long id = insertId("INSERT INTO dishes (code, name, dish_type) VALUES ('" + code + "', '" + name
                + "', 'MAIN') RETURNING id");
        jdbc.update(
                "INSERT INTO dish_ingredients (dish_id, food_id, age_group_id, grams_per_child) VALUES (?, ?, ?, ?)",
                id,
                foodId,
                ag3,
                grams);
        return id;
    }

    private CurrentUser user(String username, CareNestRole role) {
        long id = insertId("INSERT INTO user_accounts (keycloak_user_id, username, full_name) VALUES ('kc-" + username
                + "', '" + username + "', '" + username + "') RETURNING id");
        return new CurrentUser(
                id, "kc-" + username, username, username, null, Set.of(role), TestPermissions.defaultsOf(role));
    }

    private static CurrentUser withPermissions(CurrentUser user, Set<Permission> permissions) {
        return new CurrentUser(
                user.userId(),
                user.keycloakUserId(),
                user.username(),
                user.fullName(),
                user.email(),
                user.roles(),
                permissions,
                Set.of());
    }

    private static void expectCode(ThrowingCallable call, ApiCode apiCode) {
        assertThatThrownBy(call)
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(apiCode);
    }

    private long insertId(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
