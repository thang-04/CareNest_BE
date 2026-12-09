package com.carenest.utils.enums;

/** Lý do gửi SMS tài khoản phụ huynh (L-15): chọn nội dung tin và ghi log, không lưu DB. */
public enum SmsPurpose {
    ACTIVATION,
    PASSWORD_RESET,
    USERNAME_CHANGED
}
