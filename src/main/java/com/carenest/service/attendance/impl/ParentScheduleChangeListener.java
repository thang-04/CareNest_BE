package com.carenest.service.attendance.impl;

import com.carenest.dto.child.GuardianLinkResponse;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.service.child.EnrollmentService;
import com.carenest.service.child.GuardianChildLinkService;
import com.carenest.service.notification.NotificationService;
import com.carenest.service.organization.AttendanceCutoffService.DailySchedule;
import com.carenest.service.organization.AttendanceCutoffService.DailyScheduleChangedEvent;
import com.carenest.service.organization.ClassroomService;
import com.carenest.utils.enums.NotificationType;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * ATT-06, OBS-31 (Giáp chốt 19/12/2026): HT đổi hoặc hủy lịch đổi giờ của năm đang học ⇒ báo phụ huynh có con đang học,
 * trong cùng giao dịch. Nội dung chỉ nêu giờ thay đổi; App mở tab "Giờ của trường".
 */
@Slf4j
@Component
@RequiredArgsConstructor
class ParentScheduleChangeListener {
    private static final String LOG_PREFIX = "[ParentScheduleChangeListener]";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ClassroomService classroomService;
    private final EnrollmentService enrollmentService;
    private final GuardianChildLinkService guardianChildLinkService;
    private final NotificationService notificationService;
    private final Clock clock;

    @EventListener
    public void onScheduleChanged(DailyScheduleChangedEvent event) {
        Set<Long> parents = parentsOfCurrentChildren();
        if (parents.isEmpty()) {
            return;
        }
        String from = DAY.format(event.effectiveFrom());
        Changes changes = Changes.between(event.before(), event.current());
        if (changes.lines().isEmpty()) {
            // Lịch đã hẹn bị hủy, hoặc HT lưu lại đúng giờ đang dùng: phụ huynh đã nhận tin đổi giờ nên phải báo lại
            notify(
                    parents,
                    "Trường không đổi giờ từ " + from,
                    "Lịch đổi giờ đã báo trước đó không còn áp dụng. Giờ đưa đón bé giữ như cũ.");
        } else {
            notify(parents, "Trường đổi giờ từ " + from, changes.text());
        }
        log.info("{}|effectiveFrom={}|parents={}", LOG_PREFIX, event.effectiveFrom(), parents.size());
    }

    private void notify(Set<Long> parents, String title, String body) {
        notificationService.notifyUsers(parents, NotificationType.CUTOFF_CHANGED, title, body, null);
    }

    private Set<Long> parentsOfCurrentChildren() {
        List<Long> classroomIds = classroomService.findActiveYearClassrooms().stream()
                .map(ClassroomInfoResponse::id)
                .toList();
        Set<Long> childIds =
                enrollmentService.findChildIdsInClassrooms(classroomIds, LocalDate.now(clock)).values().stream()
                        .flatMap(Set::stream)
                        .collect(Collectors.toSet());
        if (childIds.isEmpty()) {
            return Set.of();
        }
        return guardianChildLinkService.findLinksOfChildren(childIds).stream()
                .map(GuardianLinkResponse::userId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    /** Các giờ khác nhau giữa hai lịch, theo thứ tự trong ngày. Đủ mười dòng vẫn dưới 500 ký tự của thông báo. */
    private record Changes(List<String> lines) {
        private static final int ALL_TIMES = 10;

        static Changes between(DailySchedule before, DailySchedule after) {
            Changes changes = new Changes(new ArrayList<>());
            changes.add("Trường mở cửa đón bé", before.dropoffOpenFrom(), after.dropoffOpenFrom());
            changes.add("Bắt đầu buổi sáng", before.morningStart(), after.morningStart());
            changes.add("Hết giờ nhận bé buổi sáng", before.cutoffTime(), after.cutoffTime());
            changes.add("Kết thúc buổi sáng", before.morningEnd(), after.morningEnd());
            changes.add("Bắt đầu buổi chiều", before.afternoonStart(), after.afternoonStart());
            changes.add("Hết giờ nhận bé buổi chiều", before.latestAfternoonArrival(), after.latestAfternoonArrival());
            changes.add("Đón từ giờ này tính đủ ngày", before.fullDayPickupFrom(), after.fullDayPickupFrom());
            changes.add("Bắt đầu trả bé", before.pickupStart(), after.pickupStart());
            changes.add("Kết thúc trả bé", before.pickupEnd(), after.pickupEnd());
            changes.add("Kết thúc buổi chiều", before.afternoonEnd(), after.afternoonEnd());
            return changes;
        }

        private void add(String label, LocalTime before, LocalTime after) {
            if (!before.equals(after)) {
                lines.add(label + ": " + before + " đổi thành " + after);
            }
        }

        String text() {
            String text = String.join("\n", lines);
            return lines.size() == ALL_TIMES ? text : text + "\nCác giờ khác giữ nguyên.";
        }
    }
}
