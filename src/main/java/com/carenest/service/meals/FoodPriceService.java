package com.carenest.service.meals;

import com.carenest.dto.meals.SupplierContractRequest;
import com.carenest.dto.meals.SupplierFoodResponse;
import com.carenest.dto.meals.SupplierResponse;
import com.carenest.security.CurrentUser;
import com.carenest.utils.Constants;
import com.carenest.utils.enums.ContractStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Giá và NCC đang áp dụng của thực phẩm, hợp đồng NCC (NUT-27). Thắng chốt 07/12/2026 (G94-559): giá nằm trên
 * {@code foods}, đổi giá có hiệu lực ngay khi lưu và ghi lịch sử thực phẩm; không còn bảng giá theo ngày hiệu lực.
 */
public interface FoodPriceService {

    /** Nạp bảng giá cho các thực phẩm; mọi phép tính chi phí tra giá qua đây. */
    FoodPriceBook book(Collection<Long> foodIds);

    /** Bảng giá của toàn bộ danh mục (danh sách thực phẩm). */
    FoodPriceBook bookAll();

    /** Gán NCC lúc tạo thực phẩm (giá ban đầu đã nằm trên thực phẩm). */
    void recordInitialPrice(Long foodId, Long supplierId, BigDecimal price, Long userId);

    /** Đổi giá và/hoặc NCC, áp dụng ngay; lý do bắt buộc khi NCC đang áp dụng còn hạn hợp đồng. */
    void changePrice(CurrentUser currentUser, Long foodId, Long supplierId, BigDecimal price, String reason);

    List<SupplierFoodResponse> getSupplierFoods(Long supplierId, LocalDate date);

    SupplierResponse applyContract(CurrentUser currentUser, Long supplierId, SupplierContractRequest request);

    /** Bảng giá đã nạp cho một nhóm thực phẩm: giá và NCC đang áp dụng của từng thực phẩm. */
    final class FoodPriceBook {

        /** Giá đang áp dụng; {@code supplierId} null khi chưa gán NCC. */
        public record Entry(Long supplierId, BigDecimal price) {}

        /** Thông tin NCC cần cho hiển thị và kiểm hạn hợp đồng. */
        public record SupplierInfo(
                Long id, String name, String contractNo, LocalDate contractStart, LocalDate contractEnd) {

            public boolean covers(LocalDate date) {
                return contractStart != null
                        && contractEnd != null
                        && !date.isBefore(contractStart)
                        && !date.isAfter(contractEnd);
            }
        }

        /** Giá và NCC của thực phẩm. */
        public record PriceAt(BigDecimal price, Long supplierId, String supplierName, ContractStatus contractStatus) {}

        private final Map<Long, Entry> entries;
        private final Map<Long, SupplierInfo> suppliers;
        private final LocalDate today;

        public FoodPriceBook(Map<Long, Entry> entries, Map<Long, SupplierInfo> suppliers, LocalDate today) {
            this.entries = entries;
            this.suppliers = suppliers;
            this.today = today;
        }

        /** Giá đang áp dụng; {@code date} chỉ để các nơi gọi theo ngày giữ nguyên chữ ký (giá không còn theo ngày). */
        public BigDecimal price(Long foodId, LocalDate date) {
            Entry entry = foodId == null ? null : entries.get(foodId);
            return entry == null ? null : entry.price();
        }

        public PriceAt at(Long foodId, LocalDate date) {
            Entry entry = foodId == null ? null : entries.get(foodId);
            if (entry == null) {
                return new PriceAt(null, null, null, ContractStatus.NONE);
            }
            SupplierInfo supplier = entry.supplierId() == null ? null : suppliers.get(entry.supplierId());
            return new PriceAt(
                    entry.price(),
                    entry.supplierId(),
                    supplier == null ? null : supplier.name(),
                    contractStatus(supplier, today));
        }

        public SupplierInfo supplier(Long supplierId) {
            return supplierId == null ? null : suppliers.get(supplierId);
        }

        public static ContractStatus contractStatus(SupplierInfo supplier, LocalDate today) {
            if (supplier == null || supplier.contractStart() == null || supplier.contractEnd() == null) {
                return ContractStatus.NONE;
            }
            if (today.isBefore(supplier.contractStart())) {
                return ContractStatus.NOT_STARTED;
            }
            if (today.isAfter(supplier.contractEnd())) {
                return ContractStatus.EXPIRED;
            }
            return today.plusDays(Constants.Nutrition.CONTRACT_EXPIRING_DAYS).isBefore(supplier.contractEnd())
                    ? ContractStatus.ACTIVE
                    : ContractStatus.EXPIRING;
        }
    }
}
