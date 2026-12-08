package com.carenest.service.meals.impl;

import com.carenest.dto.meals.SupplierContractRequest;
import com.carenest.dto.meals.SupplierFoodResponse;
import com.carenest.dto.meals.SupplierResponse;
import com.carenest.entity.meals.Food;
import com.carenest.entity.meals.Supplier;
import com.carenest.exception.GlobalException;
import com.carenest.mapper.meals.NutritionCatalogMapper;
import com.carenest.repository.meals.FoodRepository;
import com.carenest.repository.meals.SupplierRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.meals.FoodHistoryService;
import com.carenest.service.meals.FoodPriceService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CatalogStatus;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class FoodPriceServiceImpl implements FoodPriceService {
    private static final String LOG_PREFIX = "[FoodPriceServiceImpl]";

    private final FoodRepository foodRepository;
    private final SupplierRepository supplierRepository;
    private final FoodHistoryService foodHistoryService;
    private final NutritionCatalogMapper mapper;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public FoodPriceBook book(Collection<Long> foodIds) {
        String logPrefix = LOG_PREFIX + "|book|foods=" + foodIds.size();
        log.info("{}|START", logPrefix);
        try {
            FoodPriceBook book = toBook(foodIds.isEmpty() ? List.of() : foodRepository.findAllById(foodIds));
            log.info("{}|END", logPrefix);
            return book;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public FoodPriceBook bookAll() {
        String logPrefix = LOG_PREFIX + "|bookAll";
        log.info("{}|START", logPrefix);
        try {
            FoodPriceBook book = toBook(foodRepository.findAll());
            log.info("{}|END", logPrefix);
            return book;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void recordInitialPrice(Long foodId, Long supplierId, BigDecimal price, Long userId) {
        String logPrefix = LOG_PREFIX + "|recordInitialPrice|foodId=" + foodId;
        log.info("{}|START", logPrefix);
        try {
            if (supplierId != null) {
                requireActiveSupplier(supplierId);
            }
            findFood(foodId).changePrice(supplierId, price, userId);
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public void changePrice(CurrentUser currentUser, Long foodId, Long supplierId, BigDecimal price, String reason) {
        String logPrefix = LOG_PREFIX + "|changePrice|userId=" + currentUser.userId() + "|foodId=" + foodId;
        log.info("{}|START", logPrefix);
        try {
            Food food = findFood(foodId);
            if (supplierId != null) {
                requireActiveSupplier(supplierId);
            }
            // NUT-27: NCC đang áp dụng còn hạn hợp đồng thì đổi giá phải ghi lý do (số phụ lục)
            Supplier applied = food.getSupplierId() == null
                    ? null
                    : supplierRepository.findById(food.getSupplierId()).orElse(null);
            if (applied != null && covers(applied, today()) && trim(reason).isEmpty()) {
                throw GlobalException.of(ApiCode.FOOD_PRICE_REASON_REQUIRED);
            }
            apply(food, supplierId, price, trim(reason), currentUser.userId());
            log.info("{}|END", logPrefix);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierFoodResponse> getSupplierFoods(Long supplierId, LocalDate date) {
        String logPrefix = LOG_PREFIX + "|getSupplierFoods|supplierId=" + supplierId;
        log.info("{}|START", logPrefix);
        try {
            findSupplier(supplierId);
            List<SupplierFoodResponse> response = new ArrayList<>();
            for (Food food : foodRepository.findAllByOrderByNameAsc()) {
                if (food.getStatus() == CatalogStatus.ACTIVE && supplierId.equals(food.getSupplierId())) {
                    response.add(new SupplierFoodResponse(
                            food.getId(), food.getCode(), food.getName(), food.getPurchaseUnit(), food.getUnitPrice()));
                }
            }
            log.info("{}|END", logPrefix);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public SupplierResponse applyContract(CurrentUser currentUser, Long supplierId, SupplierContractRequest request) {
        String logPrefix = LOG_PREFIX + "|applyContract|userId=" + currentUser.userId() + "|supplierId=" + supplierId;
        log.info("{}|START", logPrefix);
        try {
            Supplier supplier = requireActiveSupplier(supplierId);
            if (request.contractEnd().isBefore(request.contractStart())) {
                throw GlobalException.of(ApiCode.SUPPLIER_CONTRACT_RANGE_INVALID);
            }
            if (request.contractStart().isBefore(today())) {
                throw GlobalException.of(ApiCode.FOOD_PRICE_DATE_PAST);
            }
            List<Long> foodIds = request.lines().stream()
                    .map(SupplierContractRequest.Line::foodId)
                    .toList();
            Map<Long, Food> foods = foodRepository.findAllById(foodIds).stream()
                    .collect(Collectors.toMap(Food::getId, Function.identity()));
            String contractNo = trim(request.contractNo());
            String reason = contractNo.isEmpty() ? "Hợp đồng mới" : "Hợp đồng " + contractNo;
            // Giá theo hợp đồng áp dụng ngay khi lưu (không hẹn theo ngày bắt đầu hợp đồng)
            for (SupplierContractRequest.Line line : request.lines()) {
                Food food = foods.get(line.foodId());
                if (food == null) {
                    throw GlobalException.of(ApiCode.FOOD_NOT_FOUND);
                }
                apply(food, supplierId, line.price(), reason, currentUser.userId());
            }
            supplier.changeContract(
                    contractNo.isEmpty() ? null : contractNo,
                    request.contractStart(),
                    request.contractEnd(),
                    currentUser.userId());
            foodRepository.flush();
            log.info("{}|lines={}|END", logPrefix, request.lines().size());
            return mapper.toResponse(supplier, true, today());
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    // Đổi trên thực phẩm rồi ghi từng trường đổi vào lịch sử thực phẩm kèm lý do
    private void apply(Food food, Long supplierId, BigDecimal price, String reason, Long userId) {
        Long oldSupplierId = food.getSupplierId();
        BigDecimal oldPrice = food.getUnitPrice();
        food.changePrice(supplierId, price, userId);
        Map<Long, String> names = supplierNames(oldSupplierId, supplierId);
        if (oldPrice == null || oldPrice.compareTo(price) != 0) {
            foodHistoryService.recordPriceChange(
                    food.getId(), userId, FoodHistoryServiceImpl.FIELD_PRICE, plain(oldPrice), plain(price), reason);
        }
        if (!Objects.equals(oldSupplierId, supplierId)) {
            foodHistoryService.recordPriceChange(
                    food.getId(),
                    userId,
                    FoodHistoryServiceImpl.FIELD_SUPPLIER,
                    names.get(oldSupplierId),
                    names.get(supplierId),
                    reason);
        }
    }

    private FoodPriceBook toBook(List<Food> foods) {
        Map<Long, FoodPriceBook.Entry> entries = new HashMap<>();
        foods.forEach(
                food -> entries.put(food.getId(), new FoodPriceBook.Entry(food.getSupplierId(), food.getUnitPrice())));
        List<Long> supplierIds = foods.stream()
                .map(Food::getSupplierId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, FoodPriceBook.SupplierInfo> suppliers = new HashMap<>();
        if (!supplierIds.isEmpty()) {
            for (Supplier s : supplierRepository.findAllById(supplierIds)) {
                suppliers.put(
                        s.getId(),
                        new FoodPriceBook.SupplierInfo(
                                s.getId(), s.getName(), s.getContractNo(), s.getContractStart(), s.getContractEnd()));
            }
        }
        return new FoodPriceBook(entries, suppliers, today());
    }

    private Map<Long, String> supplierNames(Long... ids) {
        List<Long> wanted =
                java.util.Arrays.stream(ids).filter(Objects::nonNull).distinct().toList();
        if (wanted.isEmpty()) {
            return Map.of();
        }
        return supplierRepository.findAllById(wanted).stream()
                .collect(Collectors.toMap(Supplier::getId, Supplier::getName));
    }

    private static boolean covers(Supplier supplier, LocalDate date) {
        return supplier.getContractStart() != null
                && supplier.getContractEnd() != null
                && !date.isBefore(supplier.getContractStart())
                && !date.isAfter(supplier.getContractEnd());
    }

    private static String plain(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }

    private Food findFood(Long foodId) {
        return foodRepository.findById(foodId).orElseThrow(() -> GlobalException.of(ApiCode.FOOD_NOT_FOUND));
    }

    private Supplier findSupplier(Long supplierId) {
        return supplierRepository
                .findById(supplierId)
                .orElseThrow(() -> GlobalException.of(ApiCode.SUPPLIER_NOT_FOUND));
    }

    private Supplier requireActiveSupplier(Long supplierId) {
        Supplier supplier = findSupplier(supplierId);
        if (supplier.getStatus() != CatalogStatus.ACTIVE) {
            throw GlobalException.of(ApiCode.SUPPLIER_INACTIVE);
        }
        return supplier;
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
