package com.carenest.dto.meals;

import com.carenest.utils.enums.MealSession;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** {@code editable} = chưa tới ngày hiệu lực; bản đã hiệu lực chỉ đọc. */
public record AgeGroupMealConfigResponse(
        Long id,
        Long ageGroupId,
        LocalDate effectiveFrom,
        BigDecimal mealPrice,
        BigDecimal serviceFee,
        BigDecimal kcalMin,
        BigDecimal kcalMax,
        BigDecimal proteinPctMin,
        BigDecimal proteinPctMax,
        BigDecimal lipidPctMin,
        BigDecimal lipidPctMax,
        BigDecimal glucidPctMin,
        BigDecimal glucidPctMax,
        BigDecimal animalProteinGMin,
        BigDecimal animalProteinGMax,
        BigDecimal plantProteinGMin,
        BigDecimal plantProteinGMax,
        BigDecimal animalLipidGMin,
        BigDecimal animalLipidGMax,
        BigDecimal plantLipidGMin,
        BigDecimal plantLipidGMax,
        BigDecimal glucidGMin,
        BigDecimal glucidGMax,
        BigDecimal morningKcalPctMin,
        BigDecimal morningKcalPctMax,
        BigDecimal lunchKcalPctMin,
        BigDecimal lunchKcalPctMax,
        BigDecimal afternoonKcalPctMin,
        BigDecimal afternoonKcalPctMax,
        BigDecimal dailyKcalMin,
        BigDecimal dailyKcalMax,
        BigDecimal calciumMin,
        BigDecimal calciumMax,
        BigDecimal phosphorusMin,
        BigDecimal phosphorusMax,
        BigDecimal ironMin,
        BigDecimal ironMax,
        BigDecimal vitaminAMin,
        BigDecimal vitaminAMax,
        BigDecimal vitaminB1Min,
        BigDecimal vitaminB1Max,
        BigDecimal vitaminB2Min,
        BigDecimal vitaminB2Max,
        BigDecimal vitaminPpMin,
        BigDecimal vitaminPpMax,
        BigDecimal vitaminCMin,
        BigDecimal vitaminCMax,
        BigDecimal zincMin,
        BigDecimal zincMax,
        BigDecimal appliedProteinPct,
        BigDecimal appliedLipidPct,
        BigDecimal appliedGlucidPct,
        NutritionConversionResponse conversion,
        String normBasis,
        boolean editable,
        BigDecimal budgetTolerancePct,
        BigDecimal morningPrice,
        BigDecimal lunchPrice,
        BigDecimal afternoonPrice,
        List<SessionKcalDefault> sessionKcalDefaults) {

    /** NUT-37: khoảng % năng lượng mặc định của bữa theo khối, dùng khi định mức để trống bữa đó. */
    public record SessionKcalDefault(MealSession session, BigDecimal min, BigDecimal max) {}
}
