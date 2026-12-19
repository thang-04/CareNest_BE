package com.carenest.service.eduplan.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.service.notification.NotificationService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.enums.NotificationType;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** EDU-109 (10): đề nghị mở hạn chỉ là thông báo tới Hiệu trưởng, mỗi hồ sơ một lần mỗi ngày. */
class EduExtendRequestNotifierTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 19);
    private static final String LINK = "/education/theme-plans/7?plan=3&overdue=1&deadlineDoc=sp_7_3_2&hk=2";
    private static final String DAY_LINK = LINK + "&d=2026-12-19";
    private static final CurrentUser LAN =
            new CurrentUser(5L, "kc", "lan", "Cô Lan", "lan@example.com", Set.of(), Set.of(), Set.of(), Map.of());

    private NotificationService notifications;
    private StaffAssignmentService staff;
    private EduExtendRequestNotifier notifier;

    @BeforeEach
    void setUp() {
        notifications = mock(NotificationService.class);
        staff = mock(StaffAssignmentService.class);
        notifier = new EduExtendRequestNotifier(notifications, staff);
        when(staff.findPrincipalIds(TODAY)).thenReturn(Set.of(1L));
    }

    @Test
    void sendsOnceToPrincipalWithReasonAndDaysLate() {
        assertTrue(notifier.send(LAN, "Học kỳ 2 · Chồi 1", LINK, "Năm học 2026-2027", 3, " Đợi dữ liệu từ tổ ", TODAY));

        verify(notifications)
                .notifyUsers(
                        eq(Set.of(1L)),
                        eq(NotificationType.EDU_EXTEND_REQUEST),
                        eq("Đề nghị mở hạn: Học kỳ 2 · Chồi 1"),
                        contains("Cô Lan đề nghị mở hạn, đã trễ 3 ngày. Lý do: Đợi dữ liệu từ tổ"),
                        eq(DAY_LINK),
                        eq(true),
                        eq("Năm học 2026-2027"));
    }

    @Test
    void checkingStatusIsReadOnlyAndScopedToDocumentAndDate() {
        when(staff.findPrincipalIds(TODAY.plusDays(1))).thenReturn(Set.of(1L));
        when(notifications.wasNotified(Set.of(1L), NotificationType.EDU_EXTEND_REQUEST, DAY_LINK))
                .thenReturn(true);
        assertTrue(notifier.requestedToday(LINK, TODAY));
        assertFalse(notifier.requestedToday(LINK + "&other=1", TODAY));
        assertFalse(notifier.requestedToday(LINK, TODAY.plusDays(1)));
        verify(notifications, never())
                .notifyUsers(anyCollection(), any(), anyString(), anyString(), anyString(), anyBoolean(), any());
    }

    @Test
    void secondRequestOfTheDayIsNotSentAgain() {
        when(notifications.wasNotified(any(), eq(NotificationType.EDU_EXTEND_REQUEST), eq(DAY_LINK)))
                .thenReturn(true);

        assertFalse(notifier.send(LAN, "Học kỳ 2 · Chồi 1", LINK, null, 3, null, TODAY));

        verify(notifications, never())
                .notifyUsers(anyCollection(), any(), anyString(), anyString(), anyString(), anyBoolean(), any());
    }

    @Test
    void rejectsReasonOverLimitAndMissingPrincipal() {
        assertThrows(
                GlobalException.class,
                () -> notifier.send(LAN, "x", LINK, null, 0, "a".repeat(EduExtendRequestNotifier.NOTE_MAX + 1), TODAY));
        when(staff.findPrincipalIds(TODAY)).thenReturn(Set.of());
        assertThrows(GlobalException.class, () -> notifier.send(LAN, "x", LINK, null, 0, null, TODAY));
    }

    @Test
    void dueTodayIsWordedAsReachedNotLate() {
        notifier.send(LAN, "x", LINK, null, 0, "", TODAY);
        verify(notifications)
                .notifyUsers(
                        any(),
                        any(),
                        anyString(),
                        eq("Cô Lan đề nghị mở hạn, đã tới hạn."),
                        anyString(),
                        anyBoolean(),
                        any());
        assertEquals(300, EduExtendRequestNotifier.NOTE_MAX);
    }
}
