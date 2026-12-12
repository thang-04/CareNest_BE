package com.carenest.utils.enums;

/**
 * Việc ghi vào lịch sử khai báo sức khỏe (bảng child_history, category HEALTH_DECLARATION): khai báo, sửa, cập nhật tiền sử từ
 * phiếu theo dõi (chỉ còn ở dữ liệu cũ, HLT-16 đã bỏ), từ phiếu khám.
 */
public enum HealthDeclarationAction {
    DECLARED,
    UPDATED,
    UPDATED_FROM_FOLLOW_UP,
    UPDATED_FROM_EXAM
}
