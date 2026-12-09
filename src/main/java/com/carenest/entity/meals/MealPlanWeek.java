package com.carenest.entity.meals;

import com.carenest.utils.enums.MealPlanStatus;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/** Kế hoạch thực đơn một tuần (thứ 2–6) cho cả trường, theo khối (NUT-08, NUT-13). */
@Getter
@Entity
@Table(name = "meal_plans")
@SQLRestriction("kind = 'WEEK'")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MealPlanWeek {

    private static final int SCHOOL_DAYS = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Thực đơn tuần dùng chung bảng với bộ thực đơn mẫu ({@link MenuTemplateSet}). */
    @Column(nullable = false, updatable = false, length = 10)
    private String kind = "WEEK";

    @Column(name = "week_start", nullable = false)
    private LocalDate weekStart;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private MealPlanStatus status = MealPlanStatus.DRAFT;

    @OneToMany(mappedBy = "week", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("menuDate, sortOrder")
    private List<MealPlanItem> items = new ArrayList<>();

    /** Lý do ngày nghỉ thêm theo ngày {@code yyyy-MM-dd}; chỉ có khóa cho ngày không có món. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "day_notes", nullable = false, columnDefinition = "jsonb")
    private Map<String, String> dayNotes = new HashMap<>();

    @Column(name = "published_by")
    private Long publishedBy;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static MealPlanWeek draft(LocalDate weekStart, Long createdBy) {
        MealPlanWeek week = new MealPlanWeek();
        week.weekStart = weekStart;
        week.createdBy = createdBy;
        week.updatedBy = createdBy;
        return week;
    }

    public boolean isPublished() {
        return status == MealPlanStatus.PUBLISHED;
    }

    /** Các ngày học của tuần (thứ Hai–thứ Sáu) theo ngày tăng dần, kèm món của từng ngày. */
    public List<MealPlanDay> getDays() {
        return IntStream.range(0, SCHOOL_DAYS)
                .mapToObj(i -> toDay(weekStart.plusDays(i)))
                .toList();
    }

    public Optional<MealPlanDay> day(LocalDate date) {
        long offset = date.toEpochDay() - weekStart.toEpochDay();
        return offset < 0 || offset >= SCHOOL_DAYS ? Optional.empty() : Optional.of(toDay(date));
    }

    /**
     * Ghi lưới tuần nháp: mỗi ngày gửi lên thay danh sách món và lý do nghỉ của ngày đó (danh sách rỗng = ngày nghỉ).
     */
    public void changeDays(List<MealPlanDay> newDays, Long updatedBy) {
        this.updatedBy = updatedBy;
        // Map mới để Hibernate thấy cột JSON đổi
        Map<String, String> notes = new HashMap<>(dayNotes == null ? Map.of() : dayNotes);
        for (MealPlanDay day : newDays) {
            replaceItems(day.getMenuDate(), day.getItems());
            if (day.getNote() == null) {
                notes.remove(day.getMenuDate().toString());
            } else {
                notes.put(day.getMenuDate().toString(), day.getNote());
            }
        }
        dayNotes = notes;
    }

    /**
     * Món của một ngày: giữ dòng trùng (bữa, khối, món) và chỉ đổi thứ tự, bỏ món không còn, thêm món mới. Không xóa hết
     * rồi chèn lại vì Hibernate chèn trước khi xóa ⇒ trùng khóa duy nhất.
     */
    private void replaceItems(LocalDate date, List<MealPlanItem> wanted) {
        items.removeIf(old -> old.getMenuDate().equals(date) && wanted.stream().noneMatch(w -> w.sameSlot(old)));
        for (int order = 0; order < wanted.size(); order++) {
            MealPlanItem item = existingItem(date, wanted.get(order)).orElse(wanted.get(order));
            if (item.getWeek() == null) {
                item.attachTo(this, date);
                items.add(item);
            }
            item.moveTo(order);
        }
    }

    private Optional<MealPlanItem> existingItem(LocalDate date, MealPlanItem wanted) {
        return items.stream()
                .filter(old -> old.getMenuDate().equals(date) && wanted.sameSlot(old))
                .findFirst();
    }

    private MealPlanDay toDay(LocalDate date) {
        List<MealPlanItem> dayItems = items.stream()
                .filter(item -> item.getMenuDate().equals(date))
                .sorted(Comparator.comparingInt(MealPlanItem::getSortOrder))
                .toList();
        return MealPlanDay.of(date, dayItems, dayNotes == null ? null : dayNotes.get(date.toString()));
    }

    /**
     * Sửa ngoại lệ một ngày của tuần đã công bố (NUT-08, P-39): thay món, giữ trạng thái công bố. Điều kiện ngày, giờ
     * chốt, lý do do service kiểm.
     */
    public void amendPublishedDay(LocalDate date, List<MealPlanItem> newItems, Long userId) {
        if (!isPublished()) {
            throw new IllegalStateException("Week " + weekStart + " is not published");
        }
        changeDays(List.of(MealPlanDay.of(date, newItems)), userId);
    }

    public void publish(Long userId, Instant at) {
        status = MealPlanStatus.PUBLISHED;
        publishedBy = userId;
        publishedAt = at;
        updatedBy = userId;
    }
}
