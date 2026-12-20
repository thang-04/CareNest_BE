package com.carenest.dto.health;

import jakarta.validation.constraints.NotNull;

/** Lưu nháp bản giải thích xu hướng đã sửa (HLT-21); {@code content} kiểm như khi duyệt. */
public record HealthTrendDraftRequest(@NotNull HealthTrendContent content) {}
