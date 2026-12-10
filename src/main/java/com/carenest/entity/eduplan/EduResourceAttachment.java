package com.carenest.entity.eduplan;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** EDU-81/82: view nhận ID tuần và ánh xạ học liệu đến đúng dòng ngày theo mục hoạt động ({@code ngày#mục}) của giáo án ngày; không chứa tệp. */
@Entity
@Table(name = "edu_week_resource_attachments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduResourceAttachment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long dayPlanId;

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
