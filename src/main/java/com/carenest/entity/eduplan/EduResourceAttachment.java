package com.carenest.entity.eduplan;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * EDU-81/82: học liệu gắn vào mục hoạt động ({@code ngày#mục}) của giáo án ngày; không chứa tệp. D28: lưu ở đúng dòng ngày
 * (edu_resource_attachments.day_plan_id); code làm việc với id giáo án tuần (dòng thứ Hai), repository tìm/tạo dòng ngày.
 */
@Entity
@Table(name = "edu_resource_attachments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduResourceAttachment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Id giáo án tuần (dòng thứ Hai cùng hồ sơ, cùng tuần với dòng ngày đang gắn)
    @org.hibernate.annotations.Formula("(select m.id from edu_day_plans x join edu_day_plans m"
            + " on m.day_dossier_id = x.day_dossier_id and m.week_start = x.week_start and m.day_date = m.week_start"
            + " where x.id = day_plan_id)")
    private Long dayPlanId;

    // Dòng ngày thật của mục hoạt động
    @Column(name = "day_plan_id", nullable = false)
    @lombok.Getter(AccessLevel.NONE)
    private Long dayRowId;

    /** Repository gán dòng ngày trước khi lưu. */
    public void placeOnDayRow(Long rowId) {
        dayRowId = rowId;
    }

    public boolean placed() {
        return dayRowId != null;
    }

    @Column(nullable = false, length = 180)
    private String activityKey;

    @Column(nullable = false, length = 1000)
    private String activityLabel;

    @Column(nullable = false)
    private Long itemId;

    /** Thứ tự trong mục; trùng số thì xếp theo id (học liệu gắn sau đứng sau). */
    @Column(nullable = false)
    private int sortOrder;

    @Column(nullable = false)
    private Long createdBy;

    @Column(nullable = false)
    private Instant createdAt;

    public static EduResourceAttachment of(
            Long docId, String key, String label, Long itemId, int sortOrder, Long userId, Instant now) {
        EduResourceAttachment a = new EduResourceAttachment();
        a.dayPlanId = docId;
        a.activityKey = key;
        a.activityLabel = label;
        a.itemId = itemId;
        a.sortOrder = sortOrder;
        a.createdBy = userId;
        a.createdAt = now;
        return a;
    }

    public void moveTo(int position) {
        sortOrder = position;
    }
}
