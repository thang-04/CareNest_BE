package com.carenest.dto.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** AUTH-30: giữ mọi việc giao riêng của một người sang năm học sắp tới; lý do ghi vào lịch sử phân quyền. */
public record CarryOverPermissionOverridesRequest(
        @NotBlank @Size(max = 400) String reason) {}
