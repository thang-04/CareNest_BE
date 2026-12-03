package com.carenest.service.meals.impl;

import com.carenest.dto.meals.MealPlanResponse.Evaluation;
import com.carenest.dto.meals.MealPlanResponse.Issue;
import com.carenest.dto.meals.MealPlanResponse.NormRow;
import com.carenest.dto.meals.MealPlanResponse.NutritionTotals;
import com.carenest.dto.meals.MealPlanResponse.SessionRow;
import com.carenest.utils.enums.DishType;
import com.carenest.utils.enums.FoodOrigin;
import com.carenest.utils.enums.MealSession;
import com.carenest.utils.enums.MenuBlock;
import com.carenest.utils.enums.Micronutrient;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Kiểm tự động kế hoạch tuần (NUT-06, NUT-08, NUT-09, NUT-19, NUT-20, NUT-24, NUT-25, NUT-26): tính xác định, cùng công thức
 * {@code CareNest_FE:src/utils/menu-planning/menuCalculations.js} (làm tròn 0,1 theo món, bữa, ngày) để màn lập và
 * BE chặn công bố cho cùng kết quả.
 */
final class MealPlanEvaluator {

    static final String BLOCKING = "BLOCKING";
    static final String WARNING = "WARNING";
    static final String INFO = "INFO";

    private static final String OK = "OK";
    private static final String LOW = "LOW";
    private static final String HIGH = "HIGH";
    private static final String NA = "NA";
    private static final String INCOMPLETE = "INCOMPLETE";
    private static final String NO_DISHES = "NO_DISHES";
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final Map<String, Micronutrient> MICRO_BY_KEY =
            Arrays.stream(Micronutrient.values()).collect(Collectors.toMap(Micronutrient::key, Function.identity()));
    private static final Set<String> ENERGY_KEYS = Set.of("protein", "lipid", "glucid");
    private static final BigDecimal DEFAULT_TOLERANCE_PCT = BigDecimal.valueOf(5);
    private static final Set<String> ORIGIN_KEYS = Set.of("animalProteinShare", "animalLipidShare");
    private static final Map<String, String> ROW_LABELS = Map.ofEntries(
            Map.entry("kcal", "Năng lượng"),
            Map.entry("protein", "Tỷ lệ năng lượng từ đạm"),
            Map.entry("lipid", "Tỷ lệ năng lượng từ béo"),
            Map.entry("glucid", "Tỷ lệ năng lượng từ bột đường"),
            Map.entry("animalProteinG", "Đạm động vật"),
            Map.entry("plantProteinG", "Đạm thực vật"),
            Map.entry("animalLipidG", "Béo động vật"),
            Map.entry("plantLipidG", "Béo thực vật"),
            Map.entry("glucidG", "Bột đường"),
            Map.entry("animalProteinShare", "Tỷ lệ đạm động vật"),
            Map.entry("animalLipidShare", "Tỷ lệ béo động vật"));
    private static final Map<MealSession, String> SESSION_LABELS =
            Map.of(MealSession.MORNING, "sáng", MealSession.LUNCH, "trưa", MealSession.AFTERNOON, "chiều");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    /** Cơ cấu áp dụng P:L:G của định mức (% năng lượng mỗi chất, NUT-28); chỉ để hiển thị, không dùng chấm ngày. */
    record Applied(BigDecimal protein, BigDecimal lipid, BigDecimal glucid) {}

    /** Hệ số kcal/g dùng cho cơ cấu P:L:G (cùng bộ với quy đổi định mức, NUT-28). */
    record EnergyFactors(BigDecimal protein, BigDecimal lipid, BigDecimal glucid) {
        static final EnergyFactors DEFAULT =
                new EnergyFactors(new BigDecimal("4.1"), new BigDecimal("9.3"), new BigDecimal("4.1"));
    }

    record AgeGroupInfo(Long id, String name, MenuBlock block, List<MealSession> sessions) {}

    record FoodInfo(
            Long id,
            BigDecimal kcal,
            BigDecimal protein,
            BigDecimal lipid,
            BigDecimal glucid,
            FoodOrigin origin,
            BigDecimal unitPrice,
            BigDecimal purchaseUnitSize,
            BigDecimal wastePct,
            List<String> allergens,
            Map<Micronutrient, BigDecimal> micro) {

        /** Thực phẩm chưa có số liệu vi chất nào. */
        FoodInfo(
                Long id,
                BigDecimal kcal,
                BigDecimal protein,
                BigDecimal lipid,
                BigDecimal glucid,
                FoodOrigin origin,
                BigDecimal unitPrice,
                BigDecimal purchaseUnitSize,
                BigDecimal wastePct,
                List<String> allergens) {
            this(id, kcal, protein, lipid, glucid, origin, unitPrice, purchaseUnitSize, wastePct, allergens, Map.of());
        }
    }

    record Portion(FoodInfo food, BigDecimal grams) {}

    /** Món: định lượng theo nhóm tuổi (NUT-18). */
    record DishInfo(Long id, String name, DishType type, Map<Long, List<Portion>> byAgeGroup) {}

    /** Khoảng định mức; một đầu chưa nhập thì coi như chưa đặt. */
    record Range(BigDecimal min, BigDecimal max) {
        static final Range NONE = new Range(null, null);

        Range scaled(BigDecimal factor) {
            return new Range(scale(min, factor, 2), scale(max, factor, 2));
        }

        boolean set() {
            return min != null && max != null;
        }
    }

    /**
     * Định mức hiệu lực của nhóm tuổi tại ngày (NUT-17): kcal; cơ cấu P:L:G theo % năng lượng; đạm, béo ĐV-TV và bột
     * đường theo gam/trẻ/ngày (NUT-24); % năng lượng từng bữa so nhu cầu năng lượng cả ngày {@code dailyKcalNeed} (NUT-25); vi chất
     * theo mg (vitamin A: µg)/trẻ/ngày, chỉ cần đặt min (NUT-26).
     */
    record Norm(
            BigDecimal mealPrice,
            Range kcal,
            Range proteinPct,
            Range lipidPct,
            Range glucidPct,
            Range animalProteinG,
            Range plantProteinG,
            Range animalLipidG,
            Range plantLipidG,
            Range glucidG,
            Map<MealSession, Range> sessionKcalPct,
            BigDecimal dailyKcalNeed,
            Map<Micronutrient, Range> micro,
            BigDecimal serviceFee,
            BigDecimal budgetTolerancePct,
            EnergyFactors factors,
            Applied applied,
            Map<MealSession, BigDecimal> sessionPrice) {

        /** Biên tiền, hệ số P:L:G mặc định, chưa có cơ cấu áp dụng. */
        Norm(
                BigDecimal mealPrice,
                Range kcal,
                Range proteinPct,
                Range lipidPct,
                Range glucidPct,
                Range animalProteinG,
                Range plantProteinG,
                Range animalLipidG,
                Range plantLipidG,
                Range glucidG,
                Map<MealSession, Range> sessionKcalPct,
                BigDecimal dailyKcalNeed,
                Map<Micronutrient, Range> micro,
                BigDecimal serviceFee) {
            this(
                    mealPrice,
                    kcal,
                    proteinPct,
                    lipidPct,
                    glucidPct,
                    animalProteinG,
                    plantProteinG,
                    animalLipidG,
                    plantLipidG,
                    glucidG,
                    sessionKcalPct,
                    dailyKcalNeed,
                    micro,
                    serviceFee,
                    DEFAULT_TOLERANCE_PCT,
                    EnergyFactors.DEFAULT,
                    null,
                    Map.of());
        }

        Norm(
                BigDecimal mealPrice,
                Range kcal,
                Range proteinPct,
                Range lipidPct,
                Range glucidPct,
                Range animalProteinG,
                Range plantProteinG,
                Range animalLipidG,
                Range plantLipidG,
                Range glucidG,
                Map<MealSession, Range> sessionKcalPct,
                BigDecimal dailyKcalNeed,
                Map<Micronutrient, Range> micro,
                BigDecimal serviceFee,
                BigDecimal budgetTolerancePct,
                EnergyFactors factors) {
            this(
                    mealPrice,
                    kcal,
                    proteinPct,
                    lipidPct,
                    glucidPct,
                    animalProteinG,
                    plantProteinG,
                    animalLipidG,
                    plantLipidG,
                    glucidG,
                    sessionKcalPct,
                    dailyKcalNeed,
                    micro,
                    serviceFee,
                    budgetTolerancePct,
                    factors,
                    null,
                    Map.of());
        }

        Norm withBudgetTolerance(BigDecimal tolerancePct) {
            return new Norm(
                    mealPrice,
                    kcal,
                    proteinPct,
                    lipidPct,
                    glucidPct,
                    animalProteinG,
                    plantProteinG,
                    animalLipidG,
                    plantLipidG,
                    glucidG,
                    sessionKcalPct,
                    dailyKcalNeed,
                    micro,
                    serviceFee,
                    tolerancePct,
                    factors,
                    applied,
                    sessionPrice);
        }

        Norm withFactors(EnergyFactors energyFactors) {
            return new Norm(
                    mealPrice,
                    kcal,
                    proteinPct,
                    lipidPct,
                    glucidPct,
                    animalProteinG,
                    plantProteinG,
                    animalLipidG,
                    plantLipidG,
                    glucidG,
                    sessionKcalPct,
                    dailyKcalNeed,
                    micro,
                    serviceFee,
                    budgetTolerancePct,
                    energyFactors,
                    applied,
                    sessionPrice);
        }

        Norm withApplied(Applied appliedStructure) {
            return new Norm(
                    mealPrice,
                    kcal,
                    proteinPct,
                    lipidPct,
                    glucidPct,
                    animalProteinG,
                    plantProteinG,
                    animalLipidG,
                    plantLipidG,
                    glucidG,
                    sessionKcalPct,
                    dailyKcalNeed,
                    micro,
                    serviceFee,
                    budgetTolerancePct,
                    factors,
                    appliedStructure,
                    sessionPrice);
        }

        /** Chưa có phí dịch vụ (= 0). */
        Norm(
                BigDecimal mealPrice,
                Range kcal,
                Range proteinPct,
                Range lipidPct,
                Range glucidPct,
                Range animalProteinG,
                Range plantProteinG,
                Range animalLipidG,
                Range plantLipidG,
                Range glucidG,
                Map<MealSession, Range> sessionKcalPct,
                BigDecimal dailyKcalNeed,
                Map<Micronutrient, Range> micro) {
            this(
                    mealPrice,
                    kcal,
                    proteinPct,
                    lipidPct,
                    glucidPct,
                    animalProteinG,
                    plantProteinG,
                    animalLipidG,
                    plantLipidG,
                    glucidG,
                    sessionKcalPct,
                    dailyKcalNeed,
                    micro,
                    BigDecimal.ZERO);
        }

        /** NUT-19: ngân sách thực phẩm/trẻ/ngày = giá suất − phí dịch vụ; null khi chưa có giá suất. */
        BigDecimal foodBudget() {
            if (mealPrice == null) {
                return null;
            }
            return serviceFee == null ? mealPrice : mealPrice.subtract(serviceFee);
        }

        Norm withSessionPrices(Map<MealSession, BigDecimal> prices) {
            return new Norm(
                    mealPrice,
                    kcal,
                    proteinPct,
                    lipidPct,
                    glucidPct,
                    animalProteinG,
                    plantProteinG,
                    animalLipidG,
                    plantLipidG,
                    glucidG,
                    sessionKcalPct,
                    dailyKcalNeed,
                    micro,
                    serviceFee,
                    budgetTolerancePct,
                    factors,
                    applied,
                    prices);
        }

        /**
         * NUT-38: chỉ chấm các bữa đã chọn trong số bữa được phục vụ. Định mức lượng (kcal, gam, vi chất) nhân tỷ lệ
         * năng lượng các bữa đã chọn trên các bữa phục vụ (giữa khoảng % bữa); giá suất = tổng giá bữa đã chọn, phí
         * dịch vụ chia theo giá bữa. Chưa có giá bữa thì giá suất, phí cùng nhân tỷ lệ năng lượng. Thiếu % bữa ⇒ giữ
         * nguyên định mức cả ngày.
         */
        Norm forSessions(Collection<MealSession> served, Collection<MealSession> selected) {
            List<MealSession> chosen =
                    served.stream().filter(selected::contains).toList();
            BigDecimal all = pctMid(served);
            BigDecimal part = pctMid(chosen);
            if (chosen.size() == served.size() || all == null || part == null || all.signum() == 0) {
                return this;
            }
            BigDecimal factor = part.divide(all, 6, RoundingMode.HALF_UP);
            BigDecimal price = mealPrice;
            BigDecimal fee = serviceFee;
            BigDecimal allPrice = priceOf(served);
            if (allPrice != null && mealPrice != null) {
                price = priceOf(chosen);
                fee = serviceFee == null || allPrice.signum() == 0
                        ? serviceFee
                        : serviceFee.multiply(price).divide(allPrice, 0, RoundingMode.HALF_UP);
            } else {
                price = scale(mealPrice, factor, 0);
                fee = scale(serviceFee, factor, 0);
            }
            Map<Micronutrient, Range> scaledMicro = new EnumMap<>(Micronutrient.class);
            micro.forEach((nutrient, range) -> scaledMicro.put(nutrient, range.scaled(factor)));
            return new Norm(
                    price,
                    kcal.scaled(factor),
                    proteinPct,
                    lipidPct,
                    glucidPct,
                    animalProteinG.scaled(factor),
                    plantProteinG.scaled(factor),
                    animalLipidG.scaled(factor),
                    plantLipidG.scaled(factor),
                    glucidG.scaled(factor),
                    sessionKcalPct,
                    dailyKcalNeed,
                    scaledMicro,
                    fee,
                    budgetTolerancePct,
                    factors,
                    applied,
                    sessionPrice);
        }

        private BigDecimal pctMid(Collection<MealSession> sessions) {
            BigDecimal sum = BigDecimal.ZERO;
            for (MealSession session : sessions) {
                Range range = sessionKcalPct == null ? Range.NONE : sessionKcalPct.getOrDefault(session, Range.NONE);
                if (!range.set()) {
                    return null;
                }
                sum = sum.add(mid(range.min(), range.max()));
            }
            return sum;
        }

        /** Tổng giá các bữa; chưa nhập giá bữa nào ⇒ null (dùng giá suất cả ngày). */
        private BigDecimal priceOf(Collection<MealSession> sessions) {
            if (sessionPrice == null || sessionPrice.isEmpty()) {
                return null;
            }
            return sessions.stream()
                    .map(s -> sessionPrice.getOrDefault(s, BigDecimal.ZERO))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        /** Chưa đặt định mức vi chất nào. */
        Norm(
                BigDecimal mealPrice,
                Range kcal,
                Range proteinPct,
                Range lipidPct,
                Range glucidPct,
                Range animalProteinG,
                Range plantProteinG,
                Range animalLipidG,
                Range plantLipidG,
                Range glucidG,
                Map<MealSession, Range> sessionKcalPct,
                BigDecimal dailyKcalNeed) {
            this(
                    mealPrice,
                    kcal,
                    proteinPct,
                    lipidPct,
                    glucidPct,
                    animalProteinG,
                    plantProteinG,
                    animalLipidG,
                    plantLipidG,
                    glucidG,
                    sessionKcalPct,
                    dailyKcalNeed,
                    Map.of());
        }
    }

    record ItemPlan(MealSession session, MenuBlock block, Long dishId) {}

    record DayPlan(LocalDate date, boolean off, List<ItemPlan> items) {}

    record Result(List<Evaluation> evaluations, List<Issue> issues) {
        boolean publishable() {
            return issues.stream().noneMatch(i -> BLOCKING.equals(i.severity()));
        }
    }

    /** Bộ đếm 8 chỉ số; thứ tự như FE: kcal, protein, lipid, glucid, đạm/béo động vật/thực vật. */
    private static final class Acc {
        BigDecimal kcal = BigDecimal.ZERO;
        BigDecimal protein = BigDecimal.ZERO;
        BigDecimal lipid = BigDecimal.ZERO;
        BigDecimal glucid = BigDecimal.ZERO;
        BigDecimal animalProtein = BigDecimal.ZERO;
        BigDecimal plantProtein = BigDecimal.ZERO;
        BigDecimal animalLipid = BigDecimal.ZERO;
        BigDecimal plantLipid = BigDecimal.ZERO;
        // NUT-26: null = có thực phẩm chưa có số liệu vi chất đó
        final Map<Micronutrient, BigDecimal> micro = new EnumMap<>(Micronutrient.class);

        Acc() {
            for (Micronutrient nutrient : Micronutrient.values()) {
                micro.put(nutrient, BigDecimal.ZERO);
            }
        }

        void add(Acc other) {
            kcal = kcal.add(other.kcal);
            protein = protein.add(other.protein);
            lipid = lipid.add(other.lipid);
            glucid = glucid.add(other.glucid);
            animalProtein = animalProtein.add(other.animalProtein);
            plantProtein = plantProtein.add(other.plantProtein);
            animalLipid = animalLipid.add(other.animalLipid);
            plantLipid = plantLipid.add(other.plantLipid);
            for (Micronutrient nutrient : Micronutrient.values()) {
                BigDecimal mine = micro.get(nutrient);
                BigDecimal theirs = other.micro.get(nutrient);
                micro.put(nutrient, mine == null || theirs == null ? null : mine.add(theirs));
            }
        }

        Acc rounded() {
            Acc r = new Acc();
            r.kcal = round1(kcal);
            r.protein = round1(protein);
            r.lipid = round1(lipid);
            r.glucid = round1(glucid);
            r.animalProtein = round1(animalProtein);
            r.plantProtein = round1(plantProtein);
            r.animalLipid = round1(animalLipid);
            r.plantLipid = round1(plantLipid);
            micro.forEach((nutrient, value) -> r.micro.put(nutrient, value == null ? null : round2(value)));
            return r;
        }

        NutritionTotals toTotals() {
            return new NutritionTotals(
                    kcal,
                    protein,
                    lipid,
                    glucid,
                    animalProtein,
                    plantProtein,
                    animalLipid,
                    plantLipid,
                    micro.get(Micronutrient.CALCIUM),
                    micro.get(Micronutrient.PHOSPHORUS),
                    micro.get(Micronutrient.IRON),
                    micro.get(Micronutrient.VITAMIN_A),
                    micro.get(Micronutrient.VITAMIN_B1),
                    micro.get(Micronutrient.VITAMIN_B2),
                    micro.get(Micronutrient.VITAMIN_PP),
                    micro.get(Micronutrient.VITAMIN_C),
                    micro.get(Micronutrient.ZINC));
        }
    }

    private MealPlanEvaluator() {}

    static Result evaluate(
            List<DayPlan> days,
            List<AgeGroupInfo> groups,
            Map<Long, DishInfo> dishes,
            BiFunction<Long, LocalDate, Norm> normOf) {
        return evaluate(days, groups, dishes, normOf, (foodId, date) -> null);
    }

    /**
     * {@code priceOf}: giá đơn vị mua của thực phẩm tại ngày thực đơn (NUT-27); trả null ⇒ dùng
     * {@link FoodInfo#unitPrice()}.
     */
    /**
     * NUT-38: {@code only} = bữa được chọn để chấm (null/trống = mọi bữa nhóm tuổi được phục vụ); định mức thu theo các
     * bữa đã chọn ({@link Norm#forSessions}).
     */
    static Result evaluate(
            List<DayPlan> days,
            List<AgeGroupInfo> groups,
            Map<Long, DishInfo> dishes,
            BiFunction<Long, LocalDate, Norm> normOf,
            BiFunction<Long, LocalDate, BigDecimal> priceOf,
            Collection<MealSession> only) {
        if (only == null || only.isEmpty()) {
            return evaluate(days, groups, dishes, normOf, priceOf);
        }
        Map<Long, List<MealSession>> served =
                groups.stream().collect(Collectors.toMap(AgeGroupInfo::id, AgeGroupInfo::sessions));
        List<AgeGroupInfo> chosen = groups.stream()
                .map(g -> new AgeGroupInfo(
                        g.id(),
                        g.name(),
                        g.block(),
                        g.sessions().stream().filter(only::contains).toList()))
                .toList();
        BiFunction<Long, LocalDate, Norm> chosenNorm = (groupId, date) -> {
            Norm norm = normOf.apply(groupId, date);
            return norm == null ? null : norm.forSessions(served.get(groupId), only);
        };
        return evaluate(days, chosen, dishes, chosenNorm, priceOf);
    }

    static Result evaluate(
            List<DayPlan> days,
            List<AgeGroupInfo> groups,
            Map<Long, DishInfo> dishes,
            BiFunction<Long, LocalDate, Norm> normOf,
            BiFunction<Long, LocalDate, BigDecimal> priceOf) {
        List<Evaluation> evaluations = new ArrayList<>();
        List<Issue> issues = new ArrayList<>();
        Map<Long, LocalDate> normMissing = new LinkedHashMap<>();
        for (DayPlan day : days) {
            if (day.off()) {
                continue;
            }
            missingSessions(day, groups, issues);
            for (AgeGroupInfo group : groups) {
                Evaluation evaluation =
                        evaluateGroup(day, group, dishes, normOf.apply(group.id(), day.date()), priceOf);
                evaluations.add(evaluation);
                groupIssues(day.date(), group, evaluation, issues, normMissing);
            }
            allergens(day, dishes, issues);
        }
        normMissing.forEach((groupId, date) -> issues.add(new Issue(
                BLOCKING,
                "NORM_NOT_SET",
                date,
                groupId,
                null,
                null,
                nameOf(groups, groupId) + ": chưa đặt định mức năng lượng và cơ cấu đạm, béo, bột đường"
                        + " (Danh mục & thiết lập › Cấu hình nhóm tuổi)")));
        repeatedMainDishes(days, dishes, issues);
        issues.sort(Comparator.comparingInt((Issue i) -> severityOrder(i.severity()))
                .thenComparing(Issue::date, Comparator.nullsFirst(Comparator.naturalOrder())));
        return new Result(evaluations, issues);
    }

    // NUT-08: mỗi bữa khối phục vụ phải có món
    private static void missingSessions(DayPlan day, List<AgeGroupInfo> groups, List<Issue> issues) {
        Map<MenuBlock, Set<MealSession>> served = new EnumMap<>(MenuBlock.class);
        groups.forEach(g ->
                served.computeIfAbsent(g.block(), b -> new LinkedHashSet<>()).addAll(g.sessions()));
        served.forEach((block, sessions) -> sessions.stream().sorted().forEach(session -> {
            boolean hasDish = day.items().stream().anyMatch(i -> i.block() == block && i.session() == session);
            if (!hasDish) {
                issues.add(new Issue(
                        BLOCKING,
                        NO_DISHES,
                        day.date(),
                        null,
                        block,
                        null,
                        day.date().format(DAY) + " · " + blockLabel(block) + ": bữa " + SESSION_LABELS.get(session)
                                + " chưa có món"));
            }
        }));
    }

    private static Evaluation evaluateGroup(
            DayPlan day,
            AgeGroupInfo group,
            Map<Long, DishInfo> dishes,
            Norm norm,
            BiFunction<Long, LocalDate, BigDecimal> priceOf) {
        List<ItemPlan> items = day.items().stream()
                .filter(i -> i.block() == group.block() && group.sessions().contains(i.session()))
                .toList();
        BigDecimal mealPrice = norm == null ? null : norm.mealPrice();
        BigDecimal serviceFee = norm == null || mealPrice == null ? null : norm.serviceFee();
        BigDecimal foodBudget = norm == null ? null : norm.foodBudget();
        BigDecimal tolerance = norm == null ? null : norm.budgetTolerancePct();
        if (items.isEmpty()) {
            return new Evaluation(
                    day.date(),
                    group.id(),
                    group.name(),
                    group.block(),
                    NO_DISHES,
                    new Acc().toTotals(),
                    BigDecimal.ZERO,
                    mealPrice,
                    serviceFee,
                    foodBudget,
                    List.of(),
                    List.of(),
                    NO_DISHES,
                    NO_DISHES,
                    NO_DISHES,
                    tolerance);
        }
        Acc day0 = new Acc();
        Map<MealSession, BigDecimal> sessionKcal = new EnumMap<>(MealSession.class);
        List<String> missing = new ArrayList<>();
        long cost = 0;
        boolean unpriced = false;
        for (MealSession session : MealSession.values()) {
            Acc sessionAcc = new Acc();
            for (ItemPlan item : items) {
                if (item.session() != session) {
                    continue;
                }
                DishInfo dish = dishes.get(item.dishId());
                if (dish == null) {
                    addOnce(missing, "món đã xóa");
                    continue;
                }
                List<Portion> portions = dish.byAgeGroup().getOrDefault(group.id(), List.of());
                if (portions.isEmpty()) {
                    addOnce(missing, "định lượng món " + dish.name());
                    continue;
                }
                sessionAcc.add(dishTotals(portions));
                cost += dishCost(portions, day.date(), priceOf);
                unpriced |= portions.stream().anyMatch(p -> priceFor(p.food(), day.date(), priceOf) == null);
            }
            Acc sessionRounded = sessionAcc.rounded();
            day0.add(sessionRounded);
            if (group.sessions().contains(session)) {
                sessionKcal.put(session, sessionRounded.kcal);
            }
        }
        Acc totals = day0.rounded();
        List<NormRow> rows = compareToNorm(totals, norm, !missing.isEmpty());
        List<SessionRow> sessions = compareSessions(sessionKcal, totals.kcal, norm, !missing.isEmpty());
        String status = overall(rows);
        return new Evaluation(
                day.date(),
                group.id(),
                group.name(),
                group.block(),
                status,
                totals.toTotals(),
                BigDecimal.valueOf(cost),
                mealPrice,
                serviceFee,
                foodBudget,
                rows,
                sessions,
                verdict(rows, Set.of("kcal")),
                verdict(rows, ENERGY_KEYS),
                moneyStatus(BigDecimal.valueOf(cost), foodBudget, tolerance, !missing.isEmpty() || unpriced),
                tolerance);
    }

    /** NUT-19: đạt tiền khi chi phí nằm trong ngân sách thực phẩm ± biên % trường cấu hình. */
    static String moneyStatus(BigDecimal cost, BigDecimal budget, BigDecimal tolerancePct, boolean incomplete) {
        if (budget == null) {
            return NA;
        }
        if (incomplete) {
            return INCOMPLETE;
        }
        BigDecimal margin = budget.multiply(tolerancePct == null ? DEFAULT_TOLERANCE_PCT : tolerancePct)
                .divide(HUNDRED, 4, RoundingMode.HALF_UP);
        if (cost.compareTo(budget.subtract(margin)) < 0) {
            return LOW;
        }
        return cost.compareTo(budget.add(margin)) > 0 ? HIGH : OK;
    }

    /** Giá đơn vị mua dùng để tính tiền của một thực phẩm tại ngày; null khi chưa có giá hoặc chưa có cỡ đơn vị mua. */
    private static BigDecimal priceFor(FoodInfo food, LocalDate date, BiFunction<Long, LocalDate, BigDecimal> priceOf) {
        if (food.purchaseUnitSize() == null || food.purchaseUnitSize().signum() <= 0) {
            return null;
        }
        BigDecimal dated = priceOf.apply(food.id(), date);
        return dated != null ? dated : food.unitPrice();
    }

    /** Một món cho một trẻ: dinh dưỡng trên 100 g/ml ăn được × gam/100, làm tròn 0,1 (FE {@code dishTotals}). */
    private static Acc dishTotals(List<Portion> portions) {
        Acc acc = new Acc();
        for (Portion p : portions) {
            FoodInfo f = p.food();
            BigDecimal ratio = p.grams().divide(HUNDRED, 10, RoundingMode.HALF_UP);
            acc.kcal = acc.kcal.add(f.kcal().multiply(ratio));
            acc.glucid = acc.glucid.add(f.glucid().multiply(ratio));
            BigDecimal protein = f.protein().multiply(ratio);
            BigDecimal lipid = f.lipid().multiply(ratio);
            if (f.origin() == FoodOrigin.ANIMAL) {
                acc.animalProtein = acc.animalProtein.add(protein);
                acc.animalLipid = acc.animalLipid.add(lipid);
            } else {
                acc.plantProtein = acc.plantProtein.add(protein);
                acc.plantLipid = acc.plantLipid.add(lipid);
            }
            if (p.grams().signum() > 0) {
                for (Micronutrient nutrient : Micronutrient.values()) {
                    BigDecimal value = f.micro().get(nutrient);
                    BigDecimal sum = acc.micro.get(nutrient);
                    // Đã thiếu số liệu thì giữ null, không cộng tiếp
                    acc.micro.put(nutrient, value == null || sum == null ? null : sum.add(value.multiply(ratio)));
                }
            }
        }
        Acc r = acc.rounded();
        r.protein = round1(r.animalProtein.add(r.plantProtein));
        r.lipid = round1(r.animalLipid.add(r.plantLipid));
        return r;
    }

    // Giá/trẻ = giá đơn vị mua ÷ cỡ đơn vị mua × lượng mua (gam ÷ (1 − thải bỏ%)), làm tròn đồng theo món (FE
    // dishTotals)
    private static long dishCost(
            List<Portion> portions, LocalDate date, BiFunction<Long, LocalDate, BigDecimal> priceOf) {
        BigDecimal cost = BigDecimal.ZERO;
        for (Portion p : portions) {
            FoodInfo f = p.food();
            BigDecimal price = priceFor(f, date, priceOf);
            if (price != null) {
                cost = cost.add(price.multiply(MealDemandCalculator.purchased(p.grams(), f.wastePct()))
                        .divide(f.purchaseUnitSize(), 6, RoundingMode.HALF_UP));
            }
        }
        return cost.setScale(0, RoundingMode.HALF_UP).longValue();
    }

    /**
     * 4 dòng chính (kcal + cơ cấu P:L:G) cần đủ 4 khoảng mới đánh giá được; 5 dòng gam (đạm, béo ĐV-TV, bột đường) chỉ
     * đánh giá khi đã nhập khoảng đó (NUT-24).
     */
    private static List<NormRow> compareToNorm(Acc totals, Norm norm, boolean incomplete) {
        boolean core = norm != null
                && norm.kcal().set()
                && norm.proteinPct().set()
                && norm.lipidPct().set()
                && norm.glucidPct().set();
        BigDecimal kcal = totals.kcal;
        Range kcalRange = core ? norm.kcal() : Range.NONE;
        BigDecimal kcalTarget = core ? mid(kcalRange.min(), kcalRange.max()) : null;
        List<NormRow> rows = new ArrayList<>();
        rows.add(new NormRow(
                "kcal",
                kcal,
                null,
                kcalRange.min(),
                kcalRange.max(),
                kcalTarget,
                noAttainment(kcalTarget, incomplete, kcal) ? null : percentInt(kcal, kcalTarget),
                status(core, incomplete, kcal, kcal, kcalRange.min(), kcalRange.max()),
                false));
        EnergyFactors factors = norm == null ? EnergyFactors.DEFAULT : norm.factors();
        // Mẫu số là năng lượng ba chất sinh ra, nên P% + L% + G% = 100%
        BigDecimal macroKcal = factors.protein()
                .multiply(totals.protein)
                .add(factors.lipid().multiply(totals.lipid))
                .add(factors.glucid().multiply(totals.glucid));
        rows.add(energyRow(
                        "protein",
                        totals.protein,
                        factors.protein(),
                        macroKcal,
                        kcalTarget,
                        incomplete,
                        core ? norm.proteinPct() : null)
                .withApplied(appliedOf(norm, Applied::protein)));
        rows.add(energyRow(
                        "lipid",
                        totals.lipid,
                        factors.lipid(),
                        macroKcal,
                        kcalTarget,
                        incomplete,
                        core ? norm.lipidPct() : null)
                .withApplied(appliedOf(norm, Applied::lipid)));
        rows.add(energyRow(
                        "glucid",
                        totals.glucid,
                        factors.glucid(),
                        macroKcal,
                        kcalTarget,
                        incomplete,
                        core ? norm.glucidPct() : null)
                .withApplied(appliedOf(norm, Applied::glucid)));
        rows.add(gramRow(
                "animalProteinG",
                totals.animalProtein,
                share(totals.animalProtein, totals.protein),
                kcal,
                incomplete,
                norm == null ? Range.NONE : norm.animalProteinG()));
        rows.add(gramRow(
                "plantProteinG",
                totals.plantProtein,
                share(totals.plantProtein, totals.protein),
                kcal,
                incomplete,
                norm == null ? Range.NONE : norm.plantProteinG()));
        rows.add(gramRow(
                "animalLipidG",
                totals.animalLipid,
                share(totals.animalLipid, totals.lipid),
                kcal,
                incomplete,
                norm == null ? Range.NONE : norm.animalLipidG()));
        rows.add(gramRow(
                "plantLipidG",
                totals.plantLipid,
                share(totals.plantLipid, totals.lipid),
                kcal,
                incomplete,
                norm == null ? Range.NONE : norm.plantLipidG()));
        rows.add(gramRow("glucidG", totals.glucid, null, kcal, incomplete, norm == null ? Range.NONE : norm.glucidG()));
        // NUT-37: nguồn gốc đạm, béo chấm theo chuẩn cố định, chỉ cảnh báo
        rows.add(originRow(
                "animalProteinShare",
                share(totals.animalProtein, totals.protein),
                kcal,
                incomplete,
                NutritionStandards.ANIMAL_PROTEIN_SHARE));
        rows.add(originRow(
                "animalLipidShare",
                share(totals.animalLipid, totals.lipid),
                kcal,
                incomplete,
                NutritionStandards.ANIMAL_LIPID_SHARE));
        for (Micronutrient nutrient : Micronutrient.values()) {
            rows.add(microRow(
                    nutrient,
                    totals.micro.get(nutrient),
                    incomplete,
                    norm == null ? Range.NONE : norm.micro().getOrDefault(nutrient, Range.NONE)));
        }
        return rows;
    }

    /** Dòng cơ cấu P:L:G: {@code percent} = % năng lượng; {@code pct} null khi chưa đủ 4 khoảng chính. */
    private static NormRow energyRow(
            String key,
            BigDecimal value,
            BigDecimal factor,
            BigDecimal macroKcal,
            BigDecimal kcalTarget,
            boolean incomplete,
            Range pct) {
        boolean core = pct != null;
        BigDecimal min = core ? pct.min() : null;
        BigDecimal max = core ? pct.max() : null;
        BigDecimal percent = macroKcal.signum() == 0
                ? null
                : round1(factor.multiply(value).multiply(HUNDRED).divide(macroKcal, 10, RoundingMode.HALF_UP));
        BigDecimal target = core
                ? round1(kcalTarget.multiply(mid(min, max)).divide(HUNDRED.multiply(factor), 10, RoundingMode.HALF_UP))
                : null;
        Integer attainment = noAttainment(target, incomplete, macroKcal) ? null : percentInt(value, target);
        return new NormRow(
                key,
                value,
                percent,
                min,
                max,
                target,
                attainment,
                status(core, incomplete, percent, macroKcal, min, max),
                false);
    }

    private static BigDecimal appliedOf(Norm norm, java.util.function.Function<Applied, BigDecimal> pick) {
        return norm == null || norm.applied() == null ? null : pick.apply(norm.applied());
    }

    /** Dòng gam: {@code percent} = % ĐV hoặc TV trên tổng đạm/béo (tỷ lệ cơ cấu), {@code attainment} so giữa khoảng. */
    private static NormRow gramRow(
            String key, BigDecimal value, BigDecimal share, BigDecimal kcal, boolean incomplete, Range range) {
        boolean configured = range.set();
        BigDecimal target = configured ? round1(mid(range.min(), range.max())) : null;
        return new NormRow(
                key,
                value,
                share,
                configured ? range.min() : null,
                configured ? range.max() : null,
                target,
                noAttainment(target, incomplete, kcal) ? null : percentInt(value, target),
                status(configured, incomplete, value, kcal, range.min(), range.max()),
                true);
    }

    /** Dòng nguồn gốc: {@code value} = {@code percent} = % động vật trên tổng chất. */
    private static NormRow originRow(String key, BigDecimal share, BigDecimal kcal, boolean incomplete, Range range) {
        return new NormRow(
                key,
                share,
                share,
                range.min(),
                range.max(),
                null,
                null,
                status(true, incomplete, share, kcal, range.min(), range.max()),
                true);
    }

    /** Không tính tỷ lệ đạt khi thiếu định mức, thiếu định lượng món hoặc chưa có số liệu năng lượng (không để ra 0%). */
    private static boolean noAttainment(BigDecimal target, boolean incomplete, BigDecimal kcal) {
        return target == null || target.signum() == 0 || incomplete || kcal.signum() == 0;
    }

    /**
     * NUT-26: vi chất chỉ đánh giá khi đã nhập mức tối thiểu; max trống = chỉ cần đạt tối thiểu (mục tiêu = min, không
     * có HIGH). Tổng null (thực phẩm thiếu số liệu) ⇒ INCOMPLETE.
     */
    private static NormRow microRow(Micronutrient nutrient, BigDecimal value, boolean incomplete, Range range) {
        boolean configured = range.min() != null;
        BigDecimal min = configured ? range.min() : null;
        BigDecimal max = configured ? range.max() : null;
        BigDecimal target = !configured ? null : max == null ? min : round2(mid(min, max));
        Integer attainment = target == null || value == null || target.signum() == 0 ? null : percentInt(value, target);
        String status;
        if (!configured) {
            status = NA;
        } else if (incomplete || value == null) {
            status = INCOMPLETE;
        } else if (value.compareTo(min) < 0) {
            status = LOW;
        } else {
            status = max != null && value.compareTo(max) > 0 ? HIGH : OK;
        }
        return new NormRow(nutrient.key(), value, null, min, max, target, attainment, status, true);
    }

    // NUT-25: kcal bữa ÷ nhu cầu năng lượng cả ngày của nhóm tuổi (chưa đặt nhu cầu ⇒ NA); chỉ cảnh báo, không tính vào
    // trạng thái ngày
    private static List<SessionRow> compareSessions(
            Map<MealSession, BigDecimal> sessionKcal, BigDecimal dayKcal, Norm norm, boolean incomplete) {
        List<SessionRow> rows = new ArrayList<>();
        BigDecimal need = norm == null ? null : norm.dailyKcalNeed();
        sessionKcal.forEach((session, kcal) -> {
            Range range = norm == null ? Range.NONE : norm.sessionKcalPct().getOrDefault(session, Range.NONE);
            BigDecimal percent = need == null ? null : share(kcal, need);
            boolean configured = range.set() && need != null;
            rows.add(new SessionRow(
                    session,
                    kcal,
                    percent,
                    range.set() ? range.min() : null,
                    range.set() ? range.max() : null,
                    status(configured, incomplete, percent, dayKcal, range.min(), range.max())));
        });
        return rows;
    }

    private static BigDecimal share(BigDecimal part, BigDecimal total) {
        return total.signum() == 0 ? null : round1(part.multiply(HUNDRED).divide(total, 10, RoundingMode.HALF_UP));
    }

    private static String status(
            boolean configured,
            boolean incomplete,
            BigDecimal measured,
            BigDecimal kcal,
            BigDecimal min,
            BigDecimal max) {
        if (!configured) {
            return NA;
        }
        if (incomplete || measured == null || kcal.signum() == 0) {
            return INCOMPLETE;
        }
        if (measured.compareTo(min) < 0) {
            return LOW;
        }
        return measured.compareTo(max) > 0 ? HIGH : OK;
    }

    /** Trạng thái ngày chỉ tính năng lượng và cơ cấu P:L:G; dòng gam và vi chất (NUT-26) chỉ cảnh báo. */
    private static String overall(List<NormRow> rows) {
        return verdict(rows, Set.of("kcal", "protein", "lipid", "glucid"));
    }

    /** Kết luận của một nhóm dòng: thiếu dữ liệu > chưa đặt định mức > thấp/cao > đạt. */
    private static String verdict(List<NormRow> rows, Set<String> keys) {
        List<NormRow> counted =
                rows.stream().filter(r -> keys.contains(r.key())).toList();
        if (counted.stream().anyMatch(r -> INCOMPLETE.equals(r.status()))) {
            return INCOMPLETE;
        }
        if (counted.stream().anyMatch(r -> NA.equals(r.status()))) {
            return NA;
        }
        return counted.stream()
                .map(NormRow::status)
                .filter(s -> LOW.equals(s) || HIGH.equals(s))
                .findFirst()
                .orElse(OK);
    }

    private static void groupIssues(
            LocalDate date,
            AgeGroupInfo group,
            Evaluation evaluation,
            List<Issue> issues,
            Map<Long, LocalDate> normMissing) {
        String prefix = date.format(DAY) + " · " + group.name() + ": ";
        switch (evaluation.status()) {
            case LOW, HIGH ->
                issues.add(new Issue(
                        BLOCKING,
                        "NOT_BALANCED",
                        date,
                        group.id(),
                        group.block(),
                        null,
                        prefix
                                + evaluation.rows().stream()
                                        .filter(r -> !r.optional())
                                        .filter(r -> LOW.equals(r.status()) || HIGH.equals(r.status()))
                                        .map(MealPlanEvaluator::describe)
                                        .collect(Collectors.joining("; "))));
            case INCOMPLETE ->
                issues.add(new Issue(
                        BLOCKING,
                        "INCOMPLETE_DATA",
                        date,
                        group.id(),
                        group.block(),
                        null,
                        prefix + "chưa đủ số liệu để kiểm cân đối (thiếu định lượng món cho nhóm tuổi)"));
            case NA -> normMissing.putIfAbsent(group.id(), date);
            default -> {
                // NO_DISHES đã báo theo bữa của khối; OK không có lỗi
            }
        }
        gramIssues(date, group, evaluation, prefix, issues);
        microIssues(date, group, evaluation, prefix, issues);
        moneyIssue(date, group, evaluation, prefix, issues);
        List<SessionRow> offSessions = evaluation.sessions().stream()
                .filter(r -> LOW.equals(r.status()) || HIGH.equals(r.status()))
                .toList();
        if (!offSessions.isEmpty()) {
            issues.add(new Issue(
                    WARNING,
                    "SESSION_KCAL_OFF",
                    date,
                    group.id(),
                    group.block(),
                    null,
                    prefix
                            + offSessions.stream()
                                    .map(r -> "bữa " + SESSION_LABELS.get(r.session()) + " " + plain(r.percent())
                                            + "% nhu cầu năng lượng cả ngày (định mức " + plain(r.min()) + "–"
                                            + plain(r.max()) + "%)")
                                    .collect(Collectors.joining("; "))));
        }
    }

    // Định mức gam theo chất chỉ cảnh báo: công bố chỉ xét lượng, chất (P:L:G) và tiền
    private static void gramIssues(
            LocalDate date, AgeGroupInfo group, Evaluation evaluation, String prefix, List<Issue> issues) {
        List<String> off = evaluation.rows().stream()
                .filter(r -> r.optional() && !MICRO_BY_KEY.containsKey(r.key()))
                .filter(r -> LOW.equals(r.status()) || HIGH.equals(r.status()))
                .map(MealPlanEvaluator::describe)
                .toList();
        if (!off.isEmpty()) {
            issues.add(new Issue(
                    WARNING,
                    "NUTRIENT_GRAM_OFF",
                    date,
                    group.id(),
                    group.block(),
                    null,
                    prefix + String.join("; ", off)));
        }
    }

    // NUT-19: chi phí ngoài ngân sách thực phẩm (giá suất − phí dịch vụ) ± biên cấu hình
    private static void moneyIssue(
            LocalDate date, AgeGroupInfo group, Evaluation evaluation, String prefix, List<Issue> issues) {
        boolean over = HIGH.equals(evaluation.moneyStatus());
        if (!over && !LOW.equals(evaluation.moneyStatus())) {
            return;
        }
        issues.add(new Issue(
                WARNING,
                over ? "OVER_BUDGET" : "UNDER_BUDGET",
                date,
                group.id(),
                group.block(),
                null,
                prefix + "chi phí " + plain(evaluation.cost()) + "đ/trẻ " + (over ? "vượt" : "thấp hơn")
                        + " ngân sách thực phẩm " + plain(evaluation.foodBudget()) + "đ (biên ±"
                        + plain(evaluation.budgetTolerancePct()) + "%)"));
    }

    // NUT-26: vi chất lệch định mức chỉ cảnh báo; thiếu số liệu chỉ báo thông tin, không đổi trạng thái ngày, không
    // chặn công bố
    private static void microIssues(
            LocalDate date, AgeGroupInfo group, Evaluation evaluation, String prefix, List<Issue> issues) {
        List<NormRow> micro = evaluation.rows().stream()
                .filter(r -> MICRO_BY_KEY.containsKey(r.key()))
                .toList();
        List<String> off = micro.stream()
                .filter(r -> LOW.equals(r.status()) || HIGH.equals(r.status()))
                .map(MealPlanEvaluator::describe)
                .toList();
        if (!off.isEmpty()) {
            issues.add(new Issue(
                    WARNING,
                    "MICRONUTRIENT_OFF",
                    date,
                    group.id(),
                    group.block(),
                    null,
                    prefix + String.join("; ", off)));
        }
        // Thiếu định lượng món đã được báo bằng INCOMPLETE_DATA, không lặp lại ở đây
        List<String> lacking = micro.stream()
                .filter(r -> INCOMPLETE.equals(r.status()))
                .map(r -> MICRO_BY_KEY.get(r.key()).label())
                .toList();
        if (!lacking.isEmpty() && !INCOMPLETE.equals(evaluation.status())) {
            issues.add(new Issue(
                    INFO,
                    "MICRONUTRIENT_INCOMPLETE",
                    date,
                    group.id(),
                    group.block(),
                    null,
                    prefix + "chưa đủ số liệu vi chất (" + String.join(", ", lacking)
                            + ") ở thực phẩm trong thực đơn"));
        }
    }

    private static String describe(NormRow row) {
        String direction = LOW.equals(row.status()) ? "thấp hơn" : "cao hơn";
        Micronutrient nutrient = MICRO_BY_KEY.get(row.key());
        if (nutrient != null) {
            String range =
                    row.max() == null ? "tối thiểu " + plain(row.min()) : plain(row.min()) + "–" + plain(row.max());
            return nutrient.label() + " " + direction + " định mức (" + plain(row.value()) + " " + nutrient.unit()
                    + " so với " + range + " " + nutrient.unit() + ")";
        }
        boolean energyShare = ENERGY_KEYS.contains(row.key());
        BigDecimal measured = energyShare ? row.percent() : row.value();
        String unit = energyShare || ORIGIN_KEYS.contains(row.key()) ? "%" : "kcal".equals(row.key()) ? " kcal" : " g";
        return ROW_LABELS.get(row.key()) + " " + direction + " định mức (" + plain(measured) + unit + " so với "
                + plain(row.min()) + "–" + plain(row.max()) + unit + ")";
    }

    // NUT-20: món chính lặp trong tuần cùng khối — cảnh báo, không chặn
    private static void repeatedMainDishes(List<DayPlan> days, Map<Long, DishInfo> dishes, List<Issue> issues) {
        Map<MenuBlock, Map<Long, List<LocalDate>>> seen = new EnumMap<>(MenuBlock.class);
        for (DayPlan day : days) {
            if (day.off()) {
                continue;
            }
            day.items().stream()
                    .filter(i -> dishes.containsKey(i.dishId())
                            && dishes.get(i.dishId()).type() == DishType.MAIN)
                    .forEach(i -> {
                        List<LocalDate> dates = seen.computeIfAbsent(i.block(), b -> new LinkedHashMap<>())
                                .computeIfAbsent(i.dishId(), d -> new ArrayList<>());
                        if (!dates.contains(day.date())) {
                            dates.add(day.date());
                        }
                    });
        }
        seen.forEach((block, byDish) -> byDish.forEach((dishId, dates) -> {
            if (dates.size() > 1) {
                issues.add(new Issue(
                        WARNING,
                        "DISH_REPEATED",
                        dates.get(1),
                        null,
                        block,
                        dishId,
                        blockLabel(block) + ": món chính " + dishes.get(dishId).name() + " lặp " + dates.size()
                                + " ngày trong tuần ("
                                + dates.stream().map(d -> d.format(DAY)).collect(Collectors.joining(", "))
                                + ")"));
            }
        }));
    }

    // NUT-09: chất gây dị ứng có trong ngày (số trẻ dị ứng theo chất chưa có ở BE) — chỉ thông tin
    private static void allergens(DayPlan day, Map<Long, DishInfo> dishes, List<Issue> issues) {
        Map<MenuBlock, Set<String>> byBlock = new EnumMap<>(MenuBlock.class);
        day.items().forEach(item -> {
            DishInfo dish = dishes.get(item.dishId());
            if (dish == null) {
                return;
            }
            Set<String> names = byBlock.computeIfAbsent(item.block(), b -> new LinkedHashSet<>());
            dish.byAgeGroup()
                    .values()
                    .forEach(portions ->
                            portions.forEach(p -> names.addAll(p.food().allergens())));
        });
        byBlock.forEach((block, names) -> {
            if (!names.isEmpty()) {
                issues.add(new Issue(
                        INFO,
                        "ALLERGENS",
                        day.date(),
                        null,
                        block,
                        null,
                        day.date().format(DAY) + " · " + blockLabel(block) + ": có " + String.join(", ", names)));
            }
        });
    }

    private static boolean range(BigDecimal min, BigDecimal max) {
        return min != null && max != null;
    }

    private static BigDecimal scale(BigDecimal value, BigDecimal factor, int digits) {
        return value == null ? null : value.multiply(factor).setScale(digits, RoundingMode.HALF_UP);
    }

    private static BigDecimal mid(BigDecimal min, BigDecimal max) {
        return min.add(max).divide(TWO, 10, RoundingMode.HALF_UP);
    }

    private static Integer percentInt(BigDecimal value, BigDecimal target) {
        return value.multiply(HUNDRED).divide(target, 0, RoundingMode.HALF_UP).intValue();
    }

    private static BigDecimal round1(BigDecimal value) {
        return value.setScale(1, RoundingMode.HALF_UP);
    }

    // Vi chất nhỏ (B1, B2 ~0,01–0,1 mg/100 g) nên làm tròn 0,01 thay vì 0,1
    private static BigDecimal round2(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private static String plain(BigDecimal value) {
        return value == null ? "?" : value.stripTrailingZeros().toPlainString();
    }

    private static void addOnce(List<String> list, String value) {
        if (!list.contains(value)) {
            list.add(value);
        }
    }

    private static String blockLabel(MenuBlock block) {
        return block == MenuBlock.NURSERY ? "Nhà trẻ" : "Mẫu giáo";
    }

    private static String nameOf(List<AgeGroupInfo> groups, Long groupId) {
        return groups.stream()
                .filter(g -> g.id().equals(groupId))
                .map(AgeGroupInfo::name)
                .findFirst()
                .orElse("Nhóm tuổi");
    }

    private static int severityOrder(String severity) {
        return switch (severity) {
            case BLOCKING -> 0;
            case WARNING -> 1;
            default -> 2;
        };
    }
}
