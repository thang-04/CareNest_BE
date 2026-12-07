package com.carenest.dto.meals;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Phiếu xuất hủy kho khô đã lập (NUT-30); {@code quantity} từng dòng là lượng đã xuất khỏi lô (số dương). */
public record StockDisposalResponse(
        Long id,
        String code,
        Long campusId,
        LocalDate disposalDate,
        String reason,
        List<DisposalLine> lines,
        Long createdBy,
        Instant createdAt) {

    public record DisposalLine(
            Long lotId, String lotNo, StockFoodRef food, LocalDate expiryDate, BigDecimal quantity) {}
}
