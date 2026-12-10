package com.carenest.entity.meals;

import java.time.LocalDate;
import java.util.List;
import lombok.Getter;

/**
 * Một ngày của kế hoạch tuần, ghép từ món của ngày ở {@code meal_plan_items}. Ngày không có món = ngày nghỉ (không phục
 * vụ bữa, không kiểm cân đối, không trừ kho): ngày nghỉ theo lịch trường không được xếp món, ngày nghỉ thêm là ngày người
 * lập thực đơn bỏ hết món. {@code note}: lý do ngày nghỉ thêm người lập thực đơn ghi; null khi ngày học hoặc chưa ghi.
 */
@Getter
public class MealPlanDay {

    private final LocalDate menuDate;
    private final List<MealPlanItem> items;
    private final String note;

    private MealPlanDay(LocalDate menuDate, List<MealPlanItem> items, String note) {
        this.menuDate = menuDate;
        this.items = List.copyOf(items);
        // Ngày có món là ngày học: không giữ lý do nghỉ
        this.note = items.isEmpty() && note != null && !note.isBlank() ? note.strip() : null;
    }

    public static MealPlanDay of(LocalDate menuDate, List<MealPlanItem> items) {
        return new MealPlanDay(menuDate, items, null);
    }

    public static MealPlanDay of(LocalDate menuDate, List<MealPlanItem> items, String note) {
        return new MealPlanDay(menuDate, items, note);
    }

    public boolean isOff() {
        return items.isEmpty();
    }
}
