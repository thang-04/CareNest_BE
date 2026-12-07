package com.carenest.entity.meals;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * Bản dự trù hàng tươi của một điểm trường theo kỳ (NUT-07). Lượng từng ngày theo bản cân đối lần 1 nên tự đổi theo khi
 * cân đối của ngày đó được lưu lại ({@link #syncDay}); các thông tin còn lại lưu xong không sửa.
 */
@Getter
@Entity
@Table(name = "fresh_forecasts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FreshForecast {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campus_id", nullable = false)
    private Long campusId;

    @Column(name = "period_from", nullable = false)
    private LocalDate periodFrom;

    @Column(name = "period_to", nullable = false)
    private LocalDate periodTo;

    @Column(nullable = false, length = 500)
    private String note = "";

    @ElementCollection(fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @CollectionTable(name = "fresh_forecast_counts", joinColumns = @JoinColumn(name = "forecast_id"))
    @OrderColumn(name = "sort_order")
    private List<FreshForecastCount> counts = new ArrayList<>();

    @OneToMany(mappedBy = "forecast", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @OrderBy("id")
    private List<FreshForecastDryOrder> dryOrder = new ArrayList<>();

    @OneToMany(mappedBy = "forecast", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("menuDate, id")
    private List<FreshForecastLine> lines = new ArrayList<>();

    @Column(name = "created_by")
    private Long createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static FreshForecast of(
            Long campusId,
            LocalDate periodFrom,
            LocalDate periodTo,
            String note,
            List<FreshForecastCount> counts,
            List<FreshForecastLine> lines,
            Long createdBy) {
        FreshForecast forecast = new FreshForecast();
        forecast.campusId = campusId;
        forecast.periodFrom = periodFrom;
        forecast.periodTo = periodTo;
        forecast.note = note;
        forecast.createdBy = createdBy;
        forecast.counts.addAll(counts);
        lines.forEach(line -> {
            line.attachTo(forecast);
            forecast.lines.add(line);
        });
        return forecast;
    }

    /** Lượng hàng khô đặt cho kỳ; chỉ gán trước khi lưu (bản dự trù lưu xong không sửa). */
    public void orderDry(List<FreshForecastDryOrder> order) {
        this.dryOrder.clear();
        order.forEach(line -> {
            line.attachTo(this);
            dryOrder.add(line);
        });
    }

    /** Thay lượng của một ngày và số trẻ dự kiến theo bản cân đối lần 1 mới lưu. */
    public void syncDay(LocalDate date, List<FreshForecastLine> newLines, List<FreshForecastCount> newCounts) {
        // Sửa tại chỗ dòng đã có (khóa duy nhất ngày + thực phẩm), bỏ dòng không còn, thêm dòng mới
        Map<Long, FreshForecastLine> existing = new HashMap<>();
        lines.stream()
                .filter(line -> line.getMenuDate().equals(date))
                .forEach(line -> existing.put(line.getFoodId(), line));
        Set<Long> kept = new HashSet<>();
        for (FreshForecastLine incoming : newLines) {
            kept.add(incoming.getFoodId());
            FreshForecastLine current = existing.get(incoming.getFoodId());
            if (current == null) {
                incoming.attachTo(this);
                lines.add(incoming);
            } else {
                current.changeQuantity(incoming.getQuantity());
            }
        }
        lines.removeIf(line -> line.getMenuDate().equals(date) && !kept.contains(line.getFoodId()));
        counts.clear();
        counts.addAll(newCounts);
    }

    public boolean covers(LocalDate date) {
        return !date.isBefore(periodFrom) && !date.isAfter(periodTo);
    }
}
