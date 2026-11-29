package com.carenest.service.account.impl;

import com.carenest.dto.organization.SchoolYearDetailResponse;
import com.carenest.entity.account.PermissionChangeLog;
import com.carenest.entity.account.UserPermissionOverride;
import com.carenest.repository.account.PermissionChangeLogRepository;
import com.carenest.repository.account.UserPermissionOverrideRepository;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.utils.enums.PermissionState;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * AUTH-30: việc HT giao riêng cho từng người hết hiệu lực khi năm học của nó đóng. Quyền đã không được tính từ lúc năm
 * đóng (lọc theo năm đang hoạt động); lớp này ghi lịch sử "hết hạn" rồi xoá dòng để HT giao lại cho năm mới.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PermissionYearExpiry {
    private static final String LOG_PREFIX = "[PermissionYearExpiry]";
    private static final String REASON_PREFIX = "Hết hạn cùng năm học ";

    private final UserPermissionOverrideRepository overrideRepository;
    private final PermissionChangeLogRepository changeLogRepository;
    private final SchoolYearService schoolYearService;

    /** Chạy định kỳ; lần sau ghi bù nếu lần trước lỗi. */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1M")
    @Transactional
    public void expireClosedYears() {
        String logPrefix = LOG_PREFIX + "|expireClosedYears";
        log.info("{}|START", logPrefix);
        try {
            int expired = expire(overrideRepository.findExpired());
            log.info("{}|expired={}|END", logPrefix, expired);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    /** Dọn dòng hết hạn của một người trước khi HT lưu giao riêng mới, để không vướng unique (người, mã quyền). */
    @Transactional
    public int expireForUser(Long userId) {
        String logPrefix = LOG_PREFIX + "|expireForUser|userId=" + userId;
        log.info("{}|START", logPrefix);
        try {
            int expired = expire(overrideRepository.findExpiredByUserId(userId));
            log.info("{}|expired={}|END", logPrefix, expired);
            return expired;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private int expire(List<UserPermissionOverride> rows) {
        Map<Long, List<UserPermissionOverride>> byYear = new LinkedHashMap<>();
        rows.forEach(row -> byYear.computeIfAbsent(row.getSchoolYearId(), id -> new ArrayList<>())
                .add(row));
        List<PermissionChangeLog> changes = new ArrayList<>();
        List<UserPermissionOverride> toDelete = new ArrayList<>();
        for (Map.Entry<Long, List<UserPermissionOverride>> entry : byYear.entrySet()) {
            SchoolYearDetailResponse year =
                    schoolYearService.findSchoolYearDetail(entry.getKey()).orElse(null);
            if (year == null) {
                continue;
            }
            toDelete.addAll(entry.getValue());
            UUID batchId = UUID.randomUUID();
            String reason = REASON_PREFIX + year.name();
            for (UserPermissionOverride row : entry.getValue()) {
                // Năm đóng tự động từ dữ liệu cũ có thể không có người đóng: ghi nhận người đã giao
                Long actorUserId = year.closedBy() != null ? year.closedBy() : row.getCreatedBy();
                changes.add(PermissionChangeLog.forUser(
                                batchId,
                                actorUserId,
                                row.getUserId(),
                                row.getPermissionCode(),
                                PermissionState.of(row.getEffect()),
                                PermissionState.of(null),
                                reason)
                        .withScopes(row.getScope(), null)
                        .withCampuses(row.getCampusId(), null));
            }
        }
        if (changes.isEmpty()) {
            return 0;
        }
        changeLogRepository.saveAll(changes);
        overrideRepository.deleteAll(toDelete);
        overrideRepository.flush();
        return changes.size();
    }
}
