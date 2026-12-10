package com.carenest.dto.meals;

import com.carenest.utils.enums.FreshCheckHandling;
import com.carenest.utils.enums.FreshCheckLock;
import com.carenest.utils.enums.FreshCheckResult;
import com.carenest.utils.enums.FreshCheckSource;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Kiểm nhận hàng tươi của điểm trường–ngày, luôn đủ hai lần. {@code canManage}: người xem có {@code STOCK_MANAGE} ở
 * điểm trường. {@code editable} false ⇒ chỉ xem, lý do ở {@code lockReason}: {@code NOT_TODAY} (ngày khác hôm nay)
 * hoặc {@code M1_SIGNED} (biên bản M1 tươi đã ký, sửa lại biên bản để mở).
 */
public record FreshCheckResponse(
        Long campusId,
        LocalDate date,
        boolean canManage,
        boolean editable,
        FreshCheckLock lockReason,
        List<FreshCheckRound> rounds,
        DryIntake dry) {

    /**
     * Hàng khô giao trong ngày (NUT-11, NUT-12): {@code orders} theo bản dự trù đã chốt có kỳ chứa ngày ({@code forecastId}
     * null ⇒ không có hoặc bản còn nháp, mọi dòng là ngoài đơn); {@code receipts} các đợt đã kiểm nhận trong ngày.
     */
    public record DryIntake(
            Long forecastId,
            LocalDate periodFrom,
            LocalDate periodTo,
            List<DryOrderStatus> orders,
            List<StockReceiptResponse> receipts) {}

    /**
     * {@code ordered} null ⇒ thực phẩm nhận ngoài đơn; {@code received}: tổng dòng đạt của các phiếu đã xác nhận gắn bản
     * dự trù, tính cả hôm nay.
     */
    public record DryOrderStatus(StockFoodRef food, BigDecimal ordered, BigDecimal received) {}

    /**
     * {@code available} false ⇒ chưa ghi được, lý do ở {@code unavailableReason}. Chưa ghi ({@code recorded} false) thì
     * {@code lines} là danh sách cần nhận với {@code result} null; đã ghi thì là kết quả đã lưu (lượng cần nhận lúc ghi).
     * {@code forecastId} chỉ có ở lần 1; bản phủ ngày còn nháp thì lần 1 chưa ghi được nhưng vẫn mang id bản nháp để mở.
     * {@code handlingRequired}: lần 2 theo bản cân đối, dòng lệch phải chọn cách xử lý.
     */
    public record FreshCheckRound(
            int round,
            boolean available,
            String unavailableReason,
            FreshCheckSource source,
            Long forecastId,
            boolean recorded,
            Instant checkedAt,
            Long checkedBy,
            String note,
            List<FreshCheckLine> lines,
            SupplierInfo supplier,
            boolean handlingRequired) {}

    /** Nhà cung cấp; không có số CCCD (dữ liệu cá nhân). Cấp lần kiểm chỉ còn cho dữ liệu cũ. */
    public record SupplierInfo(Long id, String name, String phone, String address, String deliveryPerson) {}

    /**
     * {@code supplier}: NCC đã ghi của dòng; chưa ghi thì là NCC của thực phẩm tại ngày kiểm (điền sẵn — NUT-12).
     * {@code confirmedQty}: lượng của ngày trong bản dự trù đã chốt (lần 1, để tham khảo); null ở lần 2 hoặc khi thực
     * phẩm không có trong bản chốt.
     */
    public record FreshCheckLine(
            StockFoodRef food,
            BigDecimal expectedQty,
            BigDecimal confirmedQty,
            BigDecimal receivedQty,
            FreshCheckResult result,
            String note,
            SupplierInfo supplier,
            BigDecimal round1Qty,
            FreshCheckHandling handlingAction,
            BigDecimal handlingQty) {}
}
