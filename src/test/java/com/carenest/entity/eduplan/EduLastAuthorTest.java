package com.carenest.entity.eduplan;

import static org.assertj.core.api.Assertions.assertThat;

import com.carenest.utils.enums.EduClassDocStatus;
import com.carenest.utils.enums.EduPlanLevel;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** EDU-54/EDU-21 (Tiền 08/12/2026): người soạn cuối chỉ đổi khi lưu nội dung, không đổi khi duyệt/ban hành. */
class EduLastAuthorTest {

    private static final Instant NOW = Instant.parse("2026-12-08T03:00:00Z");

    @Test
    void classDocLastAuthorFollowsContentSaveOnly() {
        EduClassDoc doc = EduClassDoc.create("wp_1_2026-09-07", "week", 1L, 2L, 3L, LocalDate.of(2026, 9, 7), 10L);
        assertThat(doc.getLastAuthorId()).isEqualTo(10L);

        doc.changeContent("{}", 11L);
        doc.updateWorkflowState(EduClassDocStatus.APPROVED, 1, "[]", "[]", 1L, null, null, NOW, 99L);

        assertThat(doc.getLastAuthorId()).isEqualTo(11L);
        assertThat(doc.getUpdatedBy()).isEqualTo(99L);
        assertThat(doc.lastAuthorOrCreator()).isEqualTo(11L);
    }

    @Test
    void classDocWithoutLastAuthorFallsBackToCreator() {
        EduClassDoc doc = EduClassDoc.create("tp_1_3", "theme", 1L, 2L, 3L, null, 10L);
        doc.recordAuthor(null);

        assertThat(doc.lastAuthorOrCreator()).isEqualTo(10L);
    }

    @Test
    void planLastAuthorStaysAfterPublish() {
        EduPlan plan = EduPlan.createDraft(EduPlanLevel.TEAM, "KHT-1", 1L, 2L, "KH tổ", "", 10L, "Tổ trưởng", NOW);
        assertThat(plan.lastAuthorOrOwner()).isEqualTo(10L);

        plan.recordAuthor(12L);
        plan.publish(99L, "[]", 1L, null, null, NOW);

        assertThat(plan.getLastAuthorId()).isEqualTo(12L);
        assertThat(plan.getOwnerId()).isEqualTo(10L);
    }
}
