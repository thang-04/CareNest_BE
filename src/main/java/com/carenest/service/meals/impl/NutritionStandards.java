package com.carenest.service.meals.impl;

import com.carenest.service.meals.impl.MealPlanEvaluator.Range;
import com.carenest.utils.enums.MealSession;
import com.carenest.utils.enums.MenuBlock;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;

/**
 * NUT-37: chuẩn cố định khi chấm khẩu phần — tỷ lệ năng lượng từng bữa mặc định theo khối (PHT vẫn sửa được ở định mức)
 * và tỷ lệ nguồn gốc động vật của đạm, béo.
 */
final class NutritionStandards {

    /** Đạm động vật ≥ 60% tổng đạm. */
    static final Range ANIMAL_PROTEIN_SHARE = new Range(BigDecimal.valueOf(60), BigDecimal.valueOf(100));
    /** Béo động vật : thực vật ≈ 70 : 30, đạt khi béo động vật 60–80% (chốt 02/12/2026). */
    static final Range ANIMAL_LIPID_SHARE = new Range(BigDecimal.valueOf(60), BigDecimal.valueOf(80));

    private static final Map<MenuBlock, Map<MealSession, Range>> SESSION_KCAL_PCT = new EnumMap<>(MenuBlock.class);

    static {
        // Nhà trẻ: 2 bữa chính + 1 bữa phụ; mẫu giáo: 1 bữa chính + 1 bữa phụ (bữa phụ mẫu giáo = bữa chiều)
        Map<MealSession, Range> nursery = new EnumMap<>(MealSession.class);
        nursery.put(MealSession.MORNING, range(5, 10));
        nursery.put(MealSession.LUNCH, range(30, 35));
        nursery.put(MealSession.AFTERNOON, range(25, 30));
        Map<MealSession, Range> kindergarten = new EnumMap<>(MealSession.class);
        kindergarten.put(MealSession.LUNCH, range(30, 35));
        kindergarten.put(MealSession.AFTERNOON, range(15, 25));
        SESSION_KCAL_PCT.put(MenuBlock.NURSERY, Map.copyOf(nursery));
        SESSION_KCAL_PCT.put(MenuBlock.KINDERGARTEN, Map.copyOf(kindergarten));
    }

    private NutritionStandards() {}

    /** Khoảng % năng lượng mặc định của bữa theo khối; khối không có mặc định cho bữa đó ⇒ {@link Range#NONE}. */
    static Range defaultSessionKcalPct(MenuBlock block, MealSession session) {
        return SESSION_KCAL_PCT.getOrDefault(block, Map.of()).getOrDefault(session, Range.NONE);
    }

    /** Các bữa có khoảng mặc định của khối, theo thứ tự bữa trong ngày. */
    static Map<MealSession, Range> defaultSessionKcalPcts(MenuBlock block) {
        return block == null ? Map.of() : SESSION_KCAL_PCT.getOrDefault(block, Map.of());
    }

    private static Range range(int min, int max) {
        return new Range(BigDecimal.valueOf(min), BigDecimal.valueOf(max));
    }
}
