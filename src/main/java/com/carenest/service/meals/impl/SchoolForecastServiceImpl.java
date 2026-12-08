package com.carenest.service.meals.impl;

import com.carenest.dto.meals.FreshForecastRequest;
import com.carenest.dto.meals.FreshForecastResponse;
import com.carenest.dto.meals.FreshForecastResponse.FreshForecastDay;
import com.carenest.dto.meals.FreshForecastResponse.FreshForecastDayQty;
import com.carenest.dto.meals.FreshForecastResponse.FreshForecastLine;
import com.carenest.dto.meals.SchoolForecastRequest;
import com.carenest.dto.meals.SchoolForecastResponse;
import com.carenest.dto.meals.SchoolForecastResponse.CampusForecast;
import com.carenest.dto.organization.CampusResponse;
import com.carenest.exception.GlobalException;
import com.carenest.repository.meals.FreshForecastRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.CampusAccessPolicy;
import com.carenest.service.meals.FreshGoodsService;
import com.carenest.service.meals.SchoolForecastService;
import com.carenest.service.organization.CampusService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CampusStatus;
import com.carenest.utils.enums.Permission;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class SchoolForecastServiceImpl implements SchoolForecastService {
    private static final String LOG_PREFIX = "[SchoolForecastServiceImpl]";
    private final FreshGoodsService freshGoodsService;
    private final FreshForecastRepository forecastRepository;
    private final CampusService campusService;
    private final CampusAccessPolicy campusAccessPolicy;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public SchoolForecastResponse getSchoolForecast(CurrentUser user, LocalDate date, LocalDate from, LocalDate to) {
        String logPrefix = LOG_PREFIX + "|getSchoolForecast|userId=" + user.userId();
        log.info("{}|START", logPrefix);
        try {
            campusAccessPolicy.checkCanReadCampus(user, null);
            validatePeriod(date, from, to);
            List<CampusForecast> campuses = campusService.getCampuses(user, null).stream()
                    .filter(c -> c.status() == CampusStatus.ACTIVE)
                    .map(c -> campusForecast(user, c, date, from, to))
                    .toList();
            List<FreshForecastDay> days = from.datesUntil(to.plusDays(1))
                    .map(d -> new FreshForecastDay(d, false, "NONE", false, false))
                    .toList();
            SchoolForecastResponse response =
                    new SchoolForecastResponse(date, from, to, days, totalLines(campuses, from, to), campuses);
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public FreshForecastResponse ensureForecast(CurrentUser user, SchoolForecastRequest request) {
        String logPrefix = LOG_PREFIX + "|ensureForecast|userId=" + user.userId() + "|campusId=" + request.campusId();
        log.info("{}|START", logPrefix);
        try {
            campusAccessPolicy.checkCanReadCampus(user, request.campusId());
            if (!canCreate(user, request.campusId())) throw GlobalException.of(ApiCode.STOCK_ACCESS_DENIED);
            validatePeriod(request.date(), request.periodFrom(), request.periodTo());
            forecastRepository
                    .lockForecastCampus(request.campusId())
                    .orElseThrow(() -> GlobalException.of(ApiCode.CAMPUS_NOT_FOUND));
            if (campusService.getCampuses(user, null).stream()
                    .noneMatch(c -> c.id().equals(request.campusId()) && c.status() == CampusStatus.ACTIVE))
                throw GlobalException.of(ApiCode.CAMPUS_ACCESS_DENIED);
            var existing = forecastRepository.findCovering(request.campusId(), request.date());
            FreshForecastResponse response;
            if (!existing.isEmpty()) {
                response =
                        freshGoodsService.getForecast(user, existing.getFirst().getId());
            } else {
                LocalDate today = LocalDate.now(clock);
                if (request.date().isBefore(today)) throw GlobalException.of(ApiCode.FRESH_FORECAST_PERIOD_PAST);
                LocalDate start = request.periodFrom().isBefore(today) ? today : request.periodFrom();
                response = freshGoodsService.createForecast(
                        user, new FreshForecastRequest(request.campusId(), start, request.periodTo(), "", null));
            }
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private CampusForecast campusForecast(
            CurrentUser user, CampusResponse campus, LocalDate date, LocalDate from, LocalDate to) {
        var existing = forecastRepository.findCovering(campus.id(), date);
        if (!existing.isEmpty()) {
            return new CampusForecast(
                    campus.id(),
                    campus.name(),
                    true,
                    false,
                    null,
                    freshGoodsService.getForecast(user, existing.getFirst().getId()));
        }
        LocalDate today = LocalDate.now(clock);
        if (date.isBefore(today)) {
            return new CampusForecast(
                    campus.id(),
                    campus.name(),
                    false,
                    false,
                    "Chưa có dự trù cho ngày này; không lập bổ sung cho ngày đã qua.",
                    null);
        }
        LocalDate start = from.isBefore(today) ? today : from;
        FreshForecastResponse preview =
                freshGoodsService.previewForecast(user, new FreshForecastRequest(campus.id(), start, to, "", null));
        boolean missingMenu = preview.days().stream().anyMatch(FreshForecastDay::menuMissing);
        boolean noMealDay = preview.days().stream().allMatch(d -> d.off() || d.menuMissing());
        boolean missingBalance = preview.days().stream().anyMatch(FreshForecastDay::balanceMissing);
        String reason = !canCreate(user, campus.id())
                ? "Chưa được giao quyền lập dự trù tại cơ sở này."
                : missingMenu
                        ? "Còn ngày học chưa có thực đơn; cần lập thực đơn và cân đối lần 1 trước khi lập dự trù."
                        : noMealDay
                                ? "Kỳ dự trù không có ngày nào có bữa ăn."
                                : missingBalance
                                        ? "Còn ngày chưa cân đối lần 1; cần lưu cân đối trước khi lập dự trù."
                                        : null;
        return new CampusForecast(campus.id(), campus.name(), false, reason == null, reason, preview);
    }

    private boolean canCreate(CurrentUser user, Long campusId) {
        return (user.hasPermission(Permission.MENU_MANAGE) && campusAccessPolicy.canReadAllCampuses(user))
                || campusAccessPolicy.canEditCampus(user, Permission.STOCK_MANAGE, campusId);
    }

    private static void validatePeriod(LocalDate date, LocalDate from, LocalDate to) {
        if (date == null
                || from == null
                || to == null
                || to.isBefore(from)
                || ChronoUnit.DAYS.between(from, to) > 30
                || date.isBefore(from)
                || date.isAfter(to)) {
            throw GlobalException.of(ApiCode.FRESH_FORECAST_PERIOD_INVALID);
        }
    }

    // Chỉ cộng lượng theo ngày trong kỳ đang xem; từng cơ sở vẫn giữ nguyên kỳ và số đã lưu.
    private static List<FreshForecastLine> totalLines(List<CampusForecast> campuses, LocalDate from, LocalDate to) {
        Map<Long, FreshForecastLine> refs = new LinkedHashMap<>();
        Map<Long, Map<LocalDate, BigDecimal>> quantities = new LinkedHashMap<>();
        for (CampusForecast campus : campuses) {
            if (campus.forecast() == null) continue;
            for (FreshForecastLine line : campus.forecast().lines()) {
                refs.putIfAbsent(line.food().id(), line);
                Map<LocalDate, BigDecimal> byDate =
                        quantities.computeIfAbsent(line.food().id(), k -> new LinkedHashMap<>());
                for (FreshForecastDayQty day : line.byDate()) {
                    if (!day.date().isBefore(from) && !day.date().isAfter(to))
                        byDate.merge(day.date(), day.quantity(), BigDecimal::add);
                }
            }
        }
        List<FreshForecastLine> lines = new ArrayList<>();
        quantities.forEach((foodId, values) -> {
            if (!values.isEmpty())
                lines.add(new FreshForecastLine(
                        refs.get(foodId).food(),
                        values.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add),
                        values.entrySet().stream()
                                .sorted(Map.Entry.comparingByKey())
                                .map(e -> new FreshForecastDayQty(e.getKey(), e.getValue(), null))
                                .toList(),
                        null,
                        null));
        });
        return lines;
    }
}
