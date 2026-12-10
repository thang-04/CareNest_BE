package com.carenest.service.meals;

import com.carenest.dto.meals.DryIntakeRequest;
import com.carenest.dto.meals.FreshCheckRequest;
import com.carenest.dto.meals.FreshCheckResponse;
import com.carenest.dto.meals.FreshForecastRequest;
import com.carenest.dto.meals.FreshForecastResponse;
import com.carenest.dto.meals.FreshForecastSummaryResponse;
import com.carenest.dto.meals.FreshForecastUpdateRequest;
import com.carenest.security.CurrentUser;
import java.time.LocalDate;
import java.util.List;

/**
 * Hàng tươi (NUT-10, NUT-12): bản dự trù theo kỳ (NUT-07) và kiểm nhận 2 lần/ngày. Hàng tươi không vào kho nên không
 * có sổ kho. Đọc: HT/PHT; lập dự trù: MENU_MANAGE hoặc STOCK_MANAGE theo NUT-07; kiểm nhận/xóa: STOCK_MANAGE ở cơ sở.
 */
public interface FreshGoodsService {

    /** Bản dự trù của điểm trường, mới lập nhất trước. */
    List<FreshForecastSummaryResponse> getForecasts(CurrentUser currentUser, Long campusId);

    /** Tính bản dự trù theo thực đơn tuần và sĩ số, không lưu. */
    FreshForecastResponse previewForecast(CurrentUser currentUser, FreshForecastRequest request);

    /**
     * Lập bản dự trù nháp mỗi điểm trường cho các ngày còn lại của tuần vừa công bố; điểm trường đã có bản chồng kỳ hoặc
     * không có nhu cầu hàng tươi thì bỏ.
     */
    void createForecastsForPublishedWeek(LocalDate weekStart, Long userId);

    /** Lập bản dự trù nháp; kỳ chồng lên bản khác của điểm trường bị từ chối. */
    FreshForecastResponse createForecast(CurrentUser currentUser, FreshForecastRequest request);

    /** Sửa ghi chú và hàng khô đặt của bản nháp. */
    FreshForecastResponse updateForecast(CurrentUser currentUser, Long forecastId, FreshForecastUpdateRequest request);

    /** Chốt bản nháp: chụp lượng hàng tươi theo cân đối lần 1 và hàng khô đặt, không sửa nữa. */
    FreshForecastResponse confirmForecast(CurrentUser currentUser, Long forecastId);

    FreshForecastResponse getForecast(CurrentUser currentUser, Long forecastId);

    void deleteForecast(CurrentUser currentUser, Long forecastId);

    /** Cả hai lần kiểm nhận của điểm trường–ngày, kèm danh sách cần nhận. */
    FreshCheckResponse getChecks(CurrentUser currentUser, Long campusId, LocalDate date);

    /** Ghi (hoặc ghi đè) lần kiểm {@code round} (1: so bản dự trù, 2: so nhu cầu theo suất đã chốt). */
    FreshCheckResponse recordCheck(
            CurrentUser currentUser, Long campusId, LocalDate date, int round, FreshCheckRequest request);

    /**
     * Ghi một đợt hàng khô giao hôm nay (NUT-11, NUT-12): sinh phiếu nhập đã xác nhận từ dòng đạt, gắn bản dự trù có kỳ
     * chứa ngày để cộng đã nhận.
     */
    FreshCheckResponse recordDryIntake(
            CurrentUser currentUser, Long campusId, LocalDate date, DryIntakeRequest request);

    /**
     * Trạng thái hàng tươi của điểm trường–ngày cho trang Bán trú hôm nay: DAY_OFF, NO_FORECAST, ROUND1_PENDING,
     * ROUND1_DONE (chờ thực đơn công bố và suất chốt để kiểm lần 2), ROUND2_PENDING, DONE.
     */
    String getReceiptStatus(Long campusId, LocalDate date);
}
