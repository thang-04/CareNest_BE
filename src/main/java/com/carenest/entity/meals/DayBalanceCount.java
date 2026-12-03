package com.carenest.entity.meals;

/**
 * Số trẻ của một nhóm tuổi ở một điểm trường trong bản cân đối. Lưu trong cột jsonb {@code day_balances.counts} vì
 * là bản chụp lúc lưu, luôn đọc/ghi cùng phiếu cân đối.
 */
public record DayBalanceCount(Long campusId, Long ageGroupId, int children) {}
