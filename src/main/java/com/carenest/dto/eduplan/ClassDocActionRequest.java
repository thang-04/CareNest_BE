package com.carenest.dto.eduplan;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Gửi / duyệt / trả lại kế hoạch giáo dục chủ đề hoặc kế hoạch giáo dục ngày (EDU-18). action: submit | approve | reject | extend | revise | discard_revision; trả lại và
 * mở hạn từ danh sách bắt buộc ghi chú. Mở hạn luôn cần deadline mới (EDU-109).
 */
public record ClassDocActionRequest(
        @NotBlank String action, @Size(max = 2000) String note, java.time.LocalDate deadline, Boolean fromDetail) {

    public ClassDocActionRequest(String action, String note, java.time.LocalDate deadline) {
        this(action, note, deadline, false);
    }

    public ClassDocActionRequest(String action, String note) {
        this(action, note, null);
    }
}
