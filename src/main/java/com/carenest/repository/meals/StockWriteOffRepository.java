package com.carenest.repository.meals;

import com.carenest.entity.meals.StockWriteOff;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockWriteOffRepository extends JpaRepository<StockWriteOff, Long> {

    /** Số phiếu xuất hủy đã lập trong ngày của điểm trường, để đánh số tiếp (gọi khi đang khóa điểm trường). */
    long countByCampusIdAndWriteOffDate(Long campusId, LocalDate writeOffDate);
}
