package com.carenest.service.meals.impl;

import com.carenest.dto.meals.InspectionDayResponse;
import com.carenest.dto.meals.InspectionReopenRequest;
import com.carenest.dto.meals.InspectionSaveRequest;
import com.carenest.dto.meals.InspectionSheetResponse;
import com.carenest.dto.meals.InspectionSignRequest;
import com.carenest.entity.meals.InspectionEvent;
import com.carenest.entity.meals.InspectionSheet;
import com.carenest.entity.meals.InspectionSignature;
import com.carenest.entity.meals.MealCount;
import com.carenest.exception.GlobalException;
import com.carenest.repository.meals.FoodSampleRepository;
import com.carenest.repository.meals.InspectionSheetRepository;
import com.carenest.repository.meals.MealCountRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.CampusAccessPolicy;
import com.carenest.service.meals.InspectionService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.FoodSampleStatus;
import com.carenest.utils.enums.InspectionStatus;
import com.carenest.utils.enums.InspectionTab;
import com.carenest.utils.enums.Permission;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class InspectionServiceImpl implements InspectionService {
    private static final String LOG_PREFIX = "[InspectionServiceImpl]";
    private static final int MIN_REASON = 3;
    private static final Set<String> HEADER_KEYS = Set.of("place", "checkedAt");
    private static final int MAX_SIGNER_NAME = 100;

    private final InspectionSheetRepository sheetRepository;
    private final FoodSampleRepository campusLookup;
    private final InspectionSkeleton skeleton;
    private final MealCountRepository mealCountRepository;
    private final CampusAccessPolicy campusAccessPolicy;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public InspectionDayResponse getDay(CurrentUser currentUser, Long campusId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|getDay|userId=" + currentUser.userId() + "|campusId=" + campusId;
        log.info("{}|START", logPrefix);
        try {
            requireCampus(campusId);
            campusAccessPolicy.checkCanReadCampus(currentUser, campusId);
            LocalDate day = date == null ? LocalDate.now(clock) : date;
            Map<InspectionTab, InspectionSheet> saved = new EnumMap<>(InspectionTab.class);
            sheetRepository.findByCampusIdAndSheetDate(campusId, day).forEach(s -> saved.put(s.getTab(), s));
            List<InspectionSheetResponse> sheets = new ArrayList<>();
            for (InspectionTab tab : InspectionTab.values()) {
                sheets.add(view(tab, saved.get(tab), campusId, day));
            }
            InspectionDayResponse response =
                    new InspectionDayResponse(campusId, day, canEdit(currentUser, campusId), sheets);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public InspectionSheetResponse save(
            CurrentUser currentUser, Long campusId, LocalDate date, InspectionTab tab, InspectionSaveRequest request) {
        String logPrefix =
                LOG_PREFIX + "|save|userId=" + currentUser.userId() + "|campusId=" + campusId + "|tab=" + tab;
        log.info("{}|START", logPrefix);
        try {
            Instant now = clock.instant();
            requireWritable(currentUser, campusId, date);
            // INS-05: ngày đã qua vẫn ghi được nhưng phải có lý do, lý do vào lịch sử biên bản
            String pastReason = date.isBefore(LocalDate.now(clock)) ? requireReason(request.reason()) : null;
            InspectionSheet sheet = lockedSheet(campusId, date, tab);
            if (sheet != null && sheet.isSigned()) {
                throw GlobalException.of(ApiCode.INSPECTION_SIGNED);
            }
            int current = sheet == null ? 0 : sheet.getDocVersion();
            if (request.expectedVersion() != current) {
                throw GlobalException.of(ApiCode.INSPECTION_STALE);
            }
            List<Map<String, Object>> rows = InspectionColumns.sanitize(tab, request.rows());
            if (sheet == null) {
                sheet = InspectionSheet.draft(campusId, date, tab, now);
            }
            sheet.saveDraft(cleanHeader(request.header()), rows, currentUser.userId(), now);
            if (pastReason != null) {
                sheet.recordPastEdit(new InspectionEvent(
                        InspectionEvent.PAST_EDITED, currentUser.userId(), currentUser.fullName(), now, pastReason));
            }
            InspectionSheet saved = sheetRepository.saveAndFlush(sheet);
            log.info("{}|version={}|END", logPrefix, saved.getDocVersion());
            return view(tab, saved, campusId, date);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public InspectionSheetResponse sign(
            CurrentUser currentUser, Long campusId, LocalDate date, InspectionTab tab, InspectionSignRequest request) {
        String logPrefix =
                LOG_PREFIX + "|sign|userId=" + currentUser.userId() + "|campusId=" + campusId + "|tab=" + tab;
        log.info("{}|START", logPrefix);
        try {
            Instant now = clock.instant();
            requireWritable(currentUser, campusId, date);
            InspectionSheet sheet = lockedSheet(campusId, date, tab);
            if (sheet == null || sheet.getSheetRows().isEmpty()) {
                throw GlobalException.of(ApiCode.INSPECTION_NOT_SAVED);
            }
            if (sheet.isSigned()) {
                throw GlobalException.of(ApiCode.INSPECTION_SIGNED);
            }
            if (signBlockedReason(tab, campusId, date) != null) {
                throw GlobalException.of(
                        ApiCode.INSPECTION_MEAL_COUNT_UNCONFIRMED, date.format(DateTimeFormatter.ofPattern("dd/MM")));
            }
            // NUT-21/INS-02: sổ M5 soát toàn bộ mẫu của ngày ⇒ phải duyệt hết mẫu chờ của ngày trước khi ký
            if (tab == InspectionTab.SAMPLE) {
                long pending =
                        campusLookup.countByCampusIdAndSampleDateAndStatus(campusId, date, FoodSampleStatus.RECORDED);
                if (pending > 0) {
                    throw GlobalException.of(ApiCode.INSPECTION_SAMPLE_PENDING, pending);
                }
            }
            // Client chỉ lưu ô PHT nhập: bản chụp phải gộp ô hệ thống (tên món, suất...) từ nguồn lúc ký (INS-03)
            List<Map<String, Object>> rows = merge(tab, skeleton.rows(tab, campusId, date), sheet.getSheetRows());
            if (tab.requiresSensory()) {
                int missing = InspectionColumns.sensoryMissing(rows);
                if (missing > 0) {
                    throw GlobalException.of(ApiCode.INSPECTION_SENSORY_MISSING, missing);
                }
                int withoutAction = InspectionColumns.actionMissing(rows);
                if (withoutAction > 0) {
                    throw GlobalException.of(ApiCode.INSPECTION_ACTION_MISSING, withoutAction);
                }
            }
            // INS-03: không lưu ảnh chữ ký; tên trống ⇒ bản in chừa chỗ để trường ký tay
            InspectionSignature signature = new InspectionSignature(
                    currentUser.userId(), currentUser.fullName(), signerName(request), now, sheet.getDocVersion());
            InspectionEvent event = new InspectionEvent(
                    InspectionEvent.SIGNED, currentUser.userId(), currentUser.fullName(), now, null);
            sheet.sign(signature, event, rows, now);
            sheetRepository.saveAndFlush(sheet);
            log.info("{}|version={}|END", logPrefix, sheet.getDocVersion());
            return view(tab, sheet, campusId, date);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public InspectionSheetResponse reopen(
            CurrentUser currentUser,
            Long campusId,
            LocalDate date,
            InspectionTab tab,
            InspectionReopenRequest request) {
        String logPrefix =
                LOG_PREFIX + "|reopen|userId=" + currentUser.userId() + "|campusId=" + campusId + "|tab=" + tab;
        log.info("{}|START", logPrefix);
        try {
            Instant now = clock.instant();
            // INS-04: sửa lại luôn cần lý do, kể cả ngày đã qua (INS-05)
            requireEdit(currentUser, campusId);
            requireCampus(campusId);
            String reason = requireReason(request == null ? null : request.reason());
            InspectionSheet sheet = lockedSheet(campusId, date, tab);
            if (sheet == null || !sheet.isSigned()) {
                throw GlobalException.of(ApiCode.INSPECTION_NOT_SIGNED);
            }
            InspectionEvent event = new InspectionEvent(
                    InspectionEvent.REOPENED, currentUser.userId(), currentUser.fullName(), now, reason);
            sheet.reopen(event, currentUser.userId(), now);
            sheetRepository.saveAndFlush(sheet);
            log.info("{}|version={}|END", logPrefix, sheet.getDocVersion());
            return view(tab, sheet, campusId, date);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    /** Bản trả về: đã ký ⇒ bản chụp lúc ký; nháp ⇒ nguồn mới nhất gộp với ô PHT đã nhập; chưa lưu ⇒ khung nguồn. */
    private InspectionSheetResponse view(InspectionTab tab, InspectionSheet sheet, Long campusId, LocalDate date) {
        if (sheet == null) {
            return new InspectionSheetResponse(
                    tab,
                    InspectionStatus.DRAFT,
                    0,
                    false,
                    Map.of(),
                    skeleton.rows(tab, campusId, date),
                    null,
                    List.of(),
                    null,
                    signBlockedReason(tab, campusId, date));
        }
        List<Map<String, Object>> rows = sheet.isSigned()
                ? sheet.getSnapshot()
                : merge(tab, skeleton.rows(tab, campusId, date), sheet.getSheetRows());
        InspectionSignature signature = sheet.getSignature();
        return new InspectionSheetResponse(
                tab,
                sheet.getStatus(),
                sheet.getDocVersion(),
                true,
                sheet.getHeader(),
                rows,
                signature == null
                        ? null
                        : new InspectionSheetResponse.Signature(
                                signature.signedBy(),
                                signature.signedByName(),
                                signature.signerName(),
                                signature.signedAt(),
                                signature.documentVersion()),
                sheet.getHistory().stream()
                        .map(e -> new InspectionSheetResponse.Event(e.action(), e.actorName(), e.at(), e.note()))
                        .toList(),
                sheet.getUpdatedAt(),
                sheet.isSigned() ? null : signBlockedReason(tab, campusId, date));
    }

    /**
     * Biên bản chế biến, chia ăn ghi số suất đã chốt: sổ báo ăn của điểm trường–ngày phải xác nhận xong (không còn bữa chờ
     * xác nhận) mới ký, nếu không biên bản chốt số suất 0 rồi lại khóa luôn việc xác nhận sổ (INS-03).
     */
    private String signBlockedReason(InspectionTab tab, Long campusId, LocalDate date) {
        if (tab != InspectionTab.PROCESS && tab != InspectionTab.SERVE) {
            return null;
        }
        List<MealCount> counts = mealCountRepository.findByCampusIdAndDate(campusId, date);
        boolean confirmed = !counts.isEmpty() && counts.stream().allMatch(c -> c.isConfirmed() && !c.hasPending());
        return confirmed ? null : "Sổ báo ăn ngày này chưa xác nhận, xác nhận suất ăn xong mới ký được biên bản";
    }

    /**
     * Ô hệ thống lấy lại từ nguồn mới nhất, ô PHT đã nhập giữ nguyên, dòng nguồn mới thêm vào cuối khung. Dòng PHT đã
     * lưu mà nguồn không còn (thực đơn đổi) vẫn giữ để không mất dữ liệu đã nhập (INS-04).
     */
    private static List<Map<String, Object>> merge(
            InspectionTab tab, List<Map<String, Object>> source, List<Map<String, Object>> saved) {
        Set<String> systemKeys = InspectionColumns.systemKeys(tab);
        Map<String, Map<String, Object>> savedByKey = new LinkedHashMap<>();
        saved.forEach(row -> savedByKey.put((String) row.get(InspectionColumns.KEY), row));
        List<Map<String, Object>> merged = new ArrayList<>();
        for (Map<String, Object> fresh : source) {
            Map<String, Object> previous = savedByKey.remove((String) fresh.get(InspectionColumns.KEY));
            Map<String, Object> row = new LinkedHashMap<>(fresh);
            if (previous != null) {
                previous.forEach((key, value) -> {
                    if (!systemKeys.contains(key)) {
                        row.put(key, value);
                    }
                });
            }
            merged.add(row);
        }
        merged.addAll(savedByKey.values());
        return merged;
    }

    private static String signerName(InspectionSignRequest request) {
        String name = request == null || request.signerName() == null
                ? ""
                : request.signerName().strip();
        if (name.length() > MAX_SIGNER_NAME) {
            throw GlobalException.of(ApiCode.INSPECTION_SIGNER_NAME_INVALID, MAX_SIGNER_NAME);
        }
        return name.isEmpty() ? null : name;
    }

    private Map<String, Object> cleanHeader(Map<String, Object> header) {
        Map<String, Object> clean = new LinkedHashMap<>();
        if (header != null) {
            header.forEach((key, value) -> {
                if (value == null) {
                    return;
                }
                if (!HEADER_KEYS.contains(key) || !(value instanceof String text) || text.length() > 200) {
                    throw GlobalException.of(ApiCode.INSPECTION_ROW_INVALID, "header." + key);
                }
                clean.put(key, text);
            });
        }
        return clean;
    }

    /** Khóa điểm trường để hai người cùng ghi một mẫu chạy tuần tự, rồi đọc biên bản (null nếu chưa có). */
    private InspectionSheet lockedSheet(Long campusId, LocalDate date, InspectionTab tab) {
        sheetRepository.lockCampus(campusId);
        return sheetRepository
                .findByCampusIdAndSheetDateAndTab(campusId, date, tab)
                .orElse(null);
    }

    private static String requireReason(String raw) {
        String reason = raw == null ? "" : raw.strip();
        if (reason.length() < MIN_REASON) {
            throw GlobalException.of(ApiCode.INSPECTION_REASON_REQUIRED);
        }
        return reason;
    }

    private void requireWritable(CurrentUser currentUser, Long campusId, LocalDate date) {
        requireEdit(currentUser, campusId);
        requireCampus(campusId);
        if (date == null || date.isAfter(LocalDate.now(clock))) {
            throw GlobalException.of(ApiCode.INSPECTION_DATE_FUTURE);
        }
    }

    private void requireEdit(CurrentUser currentUser, Long campusId) {
        if (!canEdit(currentUser, campusId)) {
            throw GlobalException.of(ApiCode.INSPECTION_ACCESS_DENIED);
        }
    }

    // INS-01, AUTH-20: FOOD_SAFETY_APPROVE theo điểm trường (HT mọi điểm trường; PHT điểm trường được giao hoặc cả
    // trường)
    private boolean canEdit(CurrentUser currentUser, Long campusId) {
        return campusAccessPolicy.canEditCampus(currentUser, Permission.FOOD_SAFETY_APPROVE, campusId);
    }

    private void requireCampus(Long campusId) {
        if (!campusLookup.campusExists(campusId)) {
            throw GlobalException.of(ApiCode.CAMPUS_NOT_FOUND);
        }
    }
}
