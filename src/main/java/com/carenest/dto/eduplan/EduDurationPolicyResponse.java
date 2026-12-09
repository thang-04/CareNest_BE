package com.carenest.dto.eduplan;

import com.carenest.utils.enums.EduDuration;

/** Giới hạn số tuần cố định (EDU-56) để Web hiển thị và kiểm nhanh; BE vẫn kiểm khi gửi. */
public record EduDurationPolicyResponse(Limits theme, Limits branch) {
    public record Limits(int minWeeks, int maxWeeks) {
        static Limits of(EduDuration d) {
            return new Limits(d.minWeeks(), d.maxWeeks());
        }
    }

    public static EduDurationPolicyResponse fixed() {
        return new EduDurationPolicyResponse(Limits.of(EduDuration.THEME), Limits.of(EduDuration.BRANCH));
    }
}
