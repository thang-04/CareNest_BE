package com.carenest.entity.observation;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.SQLRestriction;

/** Mở lại nhận xét tuần đã khóa của một lớp – tuần tới hạn validUntil (HT, PHT điểm trường; OBS-29). */
@Getter
@Entity
@Table(name = "evaluation_unlocks")
// Dùng chung bảng evaluation_unlocks với kind = WEEK, period_key = thứ Hai đầu tuần (V266)
@SQLRestriction("kind = 'WEEK'")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WeeklyCommentUnlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20, updatable = false)
    private String kind = "WEEK";

    @Column(name = "classroom_id", nullable = false)
    private Long classroomId;

    @Column(name = "campus_id", nullable = false)
    private Long campusId;

    @Convert(converter = ObservationConverters.IsoDate.class)
    @Column(name = "period_key", nullable = false, length = 40, updatable = false)
    private LocalDate weekStart;

    @Column(name = "valid_until", nullable = false)
    private Instant validUntil;

    @Column(nullable = false, length = 300)
    private String reason;

    @Column(name = "unlocked_by", nullable = false)
    private Long unlockedBy;

    @Column(name = "unlocked_at", nullable = false)
    private Instant unlockedAt;

    @Column(name = "revoked_by")
    private Long revokedBy;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    public static WeeklyCommentUnlock create(
            Long classroomId,
            Long campusId,
            LocalDate weekStart,
            Instant validUntil,
            String reason,
            Long unlockedBy,
            Instant unlockedAt) {
        WeeklyCommentUnlock unlock = new WeeklyCommentUnlock();
        unlock.classroomId = classroomId;
        unlock.campusId = campusId;
        unlock.weekStart = weekStart;
        unlock.validUntil = validUntil;
        unlock.reason = reason;
        unlock.unlockedBy = unlockedBy;
        unlock.unlockedAt = unlockedAt;
        return unlock;
    }

    public boolean isActiveAt(Instant now) {
        return validUntil.isAfter(now);
    }

    /** Kết thúc sớm: hạn = lúc thu hồi, giữ bản ghi làm lịch sử. */
    public void revoke(Long userId, Instant at) {
        this.validUntil = at;
        this.revokedBy = userId;
        this.revokedAt = at;
    }
}
