package com.carenest.dto.eduplan;

import jakarta.validation.constraints.Size;

/** EDU-109 (10): đề nghị Hiệu trưởng mở hạn; lý do tùy chọn, tối đa 300 ký tự. */
public record ExtensionRequestRequest(@Size(max = 300) String note) {}
