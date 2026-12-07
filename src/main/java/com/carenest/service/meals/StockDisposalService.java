package com.carenest.service.meals;

import com.carenest.dto.meals.StockDisposalRequest;
import com.carenest.dto.meals.StockDisposalResponse;
import com.carenest.security.CurrentUser;

/** Xuất kho khô ngoài trừ theo suất: xuất hủy lô hết hạn hoặc hư hỏng (NUT-30). */
public interface StockDisposalService {

    /** Xuất hủy các lô hết hạn hoặc còn hạn bị hư hỏng, kèm lý do; trừ tồn từng lô, ghi bút toán {@code WRITE_OFF}. */
    StockDisposalResponse createWriteOff(CurrentUser currentUser, StockDisposalRequest request);
}
