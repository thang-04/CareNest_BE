package com.carenest.service.eduplan.impl;

import com.carenest.exception.GlobalException;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.EduClassDocStatus;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * Hạn kế hoạch giáo dục chủ đề / kế hoạch giáo dục ngày (spec 003, data-model "Hạn"): tính khi đọc, không lưu.
 * Hạn = ngày bắt đầu học kỳ / chủ đề; Hiệu trưởng mở hạn thay bằng hạn mới.
 */
final class EduDeadline {
    static final String NORMAL = "NORMAL";
    static final String NEAR = "NEAR";
    static final String OVERDUE = "OVERDUE";
    static final String ON_TIME = "ON_TIME";
    /** EDU-109: ban hành sau hạn — không nhãn hạn (bỏ "Ban hành trễ"). */
    static final String ISSUED = "ISSUED";

    static final int NEAR_DAYS = 7;

    record Info(LocalDate deadline, LocalDate extendedTo, Long daysLeft, String state) {
        /** EDU-109: không còn ngày thêm; hạn hiệu lực = hạn HT mở gần nhất, không có thì hạn gốc. */
        LocalDate effective() {
            return extendedTo != null ? extendedTo : deadline;
        }

        /** EDU-112(3): xét phiên bản hiện tại. Bản tổ cũ chỉ còn được xử lý hồ sơ chờ duyệt. */
        boolean canExtend(EduClassDocStatus status, boolean currentTeamPlan) {
            return OVERDUE.equals(state)
                    && (status == EduClassDocStatus.REVIEW || (status == EduClassDocStatus.DRAFT && currentTeamPlan));
        }
    }

    private EduDeadline() {}

    // EDU-109 (9): chỉ chi tiết được bỏ lý do. Giữ mã lỗi cũ của từng API cho danh sách.
    static String extensionReason(String note, boolean fromDetail, ApiCode missingReason) {
        String reason = note == null ? "" : note.strip();
        if (!fromDetail && reason.isEmpty()) {
            if (missingReason == ApiCode.REQUIRED_FIELD_MISSING)
                throw GlobalException.of(missingReason, "lý do mở hạn");
            throw GlobalException.of(missingReason);
        }
        return reason;
    }

    static String extensionReasonText(String reason) {
        return reason.isEmpty() ? "" : ". Lý do: " + reason;
    }

    static void requireExtensionDate(LocalDate deadline, LocalDate today, LocalDate extensionBefore) {
        if (deadline == null || !deadline.isAfter(today)) {
            throw GlobalException.of(ApiCode.INVALID_VALUE, "hạn mới phải sau hôm nay");
        }
        if (extensionBefore == null) {
            throw GlobalException.of(ApiCode.INVALID_VALUE, "chưa có ngày kết thúc của hồ sơ để mở hạn");
        }
        if (!deadline.isBefore(extensionBefore)) {
            throw GlobalException.of(
                    ApiCode.INVALID_VALUE,
                    "hạn mới phải trước " + extensionBefore.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        }
    }

    /**
     * @param approved trạng thái hiện tại là Đã ban hành
     * @param firstRelease ngày ban hành lần đầu (null nếu chưa từng)
     * EDU-109 (9): quá hạn = hôm nay >= hạn hiệu lực và chưa ban hành; không còn ngoại lệ ngày mở lớp.
     */
    static Info of(
            LocalDate deadline, LocalDate extendedTo, LocalDate today, boolean approved, LocalDate firstRelease) {
        if (deadline == null) return new Info(null, null, null, NORMAL);
        LocalDate effective = extendedTo != null ? extendedTo : deadline;
        long daysLeft = ChronoUnit.DAYS.between(today, effective);
        String state;
        if (approved) state = firstRelease == null || firstRelease.isBefore(effective) ? ON_TIME : ISSUED;
        else if (daysLeft <= 0) state = OVERDUE;
        else if (daysLeft <= NEAR_DAYS) state = NEAR;
        else state = NORMAL;
        return new Info(deadline, extendedTo, daysLeft, state);
    }
}
