package com.carenest.service.observation.impl;

import com.carenest.dto.observation.WeeklyCommentDtos;
import com.carenest.utils.enums.Emotion;
import com.carenest.utils.enums.NapLevel;
import com.carenest.utils.enums.Participation;
import java.util.List;
import java.util.Map;

/** Viết bản nháp nhận xét tuần cho một trẻ từ số liệu tuần (OBS-29); GV luôn đọc, sửa rồi mới gửi. */
interface WeeklyCommentDraftGenerator {

    /** Số liệu tuần của một trẻ, không có họ tên hay định danh: câu nháp gọi trẻ là "con". */
    record WeekFacts(
            int presentDays,
            int schoolDays,
            Map<Emotion, Integer> emotion,
            Map<Participation, Integer> participation,
            Map<NapLevel, Integer> nap,
            List<WeeklyCommentDtos.MealWeek> meals,
            List<String> metGoals,
            List<String> unmetGoals,
            int flagCount,
            boolean weeklyTicket,
            /** ATT-14: số ngày trong presentDays trẻ chỉ học một buổi. */
            int halfDays) {

        WeekFacts(
                int presentDays,
                int schoolDays,
                Map<Emotion, Integer> emotion,
                Map<Participation, Integer> participation,
                Map<NapLevel, Integer> nap,
                List<WeeklyCommentDtos.MealWeek> meals,
                List<String> metGoals,
                List<String> unmetGoals,
                int flagCount,
                boolean weeklyTicket) {
            this(
                    presentDays,
                    schoolDays,
                    emotion,
                    participation,
                    nap,
                    meals,
                    metGoals,
                    unmetGoals,
                    flagCount,
                    weeklyTicket,
                    0);
        }
    }

    String write(WeekFacts facts);
}
