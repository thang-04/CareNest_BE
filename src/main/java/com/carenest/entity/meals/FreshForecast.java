package com.carenest.entity.meals;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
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
 * Bản dự trù hàng tươi của một điểm trường theo kỳ (NUT-07). Bản nháp chưa có dòng, sửa được ghi chú và hàng khô; chốt
 * thì đóng băng số và không sửa nữa.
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

    @OneToMany(mappedBy = "forecast", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @Fetch(FetchMode.SUBSELECT)
    @OrderBy("id")
    private List<FreshForecastDryOrder> dryOrder = new ArrayList<>();

    @OneToMany(mappedBy = "forecast", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("menuDate, id")
    private List<FreshForecastLine> lines = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FreshForecastStatus status = FreshForecastStatus.DRAFT;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "confirmed_by")
    private Long confirmedBy;

    // Hàng khô chưa ai sửa tay thì tự theo thực đơn; sửa tay rồi thì giữ nguyên
    @Column(name = "dry_order_edited", nullable = false)
    private boolean dryOrderEdited;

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
            List<FreshForecastLine> lines,
            Long createdBy) {
        FreshForecast forecast = new FreshForecast();
        forecast.campusId = campusId;
        forecast.periodFrom = periodFrom;
        forecast.periodTo = periodTo;
        forecast.note = note;
        forecast.createdBy = createdBy;
        forecast.status = FreshForecastStatus.DRAFT;
        lines.forEach(line -> {
            line.attachTo(forecast);
            forecast.lines.add(line);
        });
        return forecast;
    }

    public static FreshForecast draft(
            Long campusId, LocalDate periodFrom, LocalDate periodTo, String note, Long createdBy) {
        FreshForecast forecast = new FreshForecast();
        forecast.campusId = campusId;
        forecast.periodFrom = periodFrom;
        forecast.periodTo = periodTo;
        forecast.note = note;
        forecast.createdBy = createdBy;
        forecast.status = FreshForecastStatus.DRAFT;
        return forecast;
    }

    /** Sửa bản nháp: dryOrder null nghĩa là bỏ hàng khô đã sửa tay để tính lại theo thực đơn. */
    public void editDraft(String note, List<FreshForecastDryOrder> dryOrder) {
        requireDraft();
        this.note = note;
        this.dryOrder.clear();
        if (dryOrder != null) {
            orderDry(dryOrder);
        }
        this.dryOrderEdited = dryOrder != null;
    }

    /** Chốt: ghi số đóng băng, không sửa được nữa. */
    public void confirm(
            List<FreshForecastLine> newLines, List<FreshForecastDryOrder> dryOrder, Long userId, Instant now) {
        requireDraft();
        lines.clear();
        newLines.forEach(line -> {
            line.attachTo(this);
            lines.add(line);
        });
        orderDry(dryOrder);
        this.status = FreshForecastStatus.CONFIRMED;
        this.confirmedBy = userId;
        this.confirmedAt = now;
    }

    public boolean isDraft() {
        return status == FreshForecastStatus.DRAFT;
    }

    private void requireDraft() {
        if (!isDraft()) {
            throw new IllegalStateException("Bản dự trù đã chốt");
        }
    }

    /** Lượng hàng khô đặt cho kỳ; gán khi lập, sửa nháp hoặc chốt. */
    public void orderDry(List<FreshForecastDryOrder> order) {
        this.dryOrder.clear();
        order.forEach(line -> {
            line.attachTo(this);
            dryOrder.add(line);
        });
    }

    /** Thay lượng của một ngày theo bản cân đối lần 1 mới lưu. */
    public void syncDay(LocalDate date, List<FreshForecastLine> newLines) {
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
    }

    public boolean covers(LocalDate date) {
        return !date.isBefore(periodFrom) && !date.isAfter(periodTo);
    }
}
