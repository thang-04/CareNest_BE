package com.carenest.service.notification.impl;

import com.carenest.dto.common.FieldErrorResponse;
import com.carenest.dto.notification.DeviceTokenRequest;
import com.carenest.dto.notification.NotificationListResponse;
import com.carenest.dto.notification.NotificationResponse;
import com.carenest.entity.notification.DeviceToken;
import com.carenest.entity.notification.Notification;
import com.carenest.entity.notification.NotificationEmailDelivery;
import com.carenest.entity.notification.NotificationRule;
import com.carenest.exception.GlobalException;
import com.carenest.repository.notification.DeviceTokenRepository;
import com.carenest.repository.notification.NotificationEmailDeliveryRepository;
import com.carenest.repository.notification.NotificationRepository;
import com.carenest.repository.notification.NotificationRuleRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.notification.NotificationService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.NotificationType;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class NotificationServiceImpl implements NotificationService {
    private static final String LOG_PREFIX = "[NotificationServiceImpl]";
    private static final int DEFAULT_LIMIT = 50;
    private static final int MAX_LIMIT = 100;
    private static final int TOKEN_MAX = 512;
    // G94-386: sự kiện kế hoạch giáo dục gửi kèm email (thay quyết định "email hoãn" của EDU-73, EDU-74)
    private static final Set<NotificationType> EMAIL_TYPES = EnumSet.of(
            NotificationType.EDU_SUBMITTED,
            NotificationType.EDU_STEP_APPROVED,
            NotificationType.EDU_RELEASED,
            NotificationType.EDU_RETURNED,
            NotificationType.EDU_DEADLINE_EXTENDED,
            NotificationType.EDU_DEADLINE_NEAR,
            NotificationType.EDU_OVERDUE_DIGEST,
            NotificationType.EDU_EXTEND_REQUEST);

    private final NotificationRepository notificationRepository;
    private final DeviceTokenRepository deviceTokenRepository;
    private final NotificationRuleRepository ruleRepository;
    private final NotificationEmailDeliveryRepository emailDeliveryRepository;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public boolean wasNotified(Collection<Long> userIds, NotificationType type, String link) {
        return link != null
                && userIds.stream()
                        .anyMatch(id ->
                                id != null && notificationRepository.existsByUserIdAndTypeAndLink(id, type, link));
    }

    @Override
    public void notifyUsers(Collection<Long> userIds, NotificationType type, String title, String body, Long childId) {
        save(userIds, type, title, body, childId, null, false, null);
    }

    @Override
    @Transactional
    public void notifyUsers(
            Collection<Long> userIds, NotificationType type, String title, String body, String link, boolean once) {
        save(userIds, type, title, body, null, link, once, null);
    }

    @Override
    @Transactional
    public void notifyUsers(
            Collection<Long> userIds,
            NotificationType type,
            String title,
            String body,
            String link,
            boolean once,
            String scope) {
        save(userIds, type, title, body, null, link, once, scope);
    }

    private void save(
            Collection<Long> userIds,
            NotificationType type,
            String title,
            String body,
            Long childId,
            String link,
            boolean once,
            String scope) {
        String logPrefix = LOG_PREFIX + "|notifyUsers|type=" + type + "|users=" + userIds.size();
        log.info("{}|START", logPrefix);
        try {
            Instant now = clock.instant();
            List<Notification> created = new ArrayList<>();
            for (Long userId : new LinkedHashSet<>(userIds)) {
                if (userId == null
                        || (once
                                && link != null
                                && notificationRepository.existsByUserIdAndTypeAndLink(userId, type, link))) continue;
                created.add(notificationRepository.save(
                        Notification.of(userId, type, truncate(title, 150), truncate(body, 500), childId, now, link)));
            }
            // Cùng giao dịch với thông báo: rollback nghiệp vụ ⇒ không có email; worker gửi sau commit
            if (link != null && EMAIL_TYPES.contains(type)) {
                String emailScope = truncate(scope, 300);
                emailDeliveryRepository.saveAll(created.stream()
                        .map(n -> NotificationEmailDelivery.create(n.getId(), emailScope, now))
                        .toList());
            }
            log.info("{}|created={}|END", logPrefix, created.size());
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void notifyEvent(Collection<Long> userIds, NotificationType type, Map<String, String> values, Long childId) {
        notifyEvent(userIds, type, values, childId, null);
    }

    @Override
    public void notifyEvent(
            Collection<Long> userIds, NotificationType type, Map<String, String> values, Long childId, String link) {
        NotificationRuleCatalog.Rule rule = NotificationRuleCatalog.of(type);
        NotificationRule saved = ruleRepository.findById(type).orElse(null);
        // Loại tắt được mà HT đã tắt ⇒ không tạo thông báo (PAR-09)
        if (saved != null && !saved.isEnabled() && !rule.mandatory()) {
            log.info("{}|notifyEvent|type={}|disabled", LOG_PREFIX, type);
            return;
        }
        String title =
                saved != null && saved.getTitleTemplate() != null ? saved.getTitleTemplate() : rule.defaultTitle();
        String body = saved != null && saved.getBodyTemplate() != null ? saved.getBodyTemplate() : rule.defaultBody();
        save(
                userIds,
                type,
                NotificationRuleCatalog.render(title, values),
                NotificationRuleCatalog.render(body, values),
                childId,
                link,
                false,
                null);
    }

    @Override
    public int notifyAnnouncement(Long announcementId, Collection<Long> userIds, String title, String body) {
        String logPrefix =
                LOG_PREFIX + "|notifyAnnouncement|announcementId=" + announcementId + "|users=" + userIds.size();
        log.info("{}|START", logPrefix);
        try {
            Instant now = clock.instant();
            Set<Long> done = new HashSet<>(notificationRepository.findUserIdsByAnnouncementId(announcementId));
            int created = 0;
            for (Long userId : new LinkedHashSet<>(userIds)) {
                if (userId == null || !done.add(userId)) continue;
                notificationRepository.save(Notification.ofAnnouncement(
                        userId, announcementId, truncate(title, 150), truncate(body, 500), now));
                created++;
            }
            log.info("{}|created={}|END", logPrefix, created);
            return done.size();
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isAnnouncementRecipient(Long userId, Long announcementId) {
        return notificationRepository.existsByUserIdAndAnnouncementId(userId, announcementId);
    }

    @Override
    @Transactional(readOnly = true)
    public NotificationListResponse listMyNotifications(CurrentUser currentUser, int limit) {
        String logPrefix = LOG_PREFIX + "|listMyNotifications|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            NotificationListResponse list = listOf(currentUser.userId(), limit);
            log.info("{}|END", logPrefix);
            return list;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public NotificationResponse getMyNotification(CurrentUser currentUser, Long notificationId) {
        String logPrefix =
                LOG_PREFIX + "|getMyNotification|userId=" + currentUser.userId() + "|notificationId=" + notificationId;
        log.info("{}|START", logPrefix);
        try {
            NotificationResponse view = notificationRepository
                    .findByIdAndUserId(notificationId, currentUser.userId())
                    .map(NotificationServiceImpl::toView)
                    .orElseThrow(() -> GlobalException.of(ApiCode.NOTIFICATION_NOT_FOUND));
            log.info("{}|END", logPrefix);
            return view;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public NotificationResponse markRead(CurrentUser currentUser, Long notificationId) {
        String logPrefix =
                LOG_PREFIX + "|markRead|userId=" + currentUser.userId() + "|notificationId=" + notificationId;
        log.info("{}|START", logPrefix);
        try {
            // Thông báo của người khác trả 404 như không tồn tại
            Notification n = notificationRepository
                    .findByIdAndUserId(notificationId, currentUser.userId())
                    .orElseThrow(() -> GlobalException.of(ApiCode.NOTIFICATION_NOT_FOUND));
            n.markRead(clock.instant());
            log.info("{}|END", logPrefix);
            return toView(n);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public NotificationListResponse markAllRead(CurrentUser currentUser) {
        String logPrefix = LOG_PREFIX + "|markAllRead|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            Instant now = clock.instant();
            notificationRepository
                    .findByUserIdAndReadAtIsNull(currentUser.userId())
                    .forEach(n -> n.markRead(now));
            NotificationListResponse list = listOf(currentUser.userId(), DEFAULT_LIMIT);
            log.info("{}|END", logPrefix);
            return list;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void registerDevice(CurrentUser currentUser, DeviceTokenRequest request) {
        String logPrefix = LOG_PREFIX + "|registerDevice|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            String token = checkToken(request);
            if (request.platform() == null) {
                throw GlobalException.withFieldErrors(
                        ApiCode.INVALID_REQUEST_DATA,
                        List.of(new FieldErrorResponse("platform", "Chọn nền tảng thiết bị")));
            }
            Instant now = clock.instant();
            // Máy đăng nhập người khác thì token chuyển sang người đó
            deviceTokenRepository
                    .findByToken(token)
                    .ifPresentOrElse(
                            d -> d.assignTo(currentUser.userId(), request.platform(), now),
                            () -> deviceTokenRepository.save(
                                    DeviceToken.of(currentUser.userId(), token, request.platform(), now)));
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void unregisterDevice(CurrentUser currentUser, DeviceTokenRequest request) {
        String logPrefix = LOG_PREFIX + "|unregisterDevice|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            String token = checkToken(request);
            deviceTokenRepository
                    .findByToken(token)
                    .filter(d -> Objects.equals(d.getUserId(), currentUser.userId()))
                    .ifPresent(deviceTokenRepository::delete);
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private NotificationListResponse listOf(Long userId, int limit) {
        int size = limit <= 0 ? DEFAULT_LIMIT : Math.min(limit, MAX_LIMIT);
        List<NotificationResponse> items =
                notificationRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId, PageRequest.of(0, size)).stream()
                        .map(NotificationServiceImpl::toView)
                        .toList();
        return new NotificationListResponse(items, notificationRepository.countByUserIdAndReadAtIsNull(userId));
    }

    private static String checkToken(DeviceTokenRequest request) {
        String token = request == null || request.token() == null
                ? ""
                : request.token().trim();
        if (token.isEmpty() || token.length() > TOKEN_MAX) {
            throw GlobalException.withFieldErrors(
                    ApiCode.INVALID_REQUEST_DATA,
                    List.of(new FieldErrorResponse("token", "Thiếu hoặc sai token thiết bị (tối đa 512 ký tự)")));
        }
        return token;
    }

    private static NotificationResponse toView(Notification n) {
        return new NotificationResponse(
                n.getId(),
                n.getType(),
                n.getTitle(),
                n.getBody(),
                n.getChildId(),
                n.getCreatedAt(),
                n.getReadAt(),
                n.getLink(),
                n.getAnnouncementId(),
                n.getType().typeLabel());
    }

    private static String truncate(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
