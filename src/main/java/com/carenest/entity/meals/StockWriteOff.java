package com.carenest.entity.meals;

import jakarta.persistence.Column;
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
import org.hibernate.annotations.CreationTimestamp;

/**
 * Phiếu xuất kho khô (NUT-30): xuất hủy lô hết hạn hoặc hư hỏng, kèm lý do. Chỉ thêm, không sửa; số lượng từng lô
 * nằm ở bút toán {@code WRITE_OFF} của phiếu.
 */
@Getter
@Entity
@Table(name = "stock_write_offs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockWriteOff {

    /** Mã phiếu XH-yyyyMMdd-điểm trường-số thứ tự trong ngày. */
    public static final String CODE_PREFIX = "XH";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40)
    private String code;

    @Column(name = "campus_id", nullable = false)
    private Long campusId;

    @Column(name = "write_off_date", nullable = false)
    private LocalDate writeOffDate;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "created_by")
    private Long createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public StockWriteOff(String code, Long campusId, LocalDate writeOffDate, String reason, Long createdBy) {
        this.code = code;
        this.campusId = campusId;
        this.writeOffDate = writeOffDate;
        this.reason = reason;
        this.createdBy = createdBy;
    }
}
