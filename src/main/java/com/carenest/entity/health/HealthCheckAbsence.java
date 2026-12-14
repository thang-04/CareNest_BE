package com.carenest.entity.health;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLRestriction;

/**
 * Trẻ chưa có kết quả khi đóng đợt/kỳ ("Vắng"), kèm lớp lúc đóng; mở lại thì xóa. Lưu là dòng {@code health_measurements}
 * có {@code absent = true}, không số đo (V286); ngày = ngày đóng, người = người đóng (tự đóng: null).
 */
@Getter
@Entity
@Table(name = "health_measurements")
@SQLRestriction("absent = true")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HealthCheckAbsence {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "campaign_id", nullable = false, updatable = false)
    private Long campaignId;

    @Column(name = "child_id", nullable = false, updatable = false)
    private Long childId;

    @Column(name = "classroom_id", nullable = false, updatable = false)
    private Long classroomId;

    @Column(nullable = false, updatable = false)
    private LocalDate date;

    @Column(name = "measured_by", updatable = false)
    private Long recordedBy;

    @Column(nullable = false, updatable = false)
    private boolean absent = true;

    public static HealthCheckAbsence of(
            Long campaignId, Long childId, Long classroomId, LocalDate date, Long recordedBy) {
        HealthCheckAbsence absence = new HealthCheckAbsence();
        absence.campaignId = campaignId;
        absence.childId = childId;
        absence.classroomId = classroomId;
        absence.date = date;
        absence.recordedBy = recordedBy;
        return absence;
    }
}
