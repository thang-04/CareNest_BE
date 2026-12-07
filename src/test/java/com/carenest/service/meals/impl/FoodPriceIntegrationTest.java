package com.carenest.service.meals.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.carenest.dto.meals.FoodHistoryResponse;
import com.carenest.dto.meals.SupplierContractRequest;
import com.carenest.dto.meals.SupplierResponse;
import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.security.TestPermissions;
import com.carenest.service.meals.FoodHistoryService;
import com.carenest.service.meals.FoodPriceService;
import com.carenest.service.meals.FoodPriceService.FoodPriceBook;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.ContractStatus;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** NUT-27: giá và NCC nằm trên thực phẩm, đổi áp dụng ngay và ghi lịch sử; lý do khi đổi trong hạn hợp đồng; hợp đồng mới. */
@SpringBootTest
@Transactional
@Testcontainers(disabledWithoutDocker = true)
class FoodPriceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @Autowired
    private FoodPriceService foodPriceService;

    @Autowired
    private FoodHistoryService foodHistoryService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private Clock clock;

    private CurrentUser vicePrincipal;
    private LocalDate today;
    private long rice;
    private long oldSupplier;
    private long newSupplier;

    @BeforeEach
    void setUp() {
        today = LocalDate.now(clock);
        long userId = jdbc.queryForObject(
                "INSERT INTO user_accounts (keycloak_user_id, username, full_name) VALUES ('kc-v', 'v', 'v') RETURNING id",
                Long.class);
        vicePrincipal = new CurrentUser(
                userId,
                "kc-v",
                "v",
                "v",
                null,
                Set.of(CareNestRole.VICE_PRINCIPAL),
                TestPermissions.defaultsOf(CareNestRole.VICE_PRINCIPAL));
        // Hợp đồng NCC cũ còn hạn tới hết 30 ngày nữa
        oldSupplier = jdbc.queryForObject(
                "INSERT INTO suppliers (name, phone, contract_no, contract_start, contract_end)"
                        + " VALUES ('NCC cũ', '0900000011', 'HĐ-C', ?, ?) RETURNING id",
                Long.class,
                today.minusMonths(6),
                today.plusDays(30));
        newSupplier = jdbc.queryForObject(
                "INSERT INTO suppliers (name, phone) VALUES ('NCC mới', '0900000012') RETURNING id", Long.class);
        rice = jdbc.queryForObject(
                "INSERT INTO foods (code, name, food_group, unit, purchase_unit, purchase_unit_size, unit_price,"
                        + " supplier_id, kcal, protein, lipid, glucid, nutrient_source, storage, origin)"
                        + " VALUES ('GAO-P', 'Gạo', 'GRAIN', 'g', 'kg', 1000, 18000, ?, 350, 7, 1, 77, 'TEST', 'DRY',"
                        + " 'PLANT') RETURNING id",
                Long.class,
                oldSupplier);
    }

    @Test
    @DisplayName("NUT-27: đổi giá áp dụng ngay, ghi lịch sử giá kèm lý do")
    void changeAppliesNowAndIsLogged() {
        foodPriceService.changePrice(vicePrincipal, rice, oldSupplier, new BigDecimal("19000"), "PL1");

        FoodPriceBook book = foodPriceService.book(List.of(rice));
        assertThat(book.price(rice, today)).isEqualByComparingTo("19000");
        assertThat(book.at(rice, today).contractStatus()).isEqualTo(ContractStatus.EXPIRING);
        assertThat(foodHistoryService.getHistory(rice))
                .filteredOn(h -> "Đơn giá".equals(h.field()))
                .singleElement()
                .satisfies(h -> {
                    assertThat(h.oldValue()).isEqualTo("18000");
                    assertThat(h.newValue()).isEqualTo("19000");
                    assertThat(h.note()).isEqualTo("PL1");
                });
    }

    @Test
    @DisplayName("NUT-27: đổi giá khi NCC còn hạn hợp đồng phải ghi lý do; hết hạn thì không bắt")
    void reasonRequiredWithinContract() {
        assertThatThrownBy(() -> foodPriceService.changePrice(
                        vicePrincipal, rice, oldSupplier, new BigDecimal("19000"), " "))
                .extracting(ex -> ((GlobalException) ex).getApiCode())
                .isEqualTo(ApiCode.FOOD_PRICE_REASON_REQUIRED);
        jdbc.update("UPDATE suppliers SET contract_end = ? WHERE id = ?", today.minusDays(1), oldSupplier);
        entityManager.clear();
        foodPriceService.changePrice(vicePrincipal, rice, oldSupplier, new BigDecimal("19000"), null);
        assertThat(foodPriceService.book(List.of(rice)).price(rice, today)).isEqualByComparingTo("19000");
    }

    @Test
    @DisplayName("NUT-27: áp dụng hợp đồng mới chuyển NCC và giá ngay khi lưu; ngày bắt đầu đã qua bị từ chối")
    void applyContractHandsOverSupplier() {
        LocalDate start = today.plusDays(31);
        SupplierResponse supplier = foodPriceService.applyContract(
                vicePrincipal,
                newSupplier,
                new SupplierContractRequest(
                        "HĐ-M",
                        start,
                        start.plusYears(1).minusDays(1),
                        List.of(new SupplierContractRequest.Line(rice, new BigDecimal("17500")))));

        assertThat(supplier.contractNo()).isEqualTo("HĐ-M");
        assertThat(supplier.contractStatus()).isEqualTo(ContractStatus.NOT_STARTED);
        FoodPriceBook book = foodPriceService.book(List.of(rice));
        assertThat(book.at(rice, today).supplierName()).isEqualTo("NCC mới");
        assertThat(book.price(rice, today)).isEqualByComparingTo("17500");
        assertThat(foodPriceService.getSupplierFoods(newSupplier, today))
                .singleElement()
                .satisfies(f -> assertThat(f.foodId()).isEqualTo(rice));
        assertThat(foodHistoryService.getHistory(rice))
                .extracting(FoodHistoryResponse::field)
                .contains("Đơn giá", "Nhà cung cấp");
        assertThatThrownBy(() -> foodPriceService.applyContract(
                        vicePrincipal,
                        newSupplier,
                        new SupplierContractRequest(
                                "HĐ-X",
                                today.minusDays(1),
                                today.plusYears(1),
                                List.of(new SupplierContractRequest.Line(rice, new BigDecimal("17000"))))))
                .extracting(ex -> ((GlobalException) ex).getApiCode())
                .isEqualTo(ApiCode.FOOD_PRICE_DATE_PAST);
    }
}
