package com.carenest.utils.enums;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Thao tác ghi vào lịch sử kế hoạch giáo dục (edu_plan_events.action, D28). Câu hiển thị và màu dựng từ enum, không lưu.
 * API giữ chuỗi cũ: hồ sơ lớp dùng mã chữ thường, kế hoạch năm/tổ dùng mã chữ hoa.
 */
public enum EduPlanEventAction {
    SUBMIT("submit", "SUBMIT", "Gửi duyệt kế hoạch", ""),
    // Duyệt một bước (chưa xong chuỗi); kế hoạch năm/tổ vẫn trả "ISSUE" như trước
    APPROVE("approve", "ISSUE", "Duyệt bước", "ok"),
    ISSUE("approve", "ISSUE", "Ban hành", "ok"),
    RETURN("reject", "RETURN", "Trả lại để sửa", "err"),
    PRINCIPAL_PUBLISH("principal_publish", "PRINCIPAL_PUBLISH", "Hiệu trưởng ban hành", "ok"),
    EXTEND("extend", "EXTEND", "Mở hạn", ""),
    REOPEN_REVIEW_DEADLINE("reopen_review_deadline", "REOPEN_REVIEW_DEADLINE", "Mở lại hạn duyệt tới", ""),
    UNLOCK("unlock", "unlock", "Mở khóa tới", ""),
    REVISE("revise_future", "REVISE", "Tạo phiên bản điều chỉnh", ""),
    CREATE_VERSION("create_version", "CREATE_VERSION", "Tạo phiên bản", ""),
    DISCARD_REVISION("discard_revision", "DISCARD_REVISION", "Bỏ phiên bản điều chỉnh", ""),
    WEEK_CHANGED("week_changed", "WEEK_CHANGED", "Sửa kế hoạch tuần", ""),
    COMPLETED_BY_POLICY("COMPLETED_BY_POLICY", "COMPLETED_BY_POLICY", "COMPLETED_BY_POLICY", ""),
    POLICY_RECONCILED("POLICY_RECONCILED", "POLICY_RECONCILED", "POLICY_RECONCILED", "");

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final String classCode;
    private final String planCode;
    private final String label;
    private final String tone;

    EduPlanEventAction(String classCode, String planCode, String label, String tone) {
        this.classCode = classCode;
        this.planCode = planCode;
        this.label = label;
        this.tone = tone;
    }

    /** Mã trong lịch sử hồ sơ lớp (JSON history). */
    public String classCode() {
        return classCode;
    }

    /** Mã trong lịch sử kế hoạch năm/tổ (API). */
    public String planCode() {
        return planCode;
    }

    /** Màu: ok (duyệt/ban hành), err (trả lại), rỗng. */
    public String tone() {
        return tone;
    }

    /**
     * Câu hiển thị kế hoạch năm/tổ. Duyệt bước kèm vai trò; mở khóa/mở lại hạn kèm hạn mới; tạo phiên bản kèm số phiên
     * bản mới và bản nguồn.
     */
    public String label(String roleLabel, LocalDate deadline, Integer versionNo, Integer sourceVersionNo) {
        return switch (this) {
            case APPROVE -> roleLabel == null ? label : label + " " + roleLabel;
            case UNLOCK, REOPEN_REVIEW_DEADLINE -> deadline == null ? label : label + " " + deadline.format(DMY);
            case CREATE_VERSION ->
                versionNo == null
                        ? label
                        : label + " " + versionNo + (sourceVersionNo == null ? "" : " từ phiên bản " + sourceVersionNo);
            default -> label;
        };
    }

    /** Mã hồ sơ lớp (chữ thường) → thao tác; mã cũ chữ hoa của năm/tổ cũng nhận. */
    public static EduPlanEventAction fromClassCode(String code) {
        for (EduPlanEventAction a : values()) if (a.classCode.equals(code)) return a == ISSUE ? APPROVE : a;
        for (EduPlanEventAction a : values()) if (a.name().equalsIgnoreCase(code)) return a;
        throw new IllegalArgumentException("Thao tác lịch sử không hợp lệ: " + code);
    }
}
