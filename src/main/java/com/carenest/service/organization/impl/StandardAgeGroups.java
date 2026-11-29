package com.carenest.service.organization.impl;

import com.carenest.dto.organization.AgeGroupDetailResponse;
import com.carenest.utils.enums.MealSession;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Sáu nhóm tuổi chuẩn (SCH-01, V176). Giữ trong mã vì bảng age_groups còn mang cấu hình của năm đang hoạt động nên có
 * thể khác chuẩn.
 */
final class StandardAgeGroups {

    // Nhà trẻ là trẻ dưới 36 tháng; từ 36 tháng là mẫu giáo
    private static final int NURSERY_BELOW_MONTHS = 36;

    record Standard(String name, String shortName, int ageFromMonths, int ageToMonths, int maxClassSize) {

        boolean nursery() {
            return ageFromMonths < NURSERY_BELOW_MONTHS;
        }
    }

    private static final Map<String, Standard> BY_CODE = Map.of(
            "ag-0", new Standard("Nhóm trẻ 3–12 tháng", "3–12 tháng", 3, 13, 15),
            "ag-1", new Standard("Nhóm trẻ 13–24 tháng", "13–24 tháng", 13, 25, 20),
            "ag-2", new Standard("Nhóm trẻ 25–36 tháng", "25–36 tháng", 25, 36, 25),
            "ag-3", new Standard("Mẫu giáo 3–4 tuổi", "Mẫu giáo 3–4", 36, 48, 25),
            "ag-4", new Standard("Mẫu giáo 4–5 tuổi", "Mẫu giáo 4–5", 48, 60, 30),
            "ag-5", new Standard("Mẫu giáo 5–6 tuổi", "Mẫu giáo 5–6", 60, 72, 35));

    private StandardAgeGroups() {}

    static Optional<Standard> of(String code) {
        return Optional.ofNullable(code == null ? null : BY_CODE.get(code));
    }

    // Chương trình GDMN: nhà trẻ 2 bữa chính + 1 bữa phụ, mẫu giáo 1 bữa chính + 1 bữa phụ
    static List<MealSession> mealSessions(boolean nursery) {
        return nursery ? List.of(MealSession.values()) : List.of(MealSession.LUNCH, MealSession.AFTERNOON);
    }

    static boolean isNursery(int ageFromMonths) {
        return ageFromMonths < NURSERY_BELOW_MONTHS;
    }

    // Danh mục để Hiệu trưởng chọn: luôn theo chuẩn, không theo cấu hình đang dùng của bảng chung
    static AgeGroupDetailResponse overlay(AgeGroupDetailResponse group) {
        return of(group.code())
                .map(s -> {
                    List<MealSession> sessions = mealSessions(s.nursery());
                    return new AgeGroupDetailResponse(
                            group.id(),
                            group.code(),
                            s.name(),
                            s.shortName(),
                            group.sortOrder(),
                            s.ageFromMonths(),
                            s.ageToMonths(),
                            sessions,
                            sessions.size(),
                            s.maxClassSize(),
                            group.nutritionNote());
                })
                .orElse(group);
    }
}
