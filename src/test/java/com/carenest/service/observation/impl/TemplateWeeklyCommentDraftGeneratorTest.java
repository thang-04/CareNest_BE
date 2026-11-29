package com.carenest.service.observation.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.carenest.dto.observation.WeeklyCommentDtos;
import com.carenest.utils.enums.Emotion;
import com.carenest.utils.enums.MealSession;
import com.carenest.utils.enums.NapLevel;
import com.carenest.utils.enums.Participation;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TemplateWeeklyCommentDraftGeneratorTest {

    private final TemplateWeeklyCommentDraftGenerator generator = new TemplateWeeklyCommentDraftGenerator();

    @Test
    @DisplayName("OBS-29: nháp 2 đoạn văn xuôi từ số liệu tuần, gọi trẻ là con, không mã MT")
    void writesTwoProseParagraphs() {
        String text = generator.write(new WeeklyCommentDraftGenerator.WeekFacts(
                5,
                5,
                Map.of(Emotion.HAPPY, 4),
                Map.of(Participation.TICH_CUC, 3),
                Map.of(NapLevel.NGU_TOT, 5),
                List.of(meal(MealSession.LUNCH, 4, 1, 0)),
                List.of("MT3 – Trẻ nhảy bật xa", "MT1 – Trẻ nhận biết màu", "MT2 – Trẻ đếm đến 5"),
                List.of("MT7 – Trẻ kể chuyện theo tranh"),
                4,
                true));

        String[] paragraphs = text.split("\n\n");
        assertThat(paragraphs).hasSize(2);
        assertThat(paragraphs[0])
                .startsWith("Tuần này con đi học đều cả 5 ngày, vào lớp vui vẻ.")
                .contains(
                        "tham gia hoạt động tích cực",
                        "Về ăn uống: bữa trưa con ăn hết 4/5 ngày, ăn ít 1 ngày.",
                        "ngủ trưa ngon")
                .contains("\"trẻ nhảy bật xa\", \"trẻ nhận biết màu\"")
                .doesNotContain("đếm đến 5")
                .contains("4 cờ bé ngoan và nhận phiếu Bé ngoan của tuần");
        assertThat(paragraphs[1]).startsWith("Con còn lúng túng ở \"trẻ kể chuyện theo tranh\"");
        assertThat(text).doesNotContain("MT");
    }

    @Test
    @DisplayName("OBS-29: tuần ít dữ liệu vẫn có câu đi học và gợi ý gia đình, không bịa thêm")
    void sparseWeek() {
        String text = generator.write(new WeeklyCommentDraftGenerator.WeekFacts(
                2, 5, Map.of(), Map.of(), Map.of(), List.of(), List.of("MT (mã 9)"), List.of(), 0, false));

        assertThat(text)
                .startsWith("Tuần này con đi học 2/5 ngày.")
                .doesNotContain("ăn", "cờ", "làm tốt", "lúng túng")
                .endsWith("để con thêm tự tin nhé.");
    }

    @Test
    @DisplayName("ATT-14: tuần có ngày chỉ học một buổi thì nháp nói rõ")
    void mentionsHalfDays() {
        String text = generator.write(new WeeklyCommentDraftGenerator.WeekFacts(
                5, 5, Map.of(), Map.of(), Map.of(), List.of(), List.of(), List.of(), 0, false, 2));

        assertThat(text).startsWith("Tuần này con đi học đều cả 5 ngày (trong đó 2 ngày học một buổi).");
    }

    @Test
    @DisplayName("OBS-29: nghỉ cả tuần thì nháp hỏi thăm và gợi ý gia đình, không nhận xét hoạt động")
    void absentAllWeek() {
        String text = generator.write(new WeeklyCommentDraftGenerator.WeekFacts(
                0, 5, Map.of(), Map.of(), Map.of(), List.of(), List.of(), List.of("MT1 – Kể chuyện"), 0, false));

        assertThat(text.split("\n\n")).hasSize(2);
        assertThat(text)
                .startsWith("Tuần này con nghỉ học cả tuần")
                .contains("mong con sớm trở lại lớp", "Bố mẹ có thể")
                .doesNotContain("lúng túng", "kể chuyện", "cờ");
    }

    @Test
    @DisplayName("OBS-29: ăn hết mọi bữa thì gộp một câu; có bữa chưa trọn thì nêu từng bữa")
    void describesEveryMealSession() {
        assertThat(write(List.of(meal(MealSession.LUNCH, 5, 0, 0), meal(MealSession.AFTERNOON, 5, 0, 0))))
                .contains("Con ăn hết suất ở tất cả các bữa.");
        assertThat(write(List.of(meal(MealSession.LUNCH, 5, 0, 0), meal(MealSession.AFTERNOON, 4, 0, 1))))
                .contains("Về ăn uống: bữa trưa con ăn hết các ngày; bữa chiều con ăn hết 4/5 ngày, chưa ăn 1 ngày.");
        assertThat(write(List.of(meal(MealSession.MORNING, 0, 2, 0), meal(MealSession.LUNCH, 0, 0, 0))))
                .contains("Về ăn uống: bữa phụ sáng con ăn ít 2 ngày.")
                .doesNotContain("bữa trưa");
        assertThat(write(List.of(meal(MealSession.LUNCH, 0, 0, 0)))).doesNotContain("ăn");
    }

    private String write(List<WeeklyCommentDtos.MealWeek> meals) {
        return generator.write(new WeeklyCommentDraftGenerator.WeekFacts(
                5, 5, Map.of(), Map.of(), Map.of(), meals, List.of(), List.of(), 0, false));
    }

    private static WeeklyCommentDtos.MealWeek meal(MealSession session, int finished, int little, int none) {
        return new WeeklyCommentDtos.MealWeek(session, finished, little, none);
    }
}
