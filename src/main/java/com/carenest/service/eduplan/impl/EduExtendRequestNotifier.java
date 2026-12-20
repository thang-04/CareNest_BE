package com.carenest.service.eduplan.impl;

import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.service.notification.NotificationService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.NotificationType;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * EDU-109 (10): người soạn / người duyệt đang tới lượt nhắn Hiệu trưởng mở hạn hồ sơ quá hạn. Chỉ là thông báo
 * (web + email): không đổi trạng thái hồ sơ, không lưu "đã đề nghị"; mỗi hồ sơ một đề nghị mỗi ngày.
 */
@Component
@RequiredArgsConstructor
class EduExtendRequestNotifier {
    static final int NOTE_MAX = 300;

    private final NotificationService notificationService;
    private final StaffAssignmentService staffAssignmentService;

    boolean requestedToday(String link, LocalDate today) {
        return notificationService.wasNotified(
                staffAssignmentService.findPrincipalIds(today),
                NotificationType.EDU_EXTEND_REQUEST,
                EduClassDocServiceImpl.dailyLink(link, today));
    }

    /** true = đã gửi; false = hôm nay hồ sơ này đã có đề nghị. */
    boolean send(
            CurrentUser user, String what, String link, String scope, long daysLate, String note, LocalDate today) {
        String reason = note == null ? "" : note.trim();
        if (reason.length() > NOTE_MAX)
            throw GlobalException.of(ApiCode.INVALID_VALUE, "lý do tối đa " + NOTE_MAX + " ký tự");
        Set<Long> principals = new LinkedHashSet<>(staffAssignmentService.findPrincipalIds(today));
        if (principals.isEmpty()) throw GlobalException.of(ApiCode.INVALID_VALUE, "chưa có Hiệu trưởng hiện hành");
        String dayLink = EduClassDocServiceImpl.dailyLink(link, today);
        if (notificationService.wasNotified(principals, NotificationType.EDU_EXTEND_REQUEST, dayLink)) return false;
        String body = user.fullName() + " đề nghị mở hạn"
                + (daysLate > 0 ? ", đã trễ " + daysLate + " ngày" : ", đã tới hạn")
                + "." + (reason.isEmpty() ? "" : " Lý do: " + reason);
        notificationService.notifyUsers(
                principals, NotificationType.EDU_EXTEND_REQUEST, "Đề nghị mở hạn: " + what, body, dayLink, true, scope);
        return true;
    }
}
