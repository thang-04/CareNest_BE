package com.carenest.service.meals.impl;

import com.carenest.dto.meals.DryIntakeRequest;
import com.carenest.dto.meals.FreshCheckRequest;
import com.carenest.dto.meals.FreshCheckResponse;
import com.carenest.dto.meals.FreshForecastRequest;
import com.carenest.dto.meals.FreshForecastResponse;
import com.carenest.dto.meals.FreshForecastSummaryResponse;
import com.carenest.dto.meals.FreshForecastUpdateRequest;
import com.carenest.dto.meals.StockReceiptResponse;
import com.carenest.dto.organization.AgeGroupDetailResponse;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.entity.meals.Food;
import com.carenest.entity.meals.FreshCheck;
import com.carenest.entity.meals.FreshCheckLine;
import com.carenest.entity.meals.FreshForecast;
import com.carenest.entity.meals.FreshForecastCount;
import com.carenest.entity.meals.FreshForecastDryOrder;
import com.carenest.entity.meals.FreshForecastLine;
import com.carenest.entity.meals.MealCount;
import com.carenest.entity.meals.MealPlanDay;
import com.carenest.entity.meals.MealPlanWeek;
import com.carenest.entity.meals.Supplier;
import com.carenest.exception.GlobalException;
import com.carenest.mapper.meals.StockMapper;
import com.carenest.repository.meals.FoodRepository;
import com.carenest.repository.meals.FreshCheckRepository;
import com.carenest.repository.meals.FreshForecastRepository;
import com.carenest.repository.meals.MealCountRepository;
import com.carenest.repository.meals.MealPlanWeekRepository;
import com.carenest.repository.meals.SupplierRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.CampusAccessPolicy;
import com.carenest.service.meals.FoodPriceService;
import com.carenest.service.meals.FoodPriceService.FoodPriceBook;
import com.carenest.service.meals.FreshGoodsService;
import com.carenest.service.meals.StockReceiptService;
import com.carenest.service.organization.AgeGroupService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CatalogStatus;
import com.carenest.utils.enums.FoodStorage;
import com.carenest.utils.enums.FreshCheckHandling;
import com.carenest.utils.enums.FreshCheckLock;
import com.carenest.utils.enums.FreshCheckResult;
import com.carenest.utils.enums.FreshCheckSource;
import com.carenest.utils.enums.InspectionTab;
import com.carenest.utils.enums.Permission;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class FreshGoodsServiceImpl implements FreshGoodsService {
    private static final String LOG_PREFIX = "[FreshGoodsServiceImpl]";
    private static final String NONE = "NONE";
    private static final int MAX_PERIOD_DAYS = 31;
    private static final DateTimeFormatter DAY_MONTH = DateTimeFormatter.ofPattern("dd/MM");
    private static final int ROUND_FORECAST = 1;
    private static final int ROUND_SERVINGS = 2;
    private static final String AUTO_FORECAST_NOTE = "Lập tự động khi công bố thực đơn";
    private static final String NO_FORECAST_REASON = "Chưa có bản dự trù hàng tươi cho ngày này";
    private static final String DRAFT_FORECAST_REASON = "Bản dự trù chưa chốt, chốt bản dự trù trước khi kiểm nhận";
    private static final String DAY_OFF_REASON = "Ngày nghỉ, không phục vụ bữa";
    private static final String MENU_NOT_PUBLISHED_REASON = "Thực đơn tuần chưa công bố";
    private static final String COUNT_NOT_CONFIRMED_REASON = "Suất ăn của ngày chưa được xác nhận";

    private final FreshForecastRepository forecastRepository;
    private final FreshCheckRepository checkRepository;
    private final BoardingWriteGuard writeGuard;
    private final SupplierRepository supplierRepository;
    private final MealPlanWeekRepository weekRepository;
    private final MealCountRepository mealCountRepository;
    private final FreshForecastCounts forecastCounts;
    private final FoodRepository foodRepository;
    private final MealDemandCalculator demandCalculator;
    private final DayDemand dayDemand;
    private final DayBalanceReader balanceReader;
    private final ClassroomService classroomService;
    private final DryStockOutlook dryStockOutlook;
    private final AgeGroupService ageGroupService;
    private final CampusAccessPolicy campusAccessPolicy;
    private final StockReceiptService stockReceiptService;
    private final StockMapper stockMapper;
    private final FoodPriceService foodPriceService;
    private final Clock clock;

    /**
     * Một ngày của kỳ: {@code day} null khi nghỉ hoặc chưa có thực đơn; {@code menuMissing}: ngày học chưa có thực đơn (chưa
     * biết có bữa gì nên không được coi như ngày nghỉ); {@code balanceMissing}: có bữa, chưa cân đối lần 1.
     */
    private record DayInfo(
            LocalDate date,
            boolean off,
            String planStatus,
            MealPlanDay day,
            boolean menuMissing,
            boolean balanceMissing) {
        DayInfo withBalanceMissing(boolean missing) {
            return new DayInfo(date, off, planStatus, day, menuMissing, missing);
        }

        boolean served() {
            return day != null && !day.getItems().isEmpty();
        }
    }

    private static final String BALANCE_ROUND2_MISSING_REASON = "Chưa cân đối khẩu phần lần 2";
    private static final String BALANCE_STALE_REASON = "Suất ăn hoặc thực đơn đã đổi, cân đối lại lần 2";
    private static final String ROUND1_MISSING_REASON = "Chưa kiểm nhận lần 1";

    private record Calculated(
            FreshForecast forecast,
            List<DayInfo> days,
            List<AgeGroupDetailResponse> ageGroups,
            List<FreshForecastCount> counts) {}

    /** Căn cứ tính lượng cần nhận lần 2: ngày nghỉ, lý do chưa kiểm được (null = được), ngày thực đơn và sổ báo ăn. */
    private record ConfirmedBasis(boolean dayOff, String blockedReason, MealPlanDay day, List<MealCount> counts) {}

    /**
     * Lượng cần nhận của một lần kiểm: foodId → lượng (đơn vị gốc). {@code received1} khác null ⇒ lần 2 theo bản cân đối:
     * số đã nhận lần 1 của từng thực phẩm, dùng để xử lý chênh lệch. {@code confirmed}: lần 1, lượng của ngày trong bản dự
     * trù đã chốt (null ⇒ không có bản chốt).
     */
    private record Expected(
            boolean available,
            String reason,
            FreshCheckSource source,
            Long forecastId,
            Map<Long, BigDecimal> lines,
            Map<Long, BigDecimal> received1,
            Map<Long, BigDecimal> confirmed) {

        static Expected unavailable(FreshCheckSource source, String reason) {
            return new Expected(false, reason, source, null, Map.of(), null, null);
        }

        // Giữ id bản nháp để màn kiểm nhận mở được bản dự trù cần chốt
        static Expected draftForecast(Long forecastId) {
            return new Expected(
                    false, DRAFT_FORECAST_REASON, FreshCheckSource.FORECAST, forecastId, Map.of(), null, null);
        }

        BigDecimal round1Of(Long foodId) {
            return received1 == null ? null : received1.getOrDefault(foodId, BigDecimal.ZERO);
        }

        BigDecimal confirmedOf(Long foodId) {
            return confirmed == null ? null : confirmed.get(foodId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<FreshForecastSummaryResponse> getForecasts(CurrentUser currentUser, Long campusId) {
        String logPrefix = LOG_PREFIX + "|getForecasts|userId=" + currentUser.userId() + "|campusId=" + campusId;
        log.info("{}|START", logPrefix);
        try {
            campusAccessPolicy.checkCanReadCampus(currentUser, campusId);
            List<FreshForecast> forecasts = forecastRepository.findByCampusIdOrderByCreatedAtDescIdDesc(campusId);
            List<Long> confirmedIds = forecasts.stream()
                    .filter(f -> !f.isDraft())
                    .map(FreshForecast::getId)
                    .toList();
            Map<Long, Long> foodCounts = confirmedIds.isEmpty()
                    ? Map.of()
                    : forecastRepository.countFoods(confirmedIds).stream()
                            .collect(Collectors.toMap(
                                    FreshForecastRepository.FoodCount::getForecastId,
                                    FreshForecastRepository.FoodCount::getFoodCount));
            Set<Long> inUse = forecasts.isEmpty()
                    ? Set.of()
                    : Set.copyOf(checkRepository.findUsedForecastIds(
                            forecasts.stream().map(FreshForecast::getId).toList()));
            List<FreshForecastSummaryResponse> response = forecasts.stream()
                    .map(f -> new FreshForecastSummaryResponse(
                            f.getId(),
                            f.getCampusId(),
                            f.getPeriodFrom(),
                            f.getPeriodTo(),
                            f.getNote(),
                            f.isDraft()
                                    ? draftFoodCount(f)
                                    : foodCounts.getOrDefault(f.getId(), 0L).intValue(),
                            f.getCreatedAt(),
                            f.isDraft() && !inUse.contains(f.getId()),
                            f.getStatus().name(),
                            f.getConfirmedAt()))
                    .toList();
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    // Nháp không lưu dòng hàng tươi nên đếm theo cân đối lần 1 hiện tại
    private int draftFoodCount(FreshForecast draft) {
        return (int) calculateDraft(draft).forecast().getLines().stream()
                .map(FreshForecastLine::getFoodId)
                .distinct()
                .count();
    }

    @Override
    @Transactional(readOnly = true)
    public FreshForecastResponse previewForecast(CurrentUser currentUser, FreshForecastRequest request) {
        String logPrefix =
                LOG_PREFIX + "|previewForecast|userId=" + currentUser.userId() + "|campusId=" + request.campusId();
        log.info("{}|START", logPrefix);
        try {
            campusAccessPolicy.checkCanReadCampus(currentUser, request.campusId());
            requireCampus(request.campusId());
            Calculated calculated = calculate(request, currentUser.userId());
            List<FreshForecastResponse.DryLine> dryLines = dryLines(calculated);
            FreshForecastResponse response = toResponse(
                    currentUser,
                    calculated.forecast(),
                    calculated.forecast().getLines(),
                    suggestedDryOrder(dryLines),
                    calculated,
                    dryLines,
                    List.of());
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public FreshForecastResponse createForecast(CurrentUser currentUser, FreshForecastRequest request) {
        String logPrefix =
                LOG_PREFIX + "|createForecast|userId=" + currentUser.userId() + "|campusId=" + request.campusId();
        log.info("{}|START", logPrefix);
        try {
            if (!canCreateForecast(currentUser, request.campusId())) {
                throw GlobalException.of(ApiCode.STOCK_ACCESS_DENIED);
            }
            requireCampus(request.campusId());
            forecastRepository.lockForecastCampus(request.campusId());
            // NUT-12: dự trù chỉ lập cho kỳ từ hôm nay trở đi (xem trước thì không chặn)
            if (request.periodFrom().isBefore(LocalDate.now(clock))) {
                throw GlobalException.of(ApiCode.FRESH_FORECAST_PERIOD_PAST);
            }
            requireNoOverlap(request.campusId(), request.periodFrom(), request.periodTo());
            Calculated calculated = calculate(request, currentUser.userId());
            requireBalanced(calculated);
            String note = calculated.forecast().getNote();
            FreshForecast draft = FreshForecast.draft(
                    request.campusId(), request.periodFrom(), request.periodTo(), note, currentUser.userId());
            // NUT-12: không gửi hàng khô ⇒ nháp theo gợi ý tới khi PHT sửa tay
            if (request.dryOrder() != null) {
                draft.editDraft(note, validatedDryOrder(request.dryOrder()));
            }
            FreshForecast saved = forecastRepository.save(draft);
            FreshForecastResponse response = draftResponse(currentUser, saved, calculated);
            log.info("{}|forecastId={}|END", logPrefix, saved.getId());
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void createForecastsForPublishedWeek(LocalDate weekStart, Long userId) {
        String logPrefix = LOG_PREFIX + "|createForecastsForPublishedWeek|userId=" + userId + "|weekStart=" + weekStart;
        log.info("{}|START", logPrefix);
        try {
            LocalDate today = LocalDate.now(clock);
            LocalDate from = weekStart.isBefore(today) ? today : weekStart;
            LocalDate to = weekStart.plusDays(4);
            if (!from.isAfter(to)) {
                classroomService.findActiveYearClassrooms().stream()
                        .map(ClassroomInfoResponse::campusId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .forEach(campusId -> createFromBalance(campusId, from, to, userId));
            }
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    // NUT-12: điểm trường đã có bản chồng kỳ thì bỏ qua cả điểm trường, PHT lập tay phần còn thiếu
    private void createFromBalance(Long campusId, LocalDate from, LocalDate to, Long userId) {
        forecastRepository.lockForecastCampus(campusId);
        if (!forecastRepository.findOverlapping(campusId, from, to).isEmpty()) {
            return;
        }
        Calculated calculated =
                calculate(new FreshForecastRequest(campusId, from, to, AUTO_FORECAST_NOTE, null, null), userId);
        if (calculated.forecast().getLines().isEmpty()) {
            return;
        }
        forecastRepository.save(FreshForecast.draft(campusId, from, to, AUTO_FORECAST_NOTE, userId));
    }

    @Override
    public FreshForecastResponse updateForecast(
            CurrentUser currentUser, Long forecastId, FreshForecastUpdateRequest request) {
        String logPrefix = LOG_PREFIX + "|updateForecast|userId=" + currentUser.userId() + "|forecastId=" + forecastId;
        log.info("{}|START", logPrefix);
        try {
            FreshForecast forecast = lockedDraft(currentUser, forecastId);
            String note = request.note() == null ? "" : request.note().trim();
            forecast.editDraft(note, request.dryOrder() == null ? null : validatedDryOrder(request.dryOrder()));
            FreshForecast saved = forecastRepository.save(forecast);
            FreshForecastResponse response = draftResponse(currentUser, saved, calculateDraft(saved));
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public FreshForecastResponse confirmForecast(CurrentUser currentUser, Long forecastId) {
        String logPrefix = LOG_PREFIX + "|confirmForecast|userId=" + currentUser.userId() + "|forecastId=" + forecastId;
        log.info("{}|START", logPrefix);
        try {
            FreshForecast forecast = lockedDraft(currentUser, forecastId);
            // NUT-12: kỳ đã bắt đầu vẫn chốt được khi ngày cuối kỳ còn từ hôm nay trở đi
            if (forecast.getPeriodTo().isBefore(LocalDate.now(clock))) {
                throw GlobalException.of(ApiCode.FRESH_FORECAST_PERIOD_PAST);
            }
            Calculated calculated = calculateDraft(forecast);
            requireBalanced(calculated);
            List<FreshForecastDryOrder> dryOrder =
                    forecast.isDryOrderEdited() ? roundedDryOrder(forecast) : suggestedDryOrder(dryLines(calculated));
            forecast.confirm(calculated.forecast().getLines(), dryOrder, currentUser.userId(), clock.instant());
            FreshForecast saved = forecastRepository.save(forecast);
            FreshForecastResponse response = confirmedResponse(currentUser, saved);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    /**
     * Bản nháp để sửa hoặc chốt: cùng quyền lập; khóa điểm trường rồi mới nạp bản dự trù để thấy trạng thái giao dịch
     * khác vừa chốt hoặc xóa (bấm hai lần không chốt hai lần).
     */
    private FreshForecast lockedDraft(CurrentUser currentUser, Long forecastId) {
        Long campusId = forecastCampus(forecastId);
        if (!canCreateForecast(currentUser, campusId)) {
            throw GlobalException.of(ApiCode.STOCK_ACCESS_DENIED);
        }
        forecastRepository.lockForecastCampus(campusId);
        FreshForecast forecast = forecastRepository
                .findWithLinesById(forecastId)
                .orElseThrow(() -> GlobalException.of(ApiCode.FRESH_FORECAST_NOT_FOUND));
        if (!forecast.isDraft()) {
            throw GlobalException.of(ApiCode.FRESH_FORECAST_NOT_DRAFT);
        }
        return forecast;
    }

    private Long forecastCampus(Long forecastId) {
        return forecastRepository
                .findCampusIdById(forecastId)
                .orElseThrow(() -> GlobalException.of(ApiCode.FRESH_FORECAST_NOT_FOUND));
    }

    // NUT-12: một ngày – một điểm trường – một bản; gọi sau khi đã khóa điểm trường
    private void requireNoOverlap(Long campusId, LocalDate from, LocalDate to) {
        List<FreshForecast> overlapping = forecastRepository.findOverlapping(campusId, from, to);
        if (!overlapping.isEmpty()) {
            FreshForecast existing = overlapping.getFirst();
            throw GlobalException.of(
                    ApiCode.FRESH_FORECAST_PERIOD_OVERLAP,
                    existing.getPeriodFrom().format(DAY_MONTH),
                    existing.getPeriodTo().format(DAY_MONTH));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public FreshForecastResponse getForecast(CurrentUser currentUser, Long forecastId) {
        String logPrefix = LOG_PREFIX + "|getForecast|userId=" + currentUser.userId() + "|forecastId=" + forecastId;
        log.info("{}|START", logPrefix);
        try {
            FreshForecast forecast = forecastRepository
                    .findWithLinesById(forecastId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.FRESH_FORECAST_NOT_FOUND));
            campusAccessPolicy.checkCanReadCampus(currentUser, forecast.getCampusId());
            FreshForecastResponse response = forecast.isDraft()
                    ? draftResponse(currentUser, forecast, calculateDraft(forecast))
                    : confirmedResponse(currentUser, forecast);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void deleteForecast(CurrentUser currentUser, Long forecastId) {
        String logPrefix = LOG_PREFIX + "|deleteForecast|userId=" + currentUser.userId() + "|forecastId=" + forecastId;
        log.info("{}|START", logPrefix);
        try {
            Long campusId = forecastCampus(forecastId);
            checkCanManage(currentUser, campusId);
            // NUT-12: chỉ xóa được bản nháp (bản đã chốt ⇒ 6204); kiểm tra đã-dùng-kiểm-nhận chỉ là chặn phòng hờ.
            // Khóa rồi mới nạp để không lọt lúc đang chốt
            writeGuard.lock(campusId);
            FreshForecast forecast = forecastRepository
                    .findById(forecastId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.FRESH_FORECAST_NOT_FOUND));
            if (!forecast.isDraft()) {
                throw GlobalException.of(ApiCode.FRESH_FORECAST_NOT_DRAFT);
            }
            if (checkRepository.existsByForecastId(forecastId)) {
                throw GlobalException.of(ApiCode.FRESH_FORECAST_IN_USE);
            }
            forecastRepository.delete(forecast);
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public FreshCheckResponse getChecks(CurrentUser currentUser, Long campusId, LocalDate date) {
        String logPrefix =
                LOG_PREFIX + "|getChecks|userId=" + currentUser.userId() + "|campusId=" + campusId + "|date=" + date;
        log.info("{}|START", logPrefix);
        try {
            campusAccessPolicy.checkCanReadCampus(currentUser, campusId);
            requireCampus(campusId);
            FreshCheckResponse response = buildChecks(currentUser, campusId, date);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public FreshCheckResponse recordCheck(
            CurrentUser currentUser, Long campusId, LocalDate date, int round, FreshCheckRequest request) {
        String logPrefix = LOG_PREFIX + "|recordCheck|userId=" + currentUser.userId() + "|campusId=" + campusId
                + "|date=" + date + "|round=" + round;
        log.info("{}|START", logPrefix);
        try {
            checkCanManage(currentUser, campusId);
            requireCampus(campusId);
            // Ghi cùng (điểm trường, ngày, lần) chạy tuần tự: bấm lưu hai lần không đụng khóa duy nhất
            writeGuard.lock(campusId);
            // NUT-12: chỉ sửa trong ngày nhận hàng và khi M1 tươi chưa ký (INS-03); ký cùng khóa dòng campuses
            FreshCheckLock lock = lockOf(campusId, date);
            if (lock == FreshCheckLock.NOT_TODAY) {
                throw GlobalException.of(ApiCode.FRESH_CHECK_DATE_LOCKED, LocalDate.now(clock));
            }
            if (lock == FreshCheckLock.M1_SIGNED) {
                throw GlobalException.of(ApiCode.FRESH_CHECK_SIGNED);
            }
            Expected expected =
                    switch (round) {
                        case ROUND_FORECAST -> forecastExpected(campusId, date);
                        case ROUND_SERVINGS -> servingsExpected(campusId, date);
                        default -> throw GlobalException.of(ApiCode.BAD_REQUEST);
                    };
            // NUT-12: lần 1 cần bản dự trù, lần 2 cần thực đơn công bố và suất đã xác nhận
            if (!expected.available()) {
                throw GlobalException.of(ApiCode.FRESH_CHECK_NOT_AVAILABLE, round, expected.reason());
            }
            validateLines(expected, request.lines());
            Long supplierId = request.supplierId();
            Set<Long> chosen = new HashSet<>();
            request.lines().stream()
                    .map(FreshCheckRequest.FreshCheckLineInput::supplierId)
                    .filter(Objects::nonNull)
                    .forEach(chosen::add);
            if (supplierId != null) {
                chosen.add(supplierId);
            }
            if (!chosen.isEmpty() && supplierRepository.findAllById(chosen).size() != chosen.size()) {
                throw GlobalException.of(ApiCode.SUPPLIER_NOT_FOUND);
            }
            // NUT-12: dòng để trống ⇒ NCC cấp lần kiểm (client cũ) ⇒ NCC của thực phẩm tại ngày kiểm
            FoodPriceBook book = foodPriceService.book(expected.lines().keySet());
            FreshCheck check = checkRepository
                    .findByCampusIdAndCheckDateAndRound(campusId, date, (short) round)
                    .orElseGet(() -> FreshCheck.empty(campusId, date, round));
            String note = request.note() == null ? "" : request.note().trim();
            check.record(
                    expected.forecastId(),
                    supplierId,
                    currentUser.userId(),
                    clock.instant(),
                    note,
                    request.lines().stream()
                            .map(line -> checkLine(
                                    line,
                                    expected,
                                    line.supplierId() != null
                                            ? line.supplierId()
                                            : supplierId != null
                                                    ? supplierId
                                                    : book.at(line.foodId(), date)
                                                            .supplierId()))
                            .toList());
            checkRepository.saveAndFlush(check);
            FreshCheckResponse response = buildChecks(currentUser, campusId, date);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public FreshCheckResponse recordDryIntake(
            CurrentUser currentUser, Long campusId, LocalDate date, DryIntakeRequest request) {
        String logPrefix = LOG_PREFIX + "|recordDryIntake|userId=" + currentUser.userId() + "|campusId=" + campusId
                + "|date=" + date;
        log.info("{}|START", logPrefix);
        try {
            checkCanManage(currentUser, campusId);
            requireCampus(campusId);
            // Kiểm nhận ghi lúc hàng tới: ngày khác hôm nay chỉ xem; sửa sai bằng hủy phiếu rồi ghi đợt mới
            if (!date.equals(LocalDate.now(clock))) {
                throw GlobalException.of(ApiCode.DRY_INTAKE_NOT_TODAY);
            }
            FreshForecast covering = forecastRepository.findCovering(campusId, date).stream()
                    .findFirst()
                    .orElse(null);
            // NUT-12: "đã đặt" chỉ theo bản đã chốt; bản còn nháp thì chốt trước rồi mới kiểm nhận
            if (covering != null && covering.isDraft()) {
                throw GlobalException.of(ApiCode.FRESH_FORECAST_NOT_CONFIRMED);
            }
            Long forecastId = covering == null ? null : covering.getId();
            stockReceiptService.recordIntake(currentUser, campusId, date, forecastId, request);
            FreshCheckResponse response = buildChecks(currentUser, campusId, date);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public String getReceiptStatus(Long campusId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|getReceiptStatus|campusId=" + campusId + "|date=" + date;
        log.info("{}|START", logPrefix);
        try {
            ConfirmedBasis basis = confirmedBasis(campusId, date);
            String status;
            if (basis.dayOff()) {
                status = "DAY_OFF";
            } else {
                Set<Integer> recorded = checkRepository.findByCampusIdAndCheckDate(campusId, date).stream()
                        .map(check -> (int) check.getRound())
                        .collect(Collectors.toSet());
                if (!recorded.contains(ROUND_FORECAST)) {
                    status = forecastRepository.findCovering(campusId, date).isEmpty()
                            ? "NO_FORECAST"
                            : "ROUND1_PENDING";
                } else if (recorded.contains(ROUND_SERVINGS)) {
                    status = "DONE";
                } else {
                    status = basis.blockedReason() == null ? "ROUND2_PENDING" : "ROUND1_DONE";
                }
            }
            log.info("{}|END", logPrefix);
            return status;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    // NUT-07: PHT dinh dưỡng lập cả trường; không mở rộng quyền nhập kho hoặc kiểm nhận.
    private boolean canCreateForecast(CurrentUser user, Long campusId) {
        return (user.hasPermission(Permission.MENU_MANAGE) && campusAccessPolicy.canReadAllCampuses(user))
                || campusAccessPolicy.canEditCampus(user, Permission.STOCK_MANAGE, campusId);
    }

    private void checkCanManage(CurrentUser currentUser, Long campusId) {
        if (!campusAccessPolicy.canEditCampus(currentUser, Permission.STOCK_MANAGE, campusId)) {
            throw GlobalException.of(ApiCode.STOCK_ACCESS_DENIED);
        }
    }

    /** Null ⇒ còn ghi/sửa được. */
    private FreshCheckLock lockOf(Long campusId, LocalDate date) {
        BoardingWriteGuard.LockState state = writeGuard.stateOf(campusId, date, InspectionTab.FRESH);
        if (state == null) {
            return null;
        }
        return state == BoardingWriteGuard.LockState.NOT_TODAY ? FreshCheckLock.NOT_TODAY : FreshCheckLock.M1_SIGNED;
    }

    private void requireCampus(Long campusId) {
        if (!forecastRepository.campusExists(campusId)) {
            throw GlobalException.of(ApiCode.CAMPUS_NOT_FOUND);
        }
    }

    /**
     * NUT-07 (Thắng chốt 29/11/2026): lượng hàng tươi và số trẻ dự kiến lấy theo bản cân đối khẩu phần lần 1 của từng ngày
     * có bữa trong kỳ; ngày chưa cân đối không có lượng và được đánh dấu để người lập đi cân đối trước.
     */
    private Calculated calculate(FreshForecastRequest request, Long userId) {
        LocalDate from = request.periodFrom();
        LocalDate to = request.periodTo();
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) + 1 > MAX_PERIOD_DAYS) {
            throw GlobalException.of(ApiCode.FRESH_FORECAST_PERIOD_INVALID);
        }
        List<AgeGroupDetailResponse> ageGroups = ageGroupService.getAgeGroups();
        List<DayInfo> days = new ArrayList<>();
        Map<LocalDate, DayDemand.Balanced> balancedByDate = new LinkedHashMap<>();
        for (DayInfo info : planDays(from, to)) {
            boolean served = info.served();
            Optional<DayDemand.Balanced> balanced =
                    served ? dayDemand.of(info.date(), DayBalanceReader.ROUND_EXPECTED) : Optional.empty();
            balanced.ifPresent(b -> balancedByDate.put(info.date(), b));
            days.add(info.withBalanceMissing(served && balanced.isEmpty()));
        }
        String note = request.note() == null ? "" : request.note().trim();
        FreshForecast forecast = FreshForecast.of(
                request.campusId(), from, to, note, forecastLines(request.campusId(), balancedByDate), userId);
        return new Calculated(
                forecast, days, ageGroups, forecastCounts.of(request.campusId(), from, balancedByDate.values()));
    }

    /**
     * Lập bản dự trù cần đủ đầu vào: mọi ngày học trong kỳ đã có thực đơn, kỳ có ít nhất một ngày có bữa và mọi ngày có bữa
     * đã cân đối khẩu phần lần 1. Ngày chưa có thực đơn không được coi như ngày nghỉ.
     */
    private static void requireBalanced(Calculated calculated) {
        List<String> noMenu = calculated.days().stream()
                .filter(DayInfo::menuMissing)
                .map(day -> day.date().format(DAY_MONTH))
                .toList();
        if (!noMenu.isEmpty()) {
            throw GlobalException.of(ApiCode.FRESH_FORECAST_MENU_MISSING, String.join(", ", noMenu));
        }
        if (calculated.days().stream().noneMatch(DayInfo::served)) {
            throw GlobalException.of(ApiCode.FRESH_FORECAST_NO_MEAL_DAY);
        }
        List<String> missing = calculated.days().stream()
                .filter(DayInfo::balanceMissing)
                .map(day -> day.date().format(DAY_MONTH))
                .toList();
        if (!missing.isEmpty()) {
            throw GlobalException.of(ApiCode.FRESH_FORECAST_BALANCE_MISSING, String.join(", ", missing));
        }
    }

    /** Mọi ngày của kỳ kèm thực đơn tuần chứa ngày; thứ Bảy, Chủ nhật và ngày nghỉ của tuần là ngày nghỉ. */
    private List<DayInfo> planDays(LocalDate from, LocalDate to) {
        Map<LocalDate, MealPlanWeek> weeks = weekRepository
                .findWithDaysByWeekStartBetweenOrderByWeekStartAsc(
                        from.with(DayOfWeek.MONDAY), to.with(DayOfWeek.MONDAY))
                .stream()
                .collect(Collectors.toMap(MealPlanWeek::getWeekStart, Function.identity()));
        List<DayInfo> days = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            MealPlanWeek week = weeks.get(date.with(DayOfWeek.MONDAY));
            MealPlanDay day = week == null ? null : week.day(date).orElse(null);
            boolean off = isWeekend(date) || (day != null && day.isOff());
            boolean menuMissing = !off && (day == null || day.getItems().isEmpty());
            days.add(new DayInfo(
                    date, off, week == null ? NONE : week.getStatus().name(), off ? null : day, menuMissing, false));
        }
        return days;
    }

    // Bản cân đối đã làm tròn trên tổng toàn trường: giữ nguyên phần của điểm trường, không làm tròn lại
    private List<FreshForecastLine> forecastLines(Long campusId, Map<LocalDate, DayDemand.Balanced> balancedByDate) {
        List<FreshForecastLine> lines = new ArrayList<>();
        balancedByDate.forEach((date, balanced) ->
                dayDemand.campusShare(balanced, campusId, FoodStorage.FRESH).entrySet().stream()
                        .filter(entry -> entry.getValue().signum() > 0)
                        .sorted(Map.Entry.comparingByKey())
                        .forEach(entry -> lines.add(FreshForecastLine.of(date, entry.getKey(), entry.getValue()))));
        return lines;
    }

    /** Nháp tính lại theo cân đối lần 1 hiện tại; không gán dòng tính được vào bản đang quản lý. */
    private Calculated calculateDraft(FreshForecast draft) {
        return calculate(
                new FreshForecastRequest(
                        draft.getCampusId(), draft.getPeriodFrom(), draft.getPeriodTo(), draft.getNote(), null),
                draft.getCreatedBy());
    }

    private FreshForecastResponse draftResponse(CurrentUser currentUser, FreshForecast draft, Calculated calculated) {
        List<FreshForecastResponse.DryLine> dryLines = dryLines(calculated);
        return toResponse(
                currentUser,
                draft,
                calculated.forecast().getLines(),
                draft.isDryOrderEdited() ? roundedDryOrder(draft) : suggestedDryOrder(dryLines),
                calculated,
                dryLines,
                List.of());
    }

    private FreshForecastResponse confirmedResponse(CurrentUser currentUser, FreshForecast forecast) {
        Calculated calculated = new Calculated(
                forecast,
                planDays(forecast.getPeriodFrom(), forecast.getPeriodTo()),
                ageGroupService.getAgeGroups(),
                forecastCounts.of(forecast.getCampusId(), forecast.getPeriodFrom(), forecast.getPeriodTo()));
        return toResponse(
                currentUser,
                forecast,
                forecast.getLines(),
                forecast.getDryOrder(),
                calculated,
                dryLines(calculated),
                supplierDiffs(forecast));
    }

    /**
     * {@code stored}: bản lưu (hoặc bản xem trước) cho id, ghi chú, trạng thái; {@code forecastLines}, {@code dryOrder}: số hiển
     * thị (nháp tính lại, đã chốt là số chụp).
     */
    private FreshForecastResponse toResponse(
            CurrentUser currentUser,
            FreshForecast stored,
            List<FreshForecastLine> forecastLines,
            List<FreshForecastDryOrder> dryOrder,
            Calculated calculated,
            List<FreshForecastResponse.DryLine> dryLines,
            List<FreshForecastResponse.SupplierDiff> supplierDiffs) {
        Map<Long, String> ageGroupNames = calculated.ageGroups().stream()
                .collect(Collectors.toMap(AgeGroupDetailResponse::id, AgeGroupDetailResponse::name));
        Set<Long> foodIds =
                forecastLines.stream().map(FreshForecastLine::getFoodId).collect(Collectors.toSet());
        Map<Long, Food> foods =
                foods(Stream.concat(foodIds.stream(), dryOrder.stream().map(FreshForecastDryOrder::foodId))
                        .collect(Collectors.toSet()));
        // NUT-27: NCC theo ngày thực đơn của từng dòng
        FoodPriceBook book = foodPriceService.book(foodIds);
        Map<Long, List<FreshForecastResponse.FreshForecastDayQty>> byFood = new LinkedHashMap<>();
        for (FreshForecastLine line : forecastLines) {
            byFood.computeIfAbsent(line.getFoodId(), id -> new ArrayList<>())
                    .add(new FreshForecastResponse.FreshForecastDayQty(
                            line.getMenuDate(),
                            line.getQuantity(),
                            book.at(line.getFoodId(), line.getMenuDate()).supplierId()));
        }
        List<FreshForecastResponse.FreshForecastLine> lines = byFood.entrySet().stream()
                .map(entry -> {
                    Long supplierId = entry.getValue().stream()
                            .min(Comparator.comparing(FreshForecastResponse.FreshForecastDayQty::date))
                            .map(FreshForecastResponse.FreshForecastDayQty::supplierId)
                            .orElse(null);
                    FoodPriceBook.SupplierInfo supplier = book.supplier(supplierId);
                    return new FreshForecastResponse.FreshForecastLine(
                            stockMapper.toFoodRef(foods.get(entry.getKey())),
                            entry.getValue().stream()
                                    .map(FreshForecastResponse.FreshForecastDayQty::quantity)
                                    .reduce(BigDecimal.ZERO, BigDecimal::add),
                            entry.getValue(),
                            supplierId,
                            supplier == null ? null : supplier.name());
                })
                .sorted(Comparator.comparing((FreshForecastResponse.FreshForecastLine line) ->
                        line.food().name()))
                .toList();
        return new FreshForecastResponse(
                stored.getId(),
                stored.getCampusId(),
                stored.getPeriodFrom(),
                stored.getPeriodTo(),
                stored.getNote(),
                calculated.counts().stream()
                        .map(count -> new FreshForecastResponse.FreshForecastCount(
                                count.ageGroupId(),
                                ageGroupNames.get(count.ageGroupId()),
                                count.enrolledCount(),
                                count.expectedCount()))
                        .toList(),
                calculated.days().stream()
                        .map(day -> new FreshForecastResponse.FreshForecastDay(
                                day.date(), day.off(), day.planStatus(), day.balanceMissing(), day.menuMissing()))
                        .toList(),
                lines,
                dryLines,
                dryOrder.stream()
                        .map(order -> new FreshForecastResponse.DryOrderLine(
                                stockMapper.toFoodRef(foods.get(order.foodId())), order.quantity()))
                        .sorted(Comparator.comparing((FreshForecastResponse.DryOrderLine line) ->
                                line.food().name()))
                        .toList(),
                stored.getCreatedAt(),
                stored.getCreatedBy(),
                canCreateForecast(currentUser, stored.getCampusId()),
                // Bản xem trước chưa lưu (id null) thì không có gì để xóa; đã chốt thì giữ lại
                stored.getId() != null
                        && stored.isDraft()
                        && campusAccessPolicy.canEditCampus(currentUser, Permission.STOCK_MANAGE, stored.getCampusId())
                        && !checkRepository.existsByForecastId(stored.getId()),
                stored.getStatus().name(),
                stored.getConfirmedAt(),
                stored.getConfirmedBy(),
                stored.isDryOrderEdited(),
                supplierDiffs);
    }

    /**
     * NUT-12: cân đối lần 1 đổi sau khi chốt ⇒ hàng tươi cần báo NCC; chỉ ngày từ hôm nay, chưa kiểm nhận lần 1 và còn
     * bản cân đối. Bỏ dòng không chênh.
     */
    private List<FreshForecastResponse.SupplierDiff> supplierDiffs(FreshForecast forecast) {
        LocalDate today = LocalDate.now(clock);
        LocalDate from = forecast.getPeriodFrom().isBefore(today) ? today : forecast.getPeriodFrom();
        record Row(LocalDate date, Long foodId, BigDecimal ordered, BigDecimal needed) {}
        List<Row> rows = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(forecast.getPeriodTo()); date = date.plusDays(1)) {
            if (checkRepository
                    .findByCampusIdAndCheckDateAndRound(forecast.getCampusId(), date, (short) ROUND_FORECAST)
                    .isPresent()) {
                continue;
            }
            Optional<DayDemand.Balanced> balanced = dayDemand.of(date, DayBalanceReader.ROUND_EXPECTED);
            if (balanced.isEmpty()) {
                continue;
            }
            LocalDate day = date;
            Map<Long, BigDecimal> ordered = new HashMap<>();
            forecast.getLines().stream()
                    .filter(line -> line.getMenuDate().equals(day))
                    .forEach(line -> ordered.merge(line.getFoodId(), line.getQuantity(), BigDecimal::add));
            Map<Long, BigDecimal> needed =
                    dayDemand.campusShare(balanced.get(), forecast.getCampusId(), FoodStorage.FRESH);
            Set<Long> foodIds = new TreeSet<>(ordered.keySet());
            foodIds.addAll(needed.keySet());
            for (Long foodId : foodIds) {
                BigDecimal orderedQty = ordered.getOrDefault(foodId, BigDecimal.ZERO);
                BigDecimal neededQty = needed.getOrDefault(foodId, BigDecimal.ZERO);
                if (orderedQty.compareTo(neededQty) != 0) {
                    rows.add(new Row(day, foodId, orderedQty, neededQty));
                }
            }
        }
        Map<Long, Food> foods = foods(rows.stream().map(Row::foodId).collect(Collectors.toSet()));
        return rows.stream()
                .map(row -> new FreshForecastResponse.SupplierDiff(
                        row.date(),
                        stockMapper.toFoodRef(foods.get(row.foodId())),
                        row.ordered(),
                        row.needed(),
                        row.needed().subtract(row.ordered())))
                .sorted(Comparator.comparing(FreshForecastResponse.SupplierDiff::date)
                        .thenComparing(diff -> diff.food().name()))
                .toList();
    }

    /**
     * NUT-11, P-24 (user đổi 08/11/2026): hàng khô cần nhập thêm tới hết kỳ. Ngày trong kỳ dùng số dự kiến của chính bản
     * dự trù; ngày chưa chốt trước kỳ vẫn tiêu tồn, tính theo luật mặc định của {@link DryStockOutlook}.
     */
    private List<FreshForecastResponse.DryLine> dryLines(Calculated calculated) {
        FreshForecast forecast = calculated.forecast();
        List<MealDemandCalculator.Servings> servings =
                demandCalculator.expectedServings(FreshForecastCounts.expectedByAgeGroup(calculated.counts()));
        List<DryStockOutlook.Line> shortages = dryStockOutlook.shortages(
                forecast.getCampusId(),
                forecast.getPeriodTo(),
                date -> date.isBefore(forecast.getPeriodFrom()) ? null : servings);
        Map<Long, Food> foods =
                foods(shortages.stream().map(DryStockOutlook.Line::foodId).collect(Collectors.toSet()));
        return shortages.stream()
                .map(line -> new FreshForecastResponse.DryLine(
                        stockMapper.toFoodRef(foods.get(line.foodId())),
                        line.requiredQty(),
                        line.availableQty(),
                        PurchaseUnits.countable(foods.get(line.foodId()).getPurchaseUnit())
                                ? PurchaseUnits.forOrder(line.shortQty(), foods.get(line.foodId()))
                                : line.shortQty(),
                        line.shortFrom()))
                .toList();
    }

    /** Làm tròn lượng đặt cho cả kỳ, không thay đổi số thiếu thực tế của hàng cân đo. */
    private static List<FreshForecastDryOrder> suggestedDryOrder(List<FreshForecastResponse.DryLine> dryLines) {
        return dryLines.stream()
                .filter(line -> line.shortQty() != null && line.shortQty().signum() > 0)
                .map(line -> new FreshForecastDryOrder(
                        line.food().id(),
                        PurchaseUnits.forOrder(
                                        line.shortQty(),
                                        line.food().purchaseUnit(),
                                        line.food().purchaseUnitSize())
                                .setScale(2, RoundingMode.HALF_UP)))
                .toList();
    }

    private List<FreshForecastDryOrder> roundedDryOrder(FreshForecast draft) {
        return validatedDryOrder(draft.getDryOrder().stream()
                .map(line -> new FreshForecastRequest.DryOrderInput(line.foodId(), line.quantity()))
                .toList());
    }

    /** Lượng hàng khô PHT sửa: chỉ thực phẩm kho khô đang dùng, không trùng; dòng 0 bỏ. */
    private List<FreshForecastDryOrder> validatedDryOrder(List<FreshForecastRequest.DryOrderInput> inputs) {
        Map<Long, Food> foods = foods(
                inputs.stream().map(FreshForecastRequest.DryOrderInput::foodId).collect(Collectors.toSet()));
        Set<Long> seen = new HashSet<>();
        List<FreshForecastDryOrder> order = new ArrayList<>();
        for (FreshForecastRequest.DryOrderInput input : inputs) {
            Food food = foods.get(input.foodId());
            if (food == null) {
                throw GlobalException.of(ApiCode.FOOD_NOT_FOUND);
            }
            if (food.getStorage() != FoodStorage.DRY || food.getStatus() != CatalogStatus.ACTIVE) {
                throw GlobalException.of(ApiCode.STOCK_FOOD_NOT_DRY, food.getName());
            }
            if (!seen.add(food.getId())) {
                throw GlobalException.of(ApiCode.DRY_ORDER_INVALID, "trùng " + food.getName());
            }
            if (input.quantity().signum() > 0) {
                order.add(new FreshForecastDryOrder(
                        food.getId(),
                        PurchaseUnits.forOrder(input.quantity(), food).setScale(2, RoundingMode.HALF_UP)));
            }
        }
        return order;
    }

    /**
     * Lần 1 (NUT-12, user chốt 10/12): cần nhận = phần của điểm trường trong cân đối lần 1 mới nhất của ngày (= số đã chốt
     * + chênh lệch đã báo NCC), kèm số của bản đã chốt để tham khảo; ngày không còn cân đối thì theo bản đã chốt. Bản phủ
     * ngày còn nháp ⇒ chặn. Lần 1 đã ghi thì giữ đúng bản dự trù và lượng cần nhận đã chụp lúc ghi.
     */
    private Expected forecastExpected(Long campusId, LocalDate date) {
        FreshCheck recorded = checkRepository
                .findByCampusIdAndCheckDateAndRound(campusId, date, (short) ROUND_FORECAST)
                .orElse(null);
        if (recorded != null) {
            Map<Long, BigDecimal> confirmed = Optional.ofNullable(recorded.getForecastId())
                    .flatMap(forecastRepository::findWithLinesById)
                    .filter(saved -> saved.getCampusId().equals(campusId) && !saved.isDraft())
                    .map(saved -> confirmedLines(saved, date))
                    .orElse(null);
            Map<Long, BigDecimal> lines = new LinkedHashMap<>();
            recorded.getLines().forEach(line -> lines.put(line.getFoodId(), line.getExpectedQty()));
            return new Expected(
                    true, null, FreshCheckSource.FORECAST, recorded.getForecastId(), lines, null, confirmed);
        }
        FreshForecast forecast = forecastRepository.findCovering(campusId, date).stream()
                .findFirst()
                .orElse(null);
        if (forecast == null) {
            return Expected.unavailable(FreshCheckSource.FORECAST, NO_FORECAST_REASON);
        }
        if (forecast.isDraft()) {
            return Expected.draftForecast(forecast.getId());
        }
        Map<Long, BigDecimal> confirmed = confirmedLines(forecast, date);
        Map<Long, BigDecimal> lines = dayDemand
                .of(date, DayBalanceReader.ROUND_EXPECTED)
                .map(balanced -> {
                    Map<Long, BigDecimal> latest = new LinkedHashMap<>();
                    forecastLines(campusId, Map.of(date, balanced))
                            .forEach(line -> latest.merge(line.getFoodId(), line.getQuantity(), BigDecimal::add));
                    // Thực phẩm chỉ còn trong bản chốt vẫn hiện với cần nhận 0: NCC có thể vẫn giao theo đơn cũ
                    confirmed.keySet().forEach(foodId -> latest.putIfAbsent(foodId, BigDecimal.ZERO.setScale(2)));
                    return latest;
                })
                .orElse(confirmed);
        return new Expected(true, null, FreshCheckSource.FORECAST, forecast.getId(), lines, null, confirmed);
    }

    /** Lượng hàng tươi của ngày trong bản đã chốt: foodId → lượng. */
    private static Map<Long, BigDecimal> confirmedLines(FreshForecast forecast, LocalDate date) {
        Map<Long, BigDecimal> lines = new LinkedHashMap<>();
        forecast.getLines().stream()
                .filter(line -> line.getMenuDate().equals(date))
                .forEach(line -> lines.merge(line.getFoodId(), line.getQuantity(), BigDecimal::add));
        return lines;
    }

    /**
     * Lần 2 (NUT-12): lượng cần nhận = nhu cầu hàng tươi theo suất đã chốt, cùng công thức trừ kho khô; đơn vị mua đếm
     * được làm tròn lên nguyên đơn vị như bản dự trù.
     */
    private Expected servingsExpected(Long campusId, LocalDate date) {
        ConfirmedBasis basis = confirmedBasis(campusId, date);
        if (basis.blockedReason() != null) {
            return Expected.unavailable(FreshCheckSource.CONFIRMED_SERVINGS, basis.blockedReason());
        }
        if (balanceReader.saved(date, DayBalanceReader.ROUND_CONFIRMED)) {
            return balancedExpected(campusId, date);
        }
        // Ngày đã cân đối lần 1 thì lần 2 phải theo cân đối lần 2
        if (balanceReader.saved(date, DayBalanceReader.ROUND_EXPECTED)) {
            return Expected.unavailable(FreshCheckSource.CONFIRMED_SERVINGS, BALANCE_ROUND2_MISSING_REASON);
        }
        Map<Long, BigDecimal> demand = dayDemand.byServings(
                basis.day(), demandCalculator.confirmedServings(basis.counts()), FoodStorage.FRESH);
        Map<Long, Food> foods = foods(demand.keySet());
        Map<Long, BigDecimal> lines = new LinkedHashMap<>();
        demand.entrySet().stream()
                .filter(entry -> entry.getValue().signum() > 0)
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry ->
                        lines.put(entry.getKey(), PurchaseUnits.forOrder(entry.getValue(), foods.get(entry.getKey()))));
        return new Expected(true, null, FreshCheckSource.CONFIRMED_SERVINGS, null, lines, null, null);
    }

    // Lần 2 theo cân đối: cần nhận = phần của điểm trường trong bản lần 2; gồm cả hàng đã nhận lần 1 nay không còn cần
    private Expected balancedExpected(Long campusId, LocalDate date) {
        DayDemand.Balanced balanced =
                dayDemand.of(date, DayBalanceReader.ROUND_CONFIRMED).orElseThrow();
        if (balanceReader.stale(balanced.source())) {
            return Expected.unavailable(FreshCheckSource.CONFIRMED_SERVINGS, BALANCE_STALE_REASON);
        }
        FreshCheck first = checkRepository
                .findByCampusIdAndCheckDateAndRound(campusId, date, (short) ROUND_FORECAST)
                .orElse(null);
        // Có bản dự trù thì phải kiểm lần 1 trước, nếu không thì chưa biết đã nhận bao nhiêu
        if (first == null && !forecastRepository.findCovering(campusId, date).isEmpty()) {
            return Expected.unavailable(FreshCheckSource.CONFIRMED_SERVINGS, ROUND1_MISSING_REASON);
        }
        Map<Long, BigDecimal> received = new HashMap<>();
        if (first != null) {
            first.getLines()
                    .forEach(line -> received.merge(
                            line.getFoodId(),
                            line.getReceivedQty() == null ? BigDecimal.ZERO : line.getReceivedQty(),
                            BigDecimal::add));
        }
        Map<Long, BigDecimal> lines = new LinkedHashMap<>(dayDemand.campusShare(balanced, campusId, FoodStorage.FRESH));
        received.entrySet().stream()
                .filter(e -> e.getValue().signum() > 0)
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> lines.putIfAbsent(e.getKey(), BigDecimal.ZERO.setScale(2)));
        return new Expected(true, null, FreshCheckSource.CONFIRMED_SERVINGS, null, lines, received, null);
    }

    /** Một dòng kiểm: lần 2 theo cân đối thì số thực nhận và đủ/thiếu/thừa suy từ cách xử lý chênh lệch. */
    private FreshCheckLine checkLine(FreshCheckRequest.FreshCheckLineInput line, Expected expected, Long supplierId) {
        BigDecimal need = expected.lines().get(line.foodId());
        String note = line.note() == null ? "" : line.note().trim();
        if (expected.received1() == null) {
            if (line.result() == null) {
                throw handlingError(line.foodId(), "chọn đủ, thiếu hoặc thừa");
            }
            // "Đủ" mà để trống số thực nhận ⇒ hiểu là đủ số cần nhận; "Thiếu"/"Thừa" phải ghi số thực nhận, nếu không
            // biên
            // bản kiểm thực và lần 2 không biết đã nhận bao nhiêu
            if (line.receivedQty() == null && line.result() != FreshCheckResult.ENOUGH) {
                throw handlingError(line.foodId(), "ghi số thực nhận khi thiếu hoặc thừa");
            }
            BigDecimal received = line.receivedQty() != null ? line.receivedQty() : need;
            return FreshCheckLine.of(line.foodId(), supplierId, need, received, line.result(), note);
        }
        BigDecimal first = expected.round1Of(line.foodId());
        FreshCheckHandling action = line.handlingAction();
        BigDecimal quantity = line.handlingQty();
        BigDecimal received = first;
        if (action == null) {
            if (first.compareTo(need) != 0) {
                throw handlingError(line.foodId(), "chọn gọi thêm, trả lại hoặc giữ dùng");
            }
            quantity = null;
        } else if (action == FreshCheckHandling.KEEP) {
            quantity = null;
        } else {
            if (quantity == null || quantity.signum() <= 0) {
                throw handlingError(line.foodId(), "nhập số lượng lớn hơn 0");
            }
            if (action == FreshCheckHandling.RETURN && quantity.compareTo(first) > 0) {
                throw handlingError(line.foodId(), "không trả quá số đã nhận lần 1");
            }
            received = action == FreshCheckHandling.ORDER_MORE ? first.add(quantity) : first.subtract(quantity);
        }
        int compared = received.compareTo(need);
        FreshCheckResult result =
                compared == 0 ? FreshCheckResult.ENOUGH : compared < 0 ? FreshCheckResult.SHORT : FreshCheckResult.OVER;
        return FreshCheckLine.of(line.foodId(), supplierId, need, received, result, note)
                .handled(action, quantity);
    }

    private GlobalException handlingError(Long foodId, String problem) {
        return GlobalException.of(
                ApiCode.FRESH_CHECK_HANDLING_INVALID, names(Set.of(foodId), foods(Set.of(foodId))), problem);
    }

    private ConfirmedBasis confirmedBasis(Long campusId, LocalDate date) {
        MealPlanWeek week =
                weekRepository.findByWeekStart(date.with(DayOfWeek.MONDAY)).orElse(null);
        MealPlanDay day = week == null ? null : week.day(date).orElse(null);
        if (isWeekend(date) || (day != null && day.isOff())) {
            return new ConfirmedBasis(true, DAY_OFF_REASON, null, List.of());
        }
        if (week == null || !week.isPublished() || day == null) {
            return new ConfirmedBasis(false, MENU_NOT_PUBLISHED_REASON, null, List.of());
        }
        List<MealCount> counts = mealCountRepository.findByCampusIdAndDate(campusId, date);
        if (counts.isEmpty() || !counts.stream().allMatch(MealCount::isConfirmed)) {
            return new ConfirmedBasis(false, COUNT_NOT_CONFIRMED_REASON, null, List.of());
        }
        return new ConfirmedBasis(false, null, day, counts);
    }

    private static boolean isWeekend(LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    /** Đủ một dòng cho mỗi thực phẩm cần nhận: không thiếu, không thực phẩm lạ, không trùng. */
    private void validateLines(Expected expected, List<FreshCheckRequest.FreshCheckLineInput> lines) {
        Set<Long> sent = new HashSet<>();
        Set<Long> duplicated = new TreeSet<>();
        for (FreshCheckRequest.FreshCheckLineInput line : lines) {
            if (!sent.add(line.foodId())) {
                duplicated.add(line.foodId());
            }
        }
        Set<Long> missing = new TreeSet<>(expected.lines().keySet());
        missing.removeAll(sent);
        Set<Long> unknown = new TreeSet<>(sent);
        unknown.removeAll(expected.lines().keySet());
        if (missing.isEmpty() && unknown.isEmpty() && duplicated.isEmpty()) {
            return;
        }
        Set<Long> all = new HashSet<>(missing);
        all.addAll(unknown);
        all.addAll(duplicated);
        Map<Long, Food> foods = foods(all);
        List<String> problems = new ArrayList<>();
        if (!missing.isEmpty()) {
            problems.add("thiếu " + names(missing, foods));
        }
        if (!unknown.isEmpty()) {
            problems.add("không thuộc danh sách " + names(unknown, foods));
        }
        if (!duplicated.isEmpty()) {
            problems.add("trùng " + names(duplicated, foods));
        }
        throw GlobalException.of(ApiCode.FRESH_CHECK_LINES_MISMATCH, String.join("; ", problems));
    }

    private static String names(Collection<Long> ids, Map<Long, Food> foods) {
        return ids.stream()
                .map(id -> foods.containsKey(id) ? foods.get(id).getName() : "#" + id)
                .collect(Collectors.joining(", "));
    }

    private FreshCheckResponse buildChecks(CurrentUser currentUser, Long campusId, LocalDate date) {
        Map<Integer, FreshCheck> saved = checkRepository.findByCampusIdAndCheckDate(campusId, date).stream()
                .collect(Collectors.toMap(check -> (int) check.getRound(), Function.identity()));
        Expected forecastRound = forecastExpected(campusId, date);
        Expected servingsRound = servingsExpected(campusId, date);
        Set<Long> foodIds = new HashSet<>(forecastRound.lines().keySet());
        foodIds.addAll(servingsRound.lines().keySet());
        saved.values().forEach(check -> check.getLines().forEach(line -> foodIds.add(line.getFoodId())));
        Map<Long, Food> foods = foods(foodIds);
        FoodPriceBook book = foodPriceService.book(foodIds);
        Map<Long, Long> defaults = new HashMap<>();
        foodIds.forEach(id -> {
            Long supplierId = book.at(id, date).supplierId();
            if (supplierId != null) {
                defaults.put(id, supplierId);
            }
        });
        Set<Long> supplierIds = new HashSet<>(defaults.values());
        saved.values().forEach(check -> {
            if (check.getSupplierId() != null) {
                supplierIds.add(check.getSupplierId());
            }
            check.getLines().stream()
                    .map(FreshCheckLine::getSupplierId)
                    .filter(Objects::nonNull)
                    .forEach(supplierIds::add);
        });
        Map<Long, Supplier> suppliers = supplierIds.isEmpty()
                ? Map.of()
                : supplierRepository.findAllById(supplierIds).stream()
                        .collect(Collectors.toMap(Supplier::getId, Function.identity()));
        FreshCheckLock lock = lockOf(campusId, date);
        return new FreshCheckResponse(
                campusId,
                date,
                campusAccessPolicy.canEditCampus(currentUser, Permission.STOCK_MANAGE, campusId),
                lock == null,
                lock,
                List.of(
                        toRound(ROUND_FORECAST, forecastRound, saved.get(ROUND_FORECAST), foods, suppliers, defaults),
                        toRound(ROUND_SERVINGS, servingsRound, saved.get(ROUND_SERVINGS), foods, suppliers, defaults)),
                dryIntake(currentUser, campusId, date));
    }

    /**
     * NUT-11, NUT-12: đã đặt theo bản dự trù đã chốt có kỳ chứa ngày, đã nhận cộng dồn các đợt của bản đó; bản còn nháp
     * coi như chưa có đơn.
     */
    private FreshCheckResponse.DryIntake dryIntake(CurrentUser currentUser, Long campusId, LocalDate date) {
        FreshForecast forecast = forecastRepository.findCovering(campusId, date).stream()
                .findFirst()
                .filter(covering -> !covering.isDraft())
                .orElse(null);
        List<StockReceiptResponse> receipts = stockReceiptService.getIntakeReceipts(currentUser, campusId, date);
        if (forecast == null) {
            return new FreshCheckResponse.DryIntake(null, null, null, List.of(), receipts);
        }
        Map<Long, BigDecimal> ordered = new LinkedHashMap<>();
        forecast.getDryOrder().forEach(order -> ordered.merge(order.foodId(), order.quantity(), BigDecimal::add));
        Map<Long, BigDecimal> received = stockReceiptService.receivedByFood(forecast.getId());
        Set<Long> foodIds = new HashSet<>(ordered.keySet());
        foodIds.addAll(received.keySet());
        Map<Long, Food> foods = foods(foodIds);
        List<FreshCheckResponse.DryOrderStatus> orders = foodIds.stream()
                .filter(foods::containsKey)
                .map(id -> new FreshCheckResponse.DryOrderStatus(
                        stockMapper.toFoodRef(foods.get(id)),
                        ordered.get(id),
                        received.getOrDefault(id, BigDecimal.ZERO)))
                .sorted(Comparator.comparing(
                        (FreshCheckResponse.DryOrderStatus line) -> line.food().name()))
                .toList();
        return new FreshCheckResponse.DryIntake(
                forecast.getId(), forecast.getPeriodFrom(), forecast.getPeriodTo(), orders, receipts);
    }

    private FreshCheckResponse.FreshCheckRound toRound(
            int round,
            Expected expected,
            FreshCheck saved,
            Map<Long, Food> foods,
            Map<Long, Supplier> suppliers,
            Map<Long, Long> defaults) {
        List<FreshCheckResponse.FreshCheckLine> lines = saved == null
                ? expected.lines().entrySet().stream()
                        .map(entry -> new FreshCheckResponse.FreshCheckLine(
                                stockMapper.toFoodRef(foods.get(entry.getKey())),
                                entry.getValue(),
                                expected.confirmedOf(entry.getKey()),
                                null,
                                null,
                                null,
                                supplierInfo(supplierOf(defaults.get(entry.getKey()), suppliers)),
                                expected.round1Of(entry.getKey()),
                                null,
                                null))
                        .toList()
                : saved.getLines().stream()
                        .map(line -> new FreshCheckResponse.FreshCheckLine(
                                stockMapper.toFoodRef(foods.get(line.getFoodId())),
                                line.getExpectedQty(),
                                expected.confirmedOf(line.getFoodId()),
                                line.getReceivedQty(),
                                line.getResult(),
                                line.getNote(),
                                supplierInfo(supplierOf(line.getSupplierId(), suppliers)),
                                expected.round1Of(line.getFoodId()),
                                line.getHandlingAction(),
                                line.getHandlingQty()))
                        .toList();
        return new FreshCheckResponse.FreshCheckRound(
                round,
                expected.available(),
                expected.reason(),
                expected.source(),
                saved == null ? expected.forecastId() : saved.getForecastId(),
                saved != null,
                saved == null ? null : saved.getCheckedAt(),
                saved == null ? null : saved.getCheckedBy(),
                saved == null ? null : saved.getNote(),
                lines.stream()
                        .sorted(Comparator.comparing((FreshCheckResponse.FreshCheckLine line) ->
                                line.food().name()))
                        .toList(),
                supplierInfo(
                        saved == null || saved.getSupplierId() == null ? null : suppliers.get(saved.getSupplierId())),
                expected.received1() != null);
    }

    private static Supplier supplierOf(Long supplierId, Map<Long, Supplier> suppliers) {
        return supplierId == null ? null : suppliers.get(supplierId);
    }

    private static FreshCheckResponse.SupplierInfo supplierInfo(Supplier supplier) {
        return supplier == null
                ? null
                : new FreshCheckResponse.SupplierInfo(
                        supplier.getId(),
                        supplier.getName(),
                        supplier.getPhone(),
                        supplier.getAddress(),
                        supplier.getDeliveryPerson());
    }

    private Map<Long, Food> foods(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return foodRepository.findAllById(Set.copyOf(ids)).stream()
                .collect(Collectors.toMap(Food::getId, Function.identity()));
    }
}
