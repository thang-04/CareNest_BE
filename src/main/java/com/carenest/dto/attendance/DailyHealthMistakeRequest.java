package com.carenest.dto.attendance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Lý do đánh dấu một lần ghi nhận sức khỏe là ghi nhầm (HLT-22). */
public record DailyHealthMistakeRequest(
        @NotBlank(message = "Nhập lý do ghi nhầm") @Size(max = 300)
        String reason) {}
