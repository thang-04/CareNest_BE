package com.carenest.dto.meals;

import com.carenest.utils.enums.DishType;
import com.carenest.utils.enums.MealSession;
import com.carenest.utils.enums.MenuBlock;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Kế hoạch tuần kèm kết quả kiểm tự động. {@code status}: NONE (chưa lập), DRAFT, PUBLISHED. {@code evaluations}: mỗi
 * ngày phục vụ × nhóm tuổi có lớp; {@code issues}: BLOCKING chặn công bố (NUT-08), WARNING/INFO chỉ báo.
 */
public record MealPlanResponse(
        Long id,
        LocalDate weekStart,
        String status,
        Instant publishedAt,
        Long publishedBy,
        boolean canEdit,
        boolean canPublish,
        boolean publishable,
        List<Block> blocks,
        List<Day> days,
        List<Evaluation> evaluations,
        List<Issue> issues,
        long revisionCount) {

    /** Khối: bữa phục vụ (hợp bữa các nhóm tuổi của khối) và nhóm tuổi thuộc khối. */
    public record Block(MenuBlock block, List<MealSession> sessions, List<Long> ageGroupIds) {}

    /**
     * {@code canAmend}: tuần đã công bố và người xem sửa ngoại lệ được ngày này (NUT-08, P-39). {@code note}: lý do ngày
     * nghỉ thêm; null khi ngày học hoặc chưa ghi.
     */
    public record Day(LocalDate date, boolean off, List<Item> items, boolean canAmend, String note) {}

    public record Item(MealSession session, MenuBlock block, Long dishId, String dishName, DishType dishType) {}

    /**
     * {@code status}: OK, LOW, HIGH, NA (chưa đặt định mức), INCOMPLETE (thiếu số liệu), NO_DISHES — xét năng lượng và
     * cơ cấu P:L:G. {@code cost} đồng/trẻ; {@code foodBudget} = {@code mealPrice} − {@code serviceFee} (NUT-19), null khi
     * chưa có giá suất. Ba kết luận cùng bộ trạng thái: {@code quantityStatus} (lượng, kcal), {@code qualityStatus}
     * (chất, P:L:G), {@code moneyStatus} (tiền trong {@code foodBudget} ± {@code budgetTolerancePct}%).
     */
    public record Evaluation(
            LocalDate date,
            Long ageGroupId,
            String ageGroupName,
            MenuBlock block,
            String status,
            NutritionTotals totals,
            BigDecimal cost,
            BigDecimal mealPrice,
            BigDecimal serviceFee,
            BigDecimal foodBudget,
            List<NormRow> rows,
            List<SessionRow> sessions,
            String quantityStatus,
            String qualityStatus,
            String moneyStatus,
            BigDecimal budgetTolerancePct) {}

    /** Vi chất (NUT-26) là null khi có thực phẩm trong thực đơn chưa có số liệu vi chất đó ⇒ chưa đủ dữ liệu. */
    public record NutritionTotals(
            BigDecimal kcal,
            BigDecimal protein,
            BigDecimal lipid,
            BigDecimal glucid,
            BigDecimal animalProtein,
            BigDecimal plantProtein,
            BigDecimal animalLipid,
            BigDecimal plantLipid,
            BigDecimal calcium,
            BigDecimal phosphorus,
            BigDecimal iron,
            BigDecimal vitaminA,
            BigDecimal vitaminB1,
            BigDecimal vitaminB2,
            BigDecimal vitaminPp,
            BigDecimal vitaminC,
            BigDecimal zinc) {}

    /**
     * Một chỉ số so định mức (NUT-24). {@code key}: kcal; protein, lipid, glucid (cơ cấu P:L:G — {@code value} gam,
     * {@code percent} % năng lượng, min/max %); animalProteinG, plantProteinG, animalLipidG, plantLipidG, glucidG
     * ({@code value} và min/max gam, {@code percent} % ĐV hoặc TV trên tổng đạm/béo). {@code attainment} % đạt =
     * thực tế / giữa khoảng; {@code optional} = dòng gam, chưa đặt thì không tính vào trạng thái ngày. Vi chất (NUT-26):
     * {@code key} = calcium, phosphorus, iron, zinc, vitaminA, vitaminB1, vitaminB2, vitaminPp, vitaminC; {@code value} và min/max
     * theo mg (vitamin A: µg) mỗi trẻ mỗi ngày, {@code percent} null, max null = chỉ cần đạt tối thiểu (khi đó mục tiêu =
     * min), {@code optional} = true, không tính vào trạng thái ngày (chỉ cảnh báo).
     */
    public record NormRow(
            String key,
            BigDecimal value,
            BigDecimal percent,
            BigDecimal min,
            BigDecimal max,
            BigDecimal target,
            Integer attainment,
            String status,
            boolean optional,
            BigDecimal applied) {

        public NormRow(
                String key,
                BigDecimal value,
                BigDecimal percent,
                BigDecimal min,
                BigDecimal max,
                BigDecimal target,
                Integer attainment,
                String status,
                boolean optional) {
            this(key, value, percent, min, max, target, attainment, status, optional, null);
        }

        /** Cơ cấu áp dụng P:L:G (% năng lượng) trường đã cấu hình cho dòng đạm, béo, bột đường (NUT-28); null = chưa chọn. */
        public NormRow withApplied(BigDecimal appliedPct) {
            return new NormRow(key, value, percent, min, max, target, attainment, status, optional, appliedPct);
        }
    }

    /**
     * Năng lượng một bữa nhóm tuổi được phục vụ so tỷ lệ % nhu cầu năng lượng cả ngày định mức (NUT-25, {@code percent} = kcal bữa ÷ nhu cầu cả ngày); {@code status} như
     * {@link NormRow}, NA khi chưa đặt tỷ lệ bữa đó.
     */
    public record SessionRow(
            MealSession session, BigDecimal kcal, BigDecimal percent, BigDecimal min, BigDecimal max, String status) {}

    public record Issue(
            String severity,
            String code,
            LocalDate date,
            Long ageGroupId,
            MenuBlock block,
            Long dishId,
            String message) {}
}
