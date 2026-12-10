package com.carenest.utils.enums;

/**
 * Trạng thái thông báo của trường (spec 019): hẹn → đang gửi → đã gửi; hẹn → hủy; tới giờ gửi không còn người nhận ⇒
 * không gửi được (G94-592).
 */
public enum AnnouncementStatus {
    SCHEDULED,
    SENDING,
    SENT,
    CANCELLED,
    FAILED
}
