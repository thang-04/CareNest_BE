package com.carenest.service.meals.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.carenest.dto.meals.DayMarketResponse;
import com.carenest.dto.meals.DayMarketResponse.DayMarketGroup;
import com.carenest.dto.meals.DayMarketResponse.DayMarketGroupCost;
import com.carenest.dto.meals.DayMarketResponse.DayMarketGroupDishes;
import com.carenest.dto.meals.DayMarketResponse.DayMarketGroupShare;
import com.carenest.dto.meals.DayMarketResponse.DayMarketLine;
import com.carenest.dto.meals.DayMarketResponse.DayMarketSessionMenu;
import com.carenest.dto.meals.DayMarketResponse.DayMarketTotals;
import com.carenest.dto.meals.StockFoodRef;
import com.carenest.service.meals.impl.DayMarketMerger.CampusMarket;
import com.carenest.utils.enums.MealSession;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Gộp bảng đi chợ hai điểm trường: cộng lượng, tiền, suất; phần từng điểm trường; căn cứ số suất. */
class DayMarketMergerTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 30);
    private static final long NURSERY = 1L;
    private static final long KINDER = 2L;
    private static final StockFoodRef PORK = new StockFoodRef(10L, "THIT", "Thịt", "g", "hộp", bd(150));
    private static final StockFoodRef RICE = new StockFoodRef(11L, "GAO", "Gạo", "g", "kg", bd(1000));
    private static final StockFoodRef MILK = new StockFoodRef(12L, "SUA", "Sữa", "ml", "hộp", bd(180));
    private static final Instant EARLY = Instant.parse("2026-11-30T01:00:00Z");
    private static final Instant LATE = Instant.parse("2026-11-30T02:00:00Z");

    @Test
    @DisplayName("Hai điểm trường: dòng cộng theo thực phẩm, lượng cần mua cộng từ lượng đã làm tròn của từng bếp")
    void mergesLinesGroupsAndTotals() {
        DayMarketResponse main = market(
                1L,
                "CONFIRMED",
                EARLY,
                List.of(group(KINDER, 10, "300000", "250000")),
                List.of(
                        line(PORK, "FRESH", 400, 450, 53333, share(KINDER, 400, 53333)),
                        line(RICE, "DRY", 750, 750, 15000, share(KINDER, 750, 15000))),
                totals(10, "300000", "250000", 68333, 53333, 15000, "181667", cost(KINDER, 68333)),
                List.of(menu(MealSession.LUNCH, dishes(KINDER, "Cơm", "Thịt rim"))));
        DayMarketResponse branch = market(
                2L,
                "FORECAST",
                null,
                List.of(group(NURSERY, 4, "250000", "200000"), group(KINDER, 5, "150000", "125000")),
                List.of(
                        line(PORK, "FRESH", 200, 300, 26667, share(NURSERY, 0, 0), share(KINDER, 200, 26667)),
                        line(MILK, "FRESH", 720, 720, 32000, share(NURSERY, 720, 32000), share(KINDER, 0, 0))),
                totals(9, "400000", "325000", 58667, 58667, 0, "266333", cost(NURSERY, 32000), cost(KINDER, 26667)),
                List.of(
                        menu(MealSession.MORNING, dishes(NURSERY, "Sữa")),
                        menu(MealSession.LUNCH, dishes(NURSERY, "Cháo"), dishes(KINDER, "Cơm", "Thịt rim"))));

        DayMarketResponse school = DayMarketMerger.merge(
                DAY, List.of(new CampusMarket("Cơ sở chính", main), new CampusMarket("Cơ sở 2", branch)), order());

        assertThat(school.campusId()).isNull();
        assertThat(school.status()).isEqualTo("READY");
        // Còn điểm trường chưa chốt suất ⇒ cả trường tính theo dự kiến
        assertThat(school.basis()).isEqualTo("FORECAST");
        assertThat(school.confirmedAt()).isNull();
        assertThat(school.groups())
                .extracting(
                        DayMarketGroup::ageGroupId,
                        DayMarketGroup::servings,
                        g -> g.revenue().intValue())
                .containsExactly(tuple(NURSERY, 4, 250000), tuple(KINDER, 15, 450000));
        // Thịt: 3 hộp ở cơ sở chính + 2 hộp ở cơ sở 2 = 750 g, không làm tròn lại trên tổng 600 g
        assertThat(school.lines())
                .extracting(
                        l -> l.food().code(),
                        l -> l.quantity().intValue(),
                        l -> l.orderQuantity().intValue(),
                        l -> l.cost().intValue())
                .containsExactly(
                        tuple("SUA", 720, 720, 32000), tuple("THIT", 600, 750, 80000), tuple("GAO", 750, 750, 15000));
        assertThat(school.lines().get(1).groups())
                .extracting(s -> s.ageGroupId(), s -> s.quantity().intValue())
                .containsExactly(tuple(NURSERY, 0), tuple(KINDER, 600));
        // Gạo chỉ cơ sở chính dùng ⇒ nhóm nhà trẻ có phần 0
        assertThat(school.lines().get(2).groups())
                .extracting(s -> s.ageGroupId(), s -> s.quantity().intValue())
                .containsExactly(tuple(NURSERY, 0), tuple(KINDER, 750));
        DayMarketTotals totals = school.totals();
        assertThat(totals.servings()).isEqualTo(19);
        assertThat(totals.revenue()).isEqualByComparingTo("700000");
        assertThat(totals.foodBudget()).isEqualByComparingTo("575000");
        assertThat(totals.cost()).isEqualByComparingTo("127000");
        assertThat(totals.freshCost()).isEqualByComparingTo("112000");
        assertThat(totals.dryCost()).isEqualByComparingTo("15000");
        assertThat(totals.balance()).isEqualByComparingTo("448000");
        assertThat(totals.groups())
                .extracting(DayMarketGroupCost::ageGroupId, g -> g.cost().intValue())
                .containsExactly(tuple(NURSERY, 32000), tuple(KINDER, 95000));
        assertThat(school.menu())
                .extracting(
                        DayMarketSessionMenu::session,
                        m -> m.groups().stream()
                                .map(DayMarketGroupDishes::ageGroupId)
                                .toList())
                .containsExactly(
                        tuple(MealSession.MORNING, List.of(NURSERY)),
                        tuple(MealSession.LUNCH, List.of(NURSERY, KINDER)));
        assertThat(school.campuses())
                .extracting(
                        c -> c.campusId(),
                        c -> c.name(),
                        c -> c.basis(),
                        c -> c.servings(),
                        c -> c.cost().intValue(),
                        c -> c.balance().intValue())
                .containsExactly(
                        tuple(1L, "Cơ sở chính", "CONFIRMED", 10, 68333, 181667),
                        tuple(2L, "Cơ sở 2", "FORECAST", 9, 58667, 266333));
    }

    @Test
    @DisplayName("Mọi điểm trường đã chốt ⇒ CONFIRMED, lúc xác nhận lấy muộn nhất")
    void allConfirmedKeepsLatestConfirmation() {
        DayMarketResponse school = DayMarketMerger.merge(
                DAY,
                List.of(
                        new CampusMarket("A", simple(1L, "CONFIRMED", EARLY, "50000")),
                        new CampusMarket("B", simple(2L, "CONFIRMED", LATE, "40000"))),
                order());

        assertThat(school.basis()).isEqualTo("CONFIRMED");
        assertThat(school.confirmedAt()).isEqualTo(LATE);
    }

    @Test
    @DisplayName("Điểm trường không có suất bị bỏ; còn điểm trường chưa tính được thừa thiếu ⇒ cả trường để trống")
    void skipsEmptyCampusAndLeavesUnknownBalance() {
        DayMarketResponse empty =
                market(3L, "FORECAST", null, List.of(), List.of(), totals(0, null, null, 0, 0, 0, null), List.of());
        DayMarketResponse school = DayMarketMerger.merge(
                DAY,
                List.of(
                        new CampusMarket("A", simple(1L, "FORECAST", null, "50000")),
                        new CampusMarket("B", simple(2L, "FORECAST", null, null)),
                        new CampusMarket("C", empty)),
                order());

        assertThat(school.campuses()).extracting(c -> c.campusId()).containsExactly(1L, 2L);
        assertThat(school.totals().balance()).isNull();
        assertThat(school.totals().cost()).isEqualByComparingTo("20000");
    }

    @Test
    @DisplayName("Không điểm trường nào có suất ⇒ READY, không dòng, căn cứ dự kiến")
    void noServedCampusGivesEmptyReadySheet() {
        DayMarketResponse school = DayMarketMerger.merge(DAY, List.of(), order());

        assertThat(school.status()).isEqualTo("READY");
        assertThat(school.basis()).isEqualTo("FORECAST");
        assertThat(school.lines()).isEmpty();
        assertThat(school.campuses()).isEmpty();
        assertThat(school.totals().servings()).isZero();
        assertThat(school.totals().balance()).isNull();
    }

    private static List<Long> order() {
        return List.of(NURSERY, KINDER);
    }

    private static DayMarketResponse simple(long campusId, String basis, Instant confirmedAt, String balance) {
        return market(
                campusId,
                basis,
                confirmedAt,
                List.of(group(KINDER, 2, "60000", "50000")),
                List.of(line(RICE, "DRY", 500, 500, 10000, share(KINDER, 500, 10000))),
                totals(2, "60000", balance == null ? null : "50000", 10000, 0, 10000, balance, cost(KINDER, 10000)),
                List.of());
    }

    private static DayMarketResponse market(
            long campusId,
            String basis,
            Instant confirmedAt,
            List<DayMarketGroup> groups,
            List<DayMarketLine> lines,
            DayMarketTotals totals,
            List<DayMarketSessionMenu> menu) {
        return new DayMarketResponse(
                campusId, DAY, "READY", basis, confirmedAt, groups, lines, totals, menu, null, List.of());
    }

    private static DayMarketGroup group(long id, int servings, String revenue, String foodBudget) {
        return new DayMarketGroup(
                id, "Nhóm " + id, servings, bd(30000), bd(5000), new BigDecimal(revenue), new BigDecimal(foodBudget));
    }

    private static DayMarketLine line(
            StockFoodRef food, String storage, int qty, int order, int cost, DayMarketGroupShare... shares) {
        return new DayMarketLine(
                food, storage, bd(20000), bd(qty), bd(order), bd(cost), List.of(shares), 5L, "NCC A", null);
    }

    private static DayMarketGroupShare share(long id, int qty, int cost) {
        return new DayMarketGroupShare(id, bd(qty), bd(cost));
    }

    private static DayMarketTotals totals(
            int servings,
            String revenue,
            String foodBudget,
            int cost,
            int fresh,
            int dry,
            String balance,
            DayMarketGroupCost... groups) {
        return new DayMarketTotals(
                servings,
                revenue == null ? null : new BigDecimal(revenue),
                foodBudget == null ? null : new BigDecimal(foodBudget),
                bd(cost),
                bd(fresh),
                bd(dry),
                balance == null ? null : new BigDecimal(balance),
                List.of(groups));
    }

    private static DayMarketGroupCost cost(long id, int cost) {
        return new DayMarketGroupCost(id, bd(cost));
    }

    private static DayMarketSessionMenu menu(MealSession session, DayMarketGroupDishes... groups) {
        return new DayMarketSessionMenu(session, List.of(groups));
    }

    private static DayMarketGroupDishes dishes(long id, String... names) {
        return new DayMarketGroupDishes(id, List.of(names));
    }

    private static BigDecimal bd(int value) {
        return BigDecimal.valueOf(value);
    }
}
