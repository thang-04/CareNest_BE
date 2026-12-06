package com.carenest.utils.enums;

/** Số tuần học cố định của chủ đề lớn và chủ đề nhánh (EDU-56 sửa 07/12/2026: không cấu hình, không lưu DB). */
public enum EduDuration {
    THEME(2, 4),
    BRANCH(1, 2);

    private final int minWeeks;
    private final int maxWeeks;

    EduDuration(int minWeeks, int maxWeeks) {
        this.minWeeks = minWeeks;
        this.maxWeeks = maxWeeks;
    }

    public int minWeeks() {
        return minWeeks;
    }

    public int maxWeeks() {
        return maxWeeks;
    }
}
