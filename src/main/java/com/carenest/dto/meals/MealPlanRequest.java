package com.carenest.dto.meals;

import com.carenest.utils.enums.MealSession;
import com.carenest.utils.enums.MenuBlock;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

/** Ghi đè cả lưới kế hoạch tuần nháp: ngày × bữa × khối → món (NUT-13). */
public record MealPlanRequest(@NotNull @Valid List<DayInput> days) {

    public record DayInput(
            @NotNull LocalDate date,
            // Chọn nghỉ thêm: bỏ hết món của ngày
            boolean off,
            @NotNull @Valid List<ItemInput> items,
            // Lý do nghỉ thêm; bỏ qua khi ngày không nghỉ
            @Size(max = 200) String note) {

        public DayInput(LocalDate date, boolean off, List<ItemInput> items) {
            this(date, off, items, null);
        }
    }

    public record ItemInput(
            @NotNull MealSession session,
            @NotNull MenuBlock block,
            @NotNull Long dishId) {}
}
