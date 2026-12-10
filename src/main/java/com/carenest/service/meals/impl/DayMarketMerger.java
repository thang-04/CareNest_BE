package com.carenest.service.meals.impl;

import com.carenest.dto.meals.DayMarketResponse;
import com.carenest.dto.meals.DayMarketResponse.DayMarketCampus;
import com.carenest.dto.meals.DayMarketResponse.DayMarketGroup;
import com.carenest.dto.meals.DayMarketResponse.DayMarketGroupDishes;
import com.carenest.dto.meals.DayMarketResponse.DayMarketGroupShare;
import com.carenest.dto.meals.DayMarketResponse.DayMarketLine;
import com.carenest.dto.meals.DayMarketResponse.DayMarketSessionMenu;
import com.carenest.dto.meals.DayMarketResponse.DayMarketTotals;
import com.carenest.utils.enums.FoodStorage;
import com.carenest.utils.enums.MealSession;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Gộp bảng đi chợ của các điểm trường thành bảng cả trường: cộng lượng, tiền, suất; giữ phần từng điểm trường.
 * Lượng cần mua cộng từ lượng đã làm tròn của từng điểm trường vì mỗi bếp mua riêng (NUT-12).
 */
final class DayMarketMerger {
    private static final String READY = "READY";
    private static final String CONFIRMED = "CONFIRMED";
    private static final String FORECAST = "FORECAST";

    /** Bảng READY của một điểm trường kèm tên để hiện ở phần theo điểm trường. */
    record CampusMarket(String name, DayMarketResponse market) {}

    private DayMarketMerger() {}

    /**
     * @param parts bảng READY của từng điểm trường, theo thứ tự hiển thị điểm trường
     * @param groupOrder id nhóm tuổi theo thứ tự hiển thị
     */
    static DayMarketResponse merge(LocalDate date, List<CampusMarket> parts, List<Long> groupOrder) {
        // Điểm trường không có suất trong ngày không góp dòng nào
        List<CampusMarket> served =
                parts.stream().filter(p -> !p.market().groups().isEmpty()).toList();
        List<DayMarketResponse> markets =
                served.stream().map(CampusMarket::market).toList();
        List<Long> groupIds = groupOrder.stream()
                .filter(id -> markets.stream()
                        .anyMatch(m ->
                                m.groups().stream().anyMatch(g -> g.ageGroupId().equals(id))))
                .toList();
        boolean confirmed = !markets.isEmpty() && markets.stream().allMatch(m -> CONFIRMED.equals(m.basis()));

        List<DayMarketGroup> groups =
                groupIds.stream().map(id -> group(id, markets)).toList();
        List<DayMarketLine> lines = lines(markets, groupIds);
        return new DayMarketResponse(
                null,
                date,
                READY,
                confirmed ? CONFIRMED : FORECAST,
                confirmed
                        ? markets.stream()
                                .map(DayMarketResponse::confirmedAt)
                                .filter(Objects::nonNull)
                                .max(Comparator.naturalOrder())
                                .orElse(null)
                        : null,
                groups,
                lines,
                totals(markets, groupIds),
                menu(markets, groupIds),
                markets.stream()
                        .map(DayMarketResponse::balanceRound)
                        .filter(Objects::nonNull)
                        .findFirst()
                        .orElse(null),
                served.stream().map(DayMarketMerger::campus).toList());
    }

    private static DayMarketCampus campus(CampusMarket part) {
        DayMarketResponse m = part.market();
        DayMarketTotals t = m.totals();
        return new DayMarketCampus(
                m.campusId(),
                part.name(),
                m.basis(),
                t.servings(),
                t.foodBudget(),
                t.cost(),
                t.freshCost(),
                t.dryCost(),
                t.balance());
    }

    // Giá suất, phí dịch vụ theo nhóm tuổi là cấu hình chung cả trường (NUT-17, NUT-19) ⇒ lấy của điểm trường đầu
    private static DayMarketGroup group(Long ageGroupId, List<DayMarketResponse> markets) {
        List<DayMarketGroup> parts = markets.stream()
                .flatMap(m -> m.groups().stream())
                .filter(g -> g.ageGroupId().equals(ageGroupId))
                .toList();
        DayMarketGroup first = parts.getFirst();
        return new DayMarketGroup(
                ageGroupId,
                first.name(),
                parts.stream().mapToInt(DayMarketGroup::servings).sum(),
                first.mealPrice(),
                first.serviceFee(),
                sumNullable(parts, DayMarketGroup::revenue),
                sumNullable(parts, DayMarketGroup::foodBudget));
    }

    private static List<DayMarketLine> lines(List<DayMarketResponse> markets, List<Long> groupIds) {
        Map<Long, List<DayMarketLine>> byFood = new LinkedHashMap<>();
        markets.forEach(m -> m.lines()
                .forEach(l -> byFood.computeIfAbsent(l.food().id(), id -> new ArrayList<>())
                        .add(l)));
        List<DayMarketLine> lines = new ArrayList<>();
        for (List<DayMarketLine> parts : byFood.values()) {
            DayMarketLine first = parts.getFirst();
            Map<Long, BigDecimal> qty = new HashMap<>();
            Map<Long, BigDecimal> cost = new HashMap<>();
            parts.forEach(l -> l.groups().forEach(s -> {
                qty.merge(s.ageGroupId(), s.quantity(), BigDecimal::add);
                cost.merge(s.ageGroupId(), s.cost(), BigDecimal::add);
            }));
            lines.add(new DayMarketLine(
                    first.food(),
                    first.storage(),
                    first.unitPrice(),
                    sum(parts, DayMarketLine::quantity),
                    sum(parts, DayMarketLine::orderQuantity),
                    sum(parts, DayMarketLine::cost),
                    groupIds.stream()
                            .map(id -> new DayMarketGroupShare(
                                    id, qty.getOrDefault(id, BigDecimal.ZERO), cost.getOrDefault(id, BigDecimal.ZERO)))
                            .toList(),
                    first.supplierId(),
                    first.supplierName(),
                    first.contractStatus()));
        }
        // Cùng thứ tự bảng một điểm trường: hàng mua chợ trước, hàng xuất kho sau, trong mỗi phần theo tên
        lines.sort(Comparator.comparing(
                        (DayMarketLine line) -> FoodStorage.DRY.name().equals(line.storage()))
                .thenComparing(line -> line.food().name()));
        return lines;
    }

    private static DayMarketTotals totals(List<DayMarketResponse> markets, List<Long> groupIds) {
        List<DayMarketTotals> parts =
                markets.stream().map(DayMarketResponse::totals).toList();
        Map<Long, BigDecimal> costByGroup = new HashMap<>();
        parts.forEach(t -> t.groups().forEach(g -> costByGroup.merge(g.ageGroupId(), g.cost(), BigDecimal::add)));
        BigDecimal foodBudget = sumNullable(parts, DayMarketTotals::foodBudget);
        BigDecimal cost = sum(parts, DayMarketTotals::cost);
        // Còn điểm trường chưa đủ giá tiền ăn ⇒ không tính thừa thiếu cả trường (như một điểm trường)
        boolean balanceKnown = !parts.isEmpty() && parts.stream().allMatch(t -> t.balance() != null);
        return new DayMarketTotals(
                parts.stream().mapToInt(DayMarketTotals::servings).sum(),
                sumNullable(parts, DayMarketTotals::revenue),
                foodBudget,
                cost,
                sum(parts, DayMarketTotals::freshCost),
                sum(parts, DayMarketTotals::dryCost),
                balanceKnown ? foodBudget.subtract(cost) : null,
                groupIds.stream()
                        .map(id -> new DayMarketResponse.DayMarketGroupCost(
                                id, costByGroup.getOrDefault(id, BigDecimal.ZERO)))
                        .toList());
    }

    // Thực đơn chung cả trường: món của một nhóm tuổi giống nhau ở mọi điểm trường, chỉ khác điểm trường nào có suất
    private static List<DayMarketSessionMenu> menu(List<DayMarketResponse> markets, List<Long> groupIds) {
        Map<MealSession, Map<Long, List<String>>> bySession = new EnumMap<>(MealSession.class);
        markets.forEach(m -> m.menu()
                .forEach(s -> s.groups()
                        .forEach(g -> bySession
                                .computeIfAbsent(s.session(), k -> new HashMap<>())
                                .putIfAbsent(g.ageGroupId(), g.dishes()))));
        return bySession.entrySet().stream()
                .map(e -> new DayMarketSessionMenu(
                        e.getKey(),
                        groupIds.stream()
                                .filter(e.getValue()::containsKey)
                                .map(id -> new DayMarketGroupDishes(
                                        id, e.getValue().get(id)))
                                .toList()))
                .toList();
    }

    private static <T> BigDecimal sum(List<T> items, Function<T, BigDecimal> value) {
        return items.stream().map(value).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // null khi mọi phần đều chưa có (chưa cấu hình giá); có ít nhất một phần ⇒ cộng các phần đã có
    private static <T> BigDecimal sumNullable(List<T> items, Function<T, BigDecimal> value) {
        List<BigDecimal> known =
                items.stream().map(value).filter(Objects::nonNull).toList();
        return known.isEmpty() ? null : known.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
