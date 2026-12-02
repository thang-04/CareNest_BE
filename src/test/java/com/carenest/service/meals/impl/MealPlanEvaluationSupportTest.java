package com.carenest.service.meals.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.carenest.config.NutritionConversionProperties;
import com.carenest.entity.meals.AgeGroupMealConfig;
import com.carenest.service.meals.impl.MealPlanEvaluator.Norm;
import com.carenest.utils.NutritionConversion;
import com.carenest.utils.enums.MealSession;
import com.carenest.utils.enums.MenuBlock;
import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class MealPlanEvaluationSupportTest {

    private static final NutritionConversion CONVERTER = new NutritionConversion(new NutritionConversionProperties(
            new BigDecimal("4.1"),
            new BigDecimal("9.3"),
            new BigDecimal("4.1"),
            new BigDecimal("0.60"),
            new BigDecimal("0.60")));

    @Test
    @DisplayName(
            "NUT-34: đã chọn cơ cấu áp dụng thì định mức gam là hàm lượng quy đổi tại hai mốc kcal, làm tròn 2 số lẻ")
    void gramNormsFollowConvertedContent() {
        Norm norm = MealPlanEvaluationSupport.toNorm(config("615", "726", "14", "26", "60", "99"), CONVERTER);

        // Bộ nghiệm thu NUT-27: đạm ĐV 12,60 → 14,87; đường 90,00 → 106,24 (thay định mức gam đã lưu 99)
        assertThat(norm.animalProteinG().min()).isEqualByComparingTo("12.60");
        assertThat(norm.animalProteinG().max()).isEqualByComparingTo("14.87");
        assertThat(norm.glucidG().min()).isEqualByComparingTo("90.00");
        assertThat(norm.glucidG().max()).isEqualByComparingTo("106.24");
        // Cơ cấu áp dụng đã cấu hình đi kèm định mức để màn hiển thị đúng % trường chọn
        assertThat(norm.applied().protein()).isEqualByComparingTo("14");
        assertThat(norm.applied().glucid()).isEqualByComparingTo("60");
    }

    @Test
    @DisplayName("NUT-34: chưa chọn cơ cấu áp dụng thì giữ định mức gam đã lưu")
    void gramNormsFallBackToStoredRange() {
        Norm norm = MealPlanEvaluationSupport.toNorm(config("615", "726", null, null, null, "11"), CONVERTER);

        assertThat(norm.animalProteinG().min()).isEqualByComparingTo("11");
    }

    @Test
    @DisplayName("NUT-37: bữa chưa nhập % năng lượng thì dùng mặc định theo khối; đã nhập thì giữ số của trường")
    void sessionSharesFallBackToBlockDefaults() {
        AgeGroupMealConfig config = config("615", "726", null, null, null, "11");
        ReflectionTestUtils.setField(config, "lunchKcalPctMin", new BigDecimal("28"));
        ReflectionTestUtils.setField(config, "lunchKcalPctMax", new BigDecimal("33"));

        Norm nursery = MealPlanEvaluationSupport.toNorm(config, CONVERTER, MenuBlock.NURSERY);
        Norm kindergarten = MealPlanEvaluationSupport.toNorm(config, CONVERTER, MenuBlock.KINDERGARTEN);

        assertThat(nursery.sessionKcalPct().get(MealSession.MORNING).min()).isEqualByComparingTo("5");
        assertThat(nursery.sessionKcalPct().get(MealSession.LUNCH).min()).isEqualByComparingTo("28");
        assertThat(nursery.sessionKcalPct().get(MealSession.AFTERNOON).max()).isEqualByComparingTo("30");
        assertThat(kindergarten.sessionKcalPct().get(MealSession.AFTERNOON).min())
                .isEqualByComparingTo("15");
        assertThat(kindergarten.sessionKcalPct().get(MealSession.MORNING).set()).isFalse();
    }

    @Test
    @DisplayName("NUT-38: giá bữa đã nhập đi kèm định mức để chấm tiền theo bữa")
    void sessionPricesAreCarried() {
        AgeGroupMealConfig config = config("615", "726", null, null, null, "11");
        config.changeSessionPrices(null, new BigDecimal("22000"), new BigDecimal("8000"));

        Norm norm = MealPlanEvaluationSupport.toNorm(config, CONVERTER, MenuBlock.KINDERGARTEN);

        assertThat(norm.sessionPrice())
                .containsOnlyKeys(MealSession.LUNCH, MealSession.AFTERNOON)
                .containsEntry(MealSession.LUNCH, new BigDecimal("22000"));
    }

    private static AgeGroupMealConfig config(
            String kcalMin, String kcalMax, String protein, String lipid, String glucid, String animalProteinGMin) {
        AgeGroupMealConfig config = AgeGroupMealConfig.create(4L, 3L);
        ReflectionTestUtils.setField(config, "kcalMin", new BigDecimal(kcalMin));
        ReflectionTestUtils.setField(config, "kcalMax", new BigDecimal(kcalMax));
        ReflectionTestUtils.setField(config, "animalProteinGMin", new BigDecimal(animalProteinGMin));
        ReflectionTestUtils.setField(config, "appliedProteinPct", protein == null ? null : new BigDecimal(protein));
        ReflectionTestUtils.setField(config, "appliedLipidPct", lipid == null ? null : new BigDecimal(lipid));
        ReflectionTestUtils.setField(config, "appliedGlucidPct", glucid == null ? null : new BigDecimal(glucid));
        return config;
    }
}
