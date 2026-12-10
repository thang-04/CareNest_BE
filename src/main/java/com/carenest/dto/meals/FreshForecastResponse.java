package com.carenest.dto.meals;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Bản dự trù hàng tươi. {@code id}, {@code createdAt}, {@code createdBy} null khi xem trước (chưa lưu). Số lượng theo
 * đơn vị gốc (g/ml), đã tính thải bỏ. {@code canManage}: có quyền lập dự trù (MENU_MANAGE của BGH còn phân công,
 * hoặc STOCK_MANAGE ở điểm trường). Xóa vẫn cần STOCK_MANAGE, thể hiện riêng qua {@code deletable}.
 * {@code dryLines}: hàng khô cần nhập thêm (NUT-11, P-24 user đổi 08/11/2026) — tính lại mỗi lần xem theo tồn hiện tại,
 * không lưu; kỳ đã qua thì rỗng. {@code status} DRAFT | CONFIRMED (xem trước là DRAFT): nháp tính lại lines, counts, days
 * theo cân đối lần 1 mỗi lần xem; đã chốt là số chụp lúc chốt. {@code dryOrder}: nháp = số đã sửa tay
 * ({@code dryOrderEdited}) hoặc gợi ý; đã chốt = số chụp. {@code deletable} chỉ true với bản nháp đã lưu, có STOCK_MANAGE
 * và chưa làm căn cứ kiểm nhận. {@code supplierDiffs}: chỉ bản đã chốt (NUT-12).
 */
public record FreshForecastResponse(
        Long id,
        Long campusId,
        LocalDate periodFrom,
        LocalDate periodTo,
        String note,
        List<FreshForecastCount> counts,
        List<FreshForecastDay> days,
        List<FreshForecastLine> lines,
        List<DryLine> dryLines,
        List<DryOrderLine> dryOrder,
        Instant createdAt,
        Long createdBy,
        boolean canManage,
        boolean deletable,
        String status,
        Instant confirmedAt,
        Long confirmedBy,
        boolean dryOrderEdited,
        List<SupplierDiff> supplierDiffs) {

    /**
     * Chênh lệch cần báo NCC của hàng tươi: ngày từ hôm nay chưa kiểm nhận lần 1 mà cân đối lần 1 khác số đã chốt.
     * {@code diffQty = neededQty − orderedQty} (dương: cần gọi thêm, âm: cần bớt).
     */
    public record SupplierDiff(
            LocalDate date, StockFoodRef food, BigDecimal orderedQty, BigDecimal neededQty, BigDecimal diffQty) {}

    /**
     * {@code enrolledCount}: số trẻ đang học lúc lập; {@code expectedCount}: số trẻ lớn nhất của nhóm tuổi trong các bản cân
     * đối lần 1 của kỳ (chưa có bản cân đối nào thì bằng số đang học).
     */
    public record FreshForecastCount(Long ageGroupId, String ageGroupName, int enrolledCount, int expectedCount) {}

    /**
     * {@code planStatus} của thực đơn tuần chứa ngày: NONE, DRAFT, PUBLISHED; ngày nghỉ không có lượng.
     * {@code balanceMissing}: ngày có bữa nhưng chưa cân đối khẩu phần lần 1 ⇒ không có lượng, chưa lưu được bản dự trù.
     * {@code menuMissing}: ngày học chưa có thực đơn ⇒ chưa lưu được bản dự trù.
     */
    public record FreshForecastDay(
            LocalDate date, boolean off, String planStatus, boolean balanceMissing, boolean menuMissing) {}

    /**
     * {@code supplierId}/{@code supplierName}: NCC của thực phẩm tại ngày đầu có lượng (NUT-27) để nhóm và in theo NCC;
     * kỳ vắt qua ngày chuyển NCC thì từng ngày có {@code byDate[].supplierId} riêng.
     */
    public record FreshForecastLine(
            StockFoodRef food,
            BigDecimal totalQty,
            List<FreshForecastDayQty> byDate,
            Long supplierId,
            String supplierName) {}

    public record FreshForecastDayQty(LocalDate date, BigDecimal quantity, Long supplierId) {}

    /** Lượng hàng khô đặt cho kỳ (NUT-12): xem trước và nháp chưa sửa tay là gợi ý, đã chốt là số chụp để kiểm nhận. */
    public record DryOrderLine(StockFoodRef food, BigDecimal quantity) {}

    /**
     * {@code requiredQty}: nhu cầu từ hôm nay tới hết kỳ (ngày chưa chốt suất); {@code availableQty}: tồn còn dùng được;
     * {@code shortQty}: lượng cần nhập thêm; {@code shortFrom}: ngày bắt đầu thiếu.
     */
    public record DryLine(
            StockFoodRef food,
            BigDecimal requiredQty,
            BigDecimal availableQty,
            BigDecimal shortQty,
            LocalDate shortFrom) {}
}
