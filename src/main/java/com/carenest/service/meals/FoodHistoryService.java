package com.carenest.service.meals;

import com.carenest.dto.meals.FoodHistoryResponse;
import com.carenest.utils.enums.CatalogStatus;
import java.util.List;
import java.util.Map;

/** Lịch sử thay đổi thực phẩm: các trường đã đổi, đổi trạng thái, đổi giá và nhà cung cấp (NUT-27). */
public interface FoodHistoryService {

    void recordCreated(Long foodId, Long userId);

    /** Ghi mỗi trường có giá trị khác nhau giữa hai bản chụp; không có trường nào đổi thì không ghi gì. */
    void recordChanges(Long foodId, Long userId, Map<String, String> before, Map<String, String> after);

    void recordStatusChange(Long foodId, Long userId, CatalogStatus from, CatalogStatus to);

    /** Một lần đổi giá hoặc NCC (NUT-27), kèm lý do nếu có. */
    void recordPriceChange(Long foodId, Long userId, String field, String oldValue, String newValue, String reason);

    /** Theo thời gian tăng dần. */
    List<FoodHistoryResponse> getHistory(Long foodId);
}
