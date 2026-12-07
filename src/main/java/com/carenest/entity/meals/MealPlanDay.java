package com.carenest.entity.meals;

import java.time.LocalDate;
import java.util.List;
import lombok.Getter;

/**
 * Một ngày của kế hoạch tuần, ghép từ món của ngày ở {@code meal_plan_items}. Ngày không có món = ngày nghỉ (không phục
 * vụ bữa, không kiểm cân đối, không trừ kho): ngày nghỉ theo lịch trường không được xếp món, ngày nghỉ thêm là ngày người
 * lập thực đơn bỏ hết món.
 */
@Getter
public class MealPlanDay {

    private final LocalDate menuDate;
    private final List<MealPlanItem> items;

    private MealPlanDay(LocalDate menuDate, List<MealPlanItem> items) {
        this.menuDate = menuDate;
        this.items = List.copyOf(items);
    }

    public static MealPlanDay of(LocalDate menuDate, List<MealPlanItem> items) {
        return new MealPlanDay(menuDate, items);
    }

    public boolean isOff() {
        return items.isEmpty();
    }
}
