package com.carenest.entity.meals;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * Một món của mẫu lưu (Mẫu 5): khối lượng hoặc thể tích mẫu (gam/ml), dụng cụ chứa, nhiệt độ bảo quản. Chuỗi tự do
 * vì bếp ghi theo thói quen ("100 g", "hộp nhựa có nắp", "2–8 °C"); rỗng khi chưa ghi.
 */
@Embeddable
public record FoodSampleDishDetail(
        @Column(name = "dish_id", nullable = false) Long dishId,

        @Column(name = "weight", nullable = false, length = 50)
        String weight,

        @Column(name = "container", nullable = false, length = 100)
        String container,

        @Column(name = "temperature", nullable = false, length = 50)
        String temperature) {

    public static FoodSampleDishDetail empty(Long dishId) {
        return new FoodSampleDishDetail(dishId, "", "", "");
    }
}
