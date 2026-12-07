package com.carenest.entity.meals;

/**
 * Sĩ số một nhóm tuổi của bản dự trù: số đang học đầu kỳ (tham chiếu) và số dự kiến để tính suất. Không lưu bảng riêng
 * (bỏ ở V247): tính lại khi đọc từ bản cân đối khẩu phần lần 1 của các ngày trong kỳ (NUT-07).
 */
public record FreshForecastCount(Long ageGroupId, int enrolledCount, int expectedCount) {

    public static FreshForecastCount of(Long ageGroupId, int enrolledCount, int expectedCount) {
        return new FreshForecastCount(ageGroupId, enrolledCount, expectedCount);
    }
}
