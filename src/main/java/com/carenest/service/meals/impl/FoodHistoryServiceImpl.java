package com.carenest.service.meals.impl;

import com.carenest.dto.meals.FoodHistoryResponse;
import com.carenest.entity.meals.FoodHistory;
import com.carenest.repository.meals.FoodHistoryRepository;
import com.carenest.service.account.AccountQueryService;
import com.carenest.service.meals.FoodHistoryService;
import com.carenest.utils.enums.CatalogStatus;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class FoodHistoryServiceImpl implements FoodHistoryService {
    private static final String LOG_PREFIX = "[FoodHistoryServiceImpl]";
    static final String FIELD_PRICE = "Đơn giá";
    static final String FIELD_SUPPLIER = "Nhà cung cấp";
    private static final String FIELD_STATUS = "Trạng thái";

    private final FoodHistoryRepository historyRepository;
    private final AccountQueryService accountQueryService;
    private final Clock clock;

    @Override
    public void recordCreated(Long foodId, Long userId) {
        String logPrefix = LOG_PREFIX + "|recordCreated|foodId=" + foodId;
        log.info("{}|START", logPrefix);
        try {
            historyRepository.save(
                    FoodHistory.of(foodId, userId, clock.instant(), FoodHistory.CREATED, null, null, null));
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void recordChanges(Long foodId, Long userId, Map<String, String> before, Map<String, String> after) {
        String logPrefix = LOG_PREFIX + "|recordChanges|foodId=" + foodId;
        log.info("{}|START", logPrefix);
        try {
            List<FoodHistory> rows = new ArrayList<>();
            after.forEach((field, now) -> {
                String old = before.get(field);
                if (!FoodSnapshot.same(old, now)) {
                    rows.add(FoodHistory.of(foodId, userId, clock.instant(), FoodHistory.UPDATED, field, old, now));
                }
            });
            historyRepository.saveAll(rows);
            log.info("{}|changed={}|END", logPrefix, rows.size());
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void recordStatusChange(Long foodId, Long userId, CatalogStatus from, CatalogStatus to) {
        String logPrefix = LOG_PREFIX + "|recordStatusChange|foodId=" + foodId;
        log.info("{}|START", logPrefix);
        try {
            if (from != to) {
                historyRepository.save(FoodHistory.of(
                        foodId,
                        userId,
                        clock.instant(),
                        FoodHistory.STATUS_CHANGED,
                        FIELD_STATUS,
                        from.name(),
                        to.name()));
            }
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void recordPriceChange(
            Long foodId, Long userId, String field, String oldValue, String newValue, String reason) {
        String logPrefix = LOG_PREFIX + "|recordPriceChange|foodId=" + foodId;
        log.info("{}|START", logPrefix);
        try {
            historyRepository.save(
                    FoodHistory.priceChange(foodId, userId, clock.instant(), field, oldValue, newValue, reason));
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<FoodHistoryResponse> getHistory(Long foodId) {
        String logPrefix = LOG_PREFIX + "|getHistory|foodId=" + foodId;
        log.info("{}|START", logPrefix);
        try {
            List<FoodHistoryResponse> response = new ArrayList<>();
            historyRepository
                    .findByFoodIdOrderByChangedAtAscIdAsc(foodId)
                    .forEach(row -> response.add(new FoodHistoryResponse(
                            row.getId(),
                            row.getUserId(),
                            null,
                            row.getChangedAt(),
                            row.getAction(),
                            row.getField(),
                            row.getOldValue(),
                            row.getNewValue(),
                            row.getReason())));
            response.sort(Comparator.comparing(FoodHistoryResponse::at));
            Map<Long, String> names = accountQueryService.getDisplayNames(response.stream()
                    .map(FoodHistoryResponse::userId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet()));
            List<FoodHistoryResponse> named = response.stream()
                    .map(h -> new FoodHistoryResponse(
                            h.id(),
                            h.userId(),
                            names.get(h.userId()),
                            h.at(),
                            h.action(),
                            h.field(),
                            h.oldValue(),
                            h.newValue(),
                            h.note()))
                    .toList();
            log.info("{}|END", logPrefix);
            return named;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }
}
