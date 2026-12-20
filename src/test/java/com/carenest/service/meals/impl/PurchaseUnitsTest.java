package com.carenest.service.meals.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PurchaseUnitsTest {

    @ParameterizedTest
    @ValueSource(strings = {"hộp 100 g", "quả", "chai 1 kg", "Gói 400g", "bìa 300 g", "bó"})
    @DisplayName("NUT-12: hộp, quả, chai, gói… là đơn vị đếm được")
    void countableUnits(String unit) {
        assertThat(PurchaseUnits.countable(unit)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"kg", "Kg", "g", "lít", "Lít", "l", "ml", "lạng", "kilogam", " "})
    @DisplayName("NUT-12: đơn vị cân đo (hoặc trống) mua lẻ được")
    void measureUnits(String unit) {
        assertThat(PurchaseUnits.countable(unit)).isFalse();
    }

    @Test
    @DisplayName("NUT-12: làm tròn lên bội số quy cách khi đếm được; kg theo bước 0,1")
    void forOrder() {
        assertThat(PurchaseUnits.forOrder(new BigDecimal("1140"), "hộp 100 g", new BigDecimal("100")))
                .isEqualByComparingTo("1200");
        assertThat(PurchaseUnits.forOrder(new BigDecimal("1200"), "hộp 100 g", new BigDecimal("100")))
                .isEqualByComparingTo("1200");
        assertThat(PurchaseUnits.forOrder(new BigDecimal("48530.68"), "quả", new BigDecimal("55")))
                .isEqualByComparingTo("48565");
        assertThat(PurchaseUnits.forOrder(new BigDecimal("59300.5"), "kg", new BigDecimal("1000")))
                .isEqualByComparingTo("59300");
        assertThat(PurchaseUnits.forOrder(BigDecimal.ZERO, "hộp 100 g", new BigDecimal("100")))
                .isEqualByComparingTo("0");
    }

    @Test
    void orderInTenthsOfPurchaseUnit() {
        BigDecimal kg = new BigDecimal("1000");
        assertThat(PurchaseUnits.forOrder(new BigDecimal("1234"), "kg", kg)).isEqualByComparingTo("1200");
        assertThat(PurchaseUnits.forOrder(new BigDecimal("1250"), "lít", kg)).isEqualByComparingTo("1300");
        assertThat(PurchaseUnits.forOrder(new BigDecimal("30"), "kg", kg)).isEqualByComparingTo("100");
        assertThat(PurchaseUnits.forOrder(new BigDecimal("31.76"), "g", BigDecimal.ONE))
                .isEqualByComparingTo("31.8");
        assertThat(PurchaseUnits.forOrder(new BigDecimal("31.74"), "ml", BigDecimal.ONE))
                .isEqualByComparingTo("31.7");
        assertThat(PurchaseUnits.forOrder(BigDecimal.ZERO, "kg", kg)).isEqualByComparingTo("0");
    }
}
