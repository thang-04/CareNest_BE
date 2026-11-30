package com.carenest.service.meals.impl;

import com.carenest.dto.attendance.DayInfoResponse;
import com.carenest.dto.common.FileUrlResponse;
import com.carenest.dto.meals.MealPhotoResponse;
import com.carenest.dto.meals.MealPhotoWindowResponse;
import com.carenest.dto.meals.MealPhotoWindowsRequest;
import com.carenest.entity.meals.MealPhoto;
import com.carenest.entity.meals.MealPhotoSettings;
import com.carenest.entity.meals.MealPhotoWindow;
import com.carenest.exception.GlobalException;
import com.carenest.integration.storage.FileStorage;
import com.carenest.repository.meals.MealPhotoRepository;
import com.carenest.repository.meals.MealPhotoSettingsRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.attendance.AttendanceService;
import com.carenest.service.meals.MealPhotoService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.FileCategory;
import com.carenest.utils.enums.MealSession;
import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class MealPhotoServiceImpl implements MealPhotoService {
    private static final String LOG_PREFIX = "[MealPhotoServiceImpl]";

    private final MealPhotoSettingsRepository settingsRepository;
    private final MealPhotoRepository photoRepository;
    private final FileStorage storageService;
    private final StaffAssignmentService staffAssignmentService;
    private final AttendanceService attendanceService;
    private final KitchenAccess kitchenAccess;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public List<MealPhotoWindowResponse> getWindows(CurrentUser currentUser) {
        String logPrefix = LOG_PREFIX + "|getWindows|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            kitchenAccess.checkCanRead(currentUser);
            List<MealPhotoWindowResponse> response = toResponses(settings());
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public List<MealPhotoWindowResponse> updateWindows(CurrentUser currentUser, MealPhotoWindowsRequest request) {
        String logPrefix = LOG_PREFIX + "|updateWindows|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            // NUT-16: khung giờ là phần cố định của Hiệu trưởng, không giao được
            if (!currentUser.hasRole(CareNestRole.PRINCIPAL)
                    || !staffAssignmentService.hasActivePrincipalAssignment(
                            currentUser.userId(), LocalDate.now(clock))) {
                throw GlobalException.of(ApiCode.MEAL_PHOTO_WINDOW_FORBIDDEN);
            }
            Set<MealSession> seen = EnumSet.noneOf(MealSession.class);
            for (MealPhotoWindowsRequest.WindowInput input : request.windows()) {
                if (!input.startTime().isBefore(input.endTime()) || !seen.add(input.session())) {
                    throw GlobalException.of(ApiCode.MEAL_PHOTO_WINDOW_INVALID);
                }
            }
            var now = clock.instant();
            MealPhotoSettings settings = settings();
            settings.replaceWindows(request.windows().stream()
                    .map(input -> new MealPhotoWindow(
                            input.session(), input.startTime(), input.endTime(), currentUser.userId(), now))
                    .toList());
            settingsRepository.flush();
            List<MealPhotoWindowResponse> response = toResponses(settings);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public MealPhotoResponse uploadPhoto(
            CurrentUser currentUser, MealSession session, MultipartFile file, UUID captureId) {
        String logPrefix = LOG_PREFIX + "|uploadPhoto|userId=" + currentUser.userId() + "|session=" + session;
        log.info("{}|START", logPrefix);
        try {
            Long campusId = kitchenAccess.resolveWriteCampus(currentUser);
            inspect(file);
            LocalDate today = LocalDate.now(clock);
            photoRepository.lockCampus(campusId);
            if (captureId != null) {
                var previous = photoRepository.findByCampusIdAndPhotoDateAndSessionAndCaptureId(
                        campusId, today, session, captureId);
                if (previous.isPresent()) return toResponse(previous.get());
            }
            // NUT-16: ngày nghỉ, lễ, cuối tuần không có bữa ăn nên không đăng ảnh
            DayInfoResponse dayInfo = attendanceService.getActiveYearDayInfo(LocalDate.now(clock));
            if (dayInfo == null || !dayInfo.schoolDay()) {
                throw GlobalException.of(ApiCode.MEAL_PHOTO_NOT_SCHOOL_DAY);
            }
            // NUT-16: chỉ đăng ảnh của hôm nay trong khung giờ HT cấu hình; chưa cấu hình thì chưa đăng được
            MealPhotoWindow window = settings()
                    .window(session)
                    .orElseThrow(() -> GlobalException.of(ApiCode.MEAL_PHOTO_WINDOW_NOT_CONFIGURED, label(session)));
            if (!window.contains(LocalTime.now(clock))) {
                throw GlobalException.of(ApiCode.MEAL_PHOTO_OUT_OF_WINDOW, label(session));
            }
            if (photoRepository.countByCampusIdAndPhotoDateAndSession(campusId, today, session) >= 5) {
                throw GlobalException.of(ApiCode.MEAL_PHOTO_LIMIT);
            }
            FileStorage.StoredFile stored = store(campusId, file);
            String newKey = stored.key();
            removeFileOnCompletion(newKey, TransactionSynchronization.STATUS_ROLLED_BACK);
            MealPhoto photo = MealPhoto.of(campusId, today, session);
            photo.identifyCapture(captureId);
            photo.replaceFile(newKey, stored.contentType(), stored.size(), currentUser.userId(), clock.instant());
            MealPhoto saved = photoRepository.saveAndFlush(photo);
            MealPhotoResponse response = toResponse(saved);
            log.info("{}|photoId={}|END", logPrefix, saved.getId());
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void deletePhoto(CurrentUser currentUser, Long photoId) {
        Long campusId = kitchenAccess.resolveWriteCampus(currentUser);
        photoRepository.lockCampus(campusId);
        MealPhoto photo = photoRepository
                .findById(photoId)
                .filter(p ->
                        campusId.equals(p.getCampusId()) && LocalDate.now(clock).equals(p.getPhotoDate()))
                .orElseThrow(() -> GlobalException.of(ApiCode.MEAL_PHOTO_NOT_FOUND));
        photoRepository.delete(photo);
        removeFileOnCompletion(photo.getStorageKey(), TransactionSynchronization.STATUS_COMMITTED);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MealPhotoResponse> getPhotos(CurrentUser currentUser, Long campusId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|getPhotos|userId=" + currentUser.userId() + "|campusId=" + campusId;
        log.info("{}|START", logPrefix);
        try {
            Long campus = kitchenAccess.resolveReadCampus(currentUser, campusId);
            LocalDate day = date == null ? LocalDate.now(clock) : date;
            List<MealPhotoResponse> response =
                    photoRepository.findByCampusIdAndPhotoDateOrderBySessionAscIdAsc(campus, day).stream()
                            .map(MealPhotoServiceImpl::toResponse)
                            .toList();
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Content getPhotoContent(CurrentUser currentUser, Long photoId) {
        String logPrefix = LOG_PREFIX + "|getPhotoContent|userId=" + currentUser.userId() + "|photoId=" + photoId;
        log.info("{}|START", logPrefix);
        try {
            MealPhoto photo = readablePhoto(currentUser, photoId);
            Content content =
                    new Content(storageService.load(FileCategory.MEAL, photo.getStorageKey()), photo.getContentType());
            log.info("{}|END", logPrefix);
            return content;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public FileUrlResponse getPhotoUrl(CurrentUser currentUser, Long photoId) {
        String logPrefix = LOG_PREFIX + "|getPhotoUrl|userId=" + currentUser.userId() + "|photoId=" + photoId;
        log.info("{}|START", logPrefix);
        try {
            MealPhoto photo = readablePhoto(currentUser, photoId);
            var url = storageService.presignGet(FileCategory.MEAL, photo.getStorageKey(), photo.getContentType(), null);
            FileUrlResponse result = new FileUrlResponse(url.url(), url.expiresAt());
            log.info("{}|END", logPrefix);
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private MealPhoto readablePhoto(CurrentUser currentUser, Long photoId) {
        MealPhoto photo =
                photoRepository.findById(photoId).orElseThrow(() -> GlobalException.of(ApiCode.MEAL_PHOTO_NOT_FOUND));
        kitchenAccess.resolveReadCampus(currentUser, photo.getCampusId());
        return photo;
    }

    private MealPhotoSettings settings() {
        return settingsRepository
                .findById(MealPhotoSettings.SINGLETON_ID)
                .orElseThrow(() -> new IllegalStateException("edu_settings singleton row is missing"));
    }

    private static List<MealPhotoWindowResponse> toResponses(MealPhotoSettings settings) {
        return settings.getWindows().stream()
                .map(w -> new MealPhotoWindowResponse(w.session(), w.startTime(), w.endTime()))
                .toList();
    }

    private static MealPhotoResponse toResponse(MealPhoto photo) {
        return new MealPhotoResponse(
                photo.getId(),
                photo.getCampusId(),
                photo.getPhotoDate(),
                photo.getSession(),
                photo.getContentType(),
                photo.getSizeBytes(),
                photo.getUploadedBy(),
                photo.getUploadedAt());
    }

    /** Chặn sớm tệp rỗng/quá lớn trước khi kiểm khung giờ; định dạng kiểm theo nội dung lúc lưu. */
    private void inspect(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw GlobalException.of(ApiCode.MEAL_PHOTO_INVALID);
        }
        storageService.checkSize(FileCategory.MEAL, null, file.getSize());
    }

    /** JPEG/PNG/WebP theo byte đầu tệp (không tin Content-Type client gửi), giới hạn theo cấu hình kho. */
    private FileStorage.StoredFile store(Long campusId, MultipartFile file) {
        try {
            return storageService.store(FileCategory.MEAL, campusId, file.getBytes());
        } catch (IOException ex) {
            throw GlobalException.withCause(ApiCode.FILE_UNREADABLE, ex);
        }
    }

    private void removeFileOnCompletion(String key, int expectedStatus) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != expectedStatus) {
                    return;
                }
                try {
                    storageService.remove(FileCategory.MEAL, key);
                } catch (RuntimeException ex) {
                    log.warn(
                            "{}|cleanupFile|ERROR|type={}",
                            LOG_PREFIX,
                            ex.getClass().getSimpleName());
                }
            }
        });
    }

    private static String label(MealSession session) {
        return switch (session) {
            case MORNING -> "sáng";
            case LUNCH -> "trưa";
            case AFTERNOON -> "chiều";
        };
    }
}
