package com.carenest.entity.meals;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLRestriction;

/**
 * Lượng hàng khô đặt cho kỳ của bản dự trù (NUT-12), đơn vị gốc g/ml; chụp lúc lưu, không tính lại. Lưu chung bảng
 * dòng dự trù, phân biệt bằng {@code menu_date IS NULL}.
 */
@Entity
@Table(name = "fresh_forecast_lines")
@SQLRestriction("menu_date IS NULL")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FreshForecastDryOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "forecast_id")
    private FreshForecast forecast;

    @Column(name = "food_id", nullable = false)
    private Long foodId;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal quantity;

    public FreshForecastDryOrder(Long foodId, BigDecimal quantity) {
        this.foodId = foodId;
        this.quantity = quantity;
    }

    public Long foodId() {
        return foodId;
    }

    public BigDecimal quantity() {
        return quantity;
    }

    void changeQuantity(BigDecimal value) {
        this.quantity = value;
    }

    void attachTo(FreshForecast forecast) {
        this.forecast = forecast;
    }
}
