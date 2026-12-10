package com.carenest.dto.meals;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Sửa bản dự trù nháp: ghi chú và lượng hàng khô đặt cho kỳ (đơn vị gốc g/ml). {@code dryOrder} null ⇒ bỏ số đã sửa tay,
 * quay về gợi ý phần thiếu tới hết kỳ.
 */
public record FreshForecastUpdateRequest(
        @Size(max = 500) String note, @Valid List<FreshForecastRequest.DryOrderInput> dryOrder) {}
