package com.carenest.dto.meals;

import com.carenest.utils.enums.InspectionStatus;
import com.carenest.utils.enums.InspectionTab;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Một biên bản kiểm thực của điểm trường–ngày (INS-01). {@code saved=false}: chưa lưu lần nào, dòng là khung dựng từ dữ
 * liệu nguồn. Đã chốt ({@code SIGNED}) thì {@code rows} là bản chụp lúc chốt (INS-03); {@code signerName} null ⇒ bản in
 * chừa chỗ ký tay. {@code signBlockedReason}: lý do chưa ký được (vd. sổ báo ăn chưa xác nhận), null ⇒ ký được.
 */
public record InspectionSheetResponse(
        InspectionTab tab,
        InspectionStatus status,
        int version,
        boolean saved,
        Map<String, Object> header,
        List<Map<String, Object>> rows,
        Signature signature,
        List<Event> history,
        Instant updatedAt,
        String signBlockedReason) {

    public record Signature(
            Long signedBy, String signedByName, String signerName, Instant signedAt, int documentVersion) {}

    public record Event(String action, String actorName, Instant at, String note) {}
}
