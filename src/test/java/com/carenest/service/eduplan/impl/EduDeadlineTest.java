package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.carenest.dto.organization.SchoolYearDetailResponse;
import com.carenest.exception.GlobalException;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.EduClassDocStatus;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Spec 003 — hạn kế hoạch giáo dục chủ đề / kế hoạch giáo dục ngày (data-model "Hạn", quickstart Q1, Q2b; SC-001/002). */
class EduDeadlineTest {
    private static final LocalDate HAN = LocalDate.of(2026, 11, 16);

    @Test
    void onlyDetailMayOmitExtensionReason() {
        for (ApiCode code : new ApiCode[] {ApiCode.RETURN_REASON_REQUIRED, ApiCode.REQUIRED_FIELD_MISSING}) {
            assertThatThrownBy(() -> EduDeadline.extensionReason("   ", false, code))
                    .isInstanceOf(GlobalException.class);
            assertThat(EduDeadline.extensionReason(null, true, code)).isEmpty();
            assertThat(EduDeadline.extensionReason("  ", true, code)).isEmpty();
            assertThat(EduDeadline.extensionReason("  Bổ sung  ", false, code)).isEqualTo("Bổ sung");
            assertThat(EduDeadline.extensionReason("  Bổ sung  ", true, code)).isEqualTo("Bổ sung");
        }
        assertThat(EduDeadline.extensionReasonText("")).isEmpty();
        assertThat(EduDeadline.extensionReasonText("Bổ sung")).isEqualTo(". Lý do: Bổ sung");
    }

    @Test
    void extensionMustBeInsideTheOpenDateInterval() {
        LocalDate end = HAN.plusDays(3);
        EduDeadline.requireExtensionDate(end.minusDays(1), HAN, end);
        assertThatThrownBy(() -> EduDeadline.requireExtensionDate(HAN, HAN, end))
                .isInstanceOf(GlobalException.class);
        assertThatThrownBy(() -> EduDeadline.requireExtensionDate(end, HAN, end))
                .isInstanceOf(GlobalException.class);
        assertThatThrownBy(() -> EduDeadline.requireExtensionDate(end.plusDays(1), HAN, end))
                .isInstanceOf(GlobalException.class);
        assertThatThrownBy(() -> EduDeadline.requireExtensionDate(end, HAN, null))
                .isInstanceOf(GlobalException.class);
    }

    private static String state(LocalDate today, boolean approved, LocalDate firstRelease, LocalDate extended) {
        return EduDeadline.of(HAN, extended, today, approved, firstRelease).state();
    }

    @Test
    void nearWindowIsSevenDays() {
        assertThat(state(HAN.minusDays(8), false, null, null)).isEqualTo(EduDeadline.NORMAL);
        assertThat(state(HAN.minusDays(7), false, null, null)).isEqualTo(EduDeadline.NEAR);
        assertThat(EduDeadline.of(HAN, null, HAN.minusDays(7), false, null).daysLeft())
                .isEqualTo(7);
        assertThat(state(HAN.minusDays(1), false, null, null)).isEqualTo(EduDeadline.NEAR);
        assertThat(state(HAN, false, null, null)).isEqualTo(EduDeadline.OVERDUE);
    }

    @Test
    void releasedStateFollowsCurrentStatus() {
        assertThat(state(HAN.plusDays(3), true, HAN.minusDays(2), null)).isEqualTo(EduDeadline.ON_TIME);
        // đang Chờ duyệt lúc tới hạn, duyệt sau hạn
        assertThat(state(HAN.plusDays(3), true, HAN.plusDays(1), null)).isEqualTo(EduDeadline.ISSUED);
        // đã ban hành rồi mở lại sửa phần tương lai sau hạn ⇒ quá hạn, cần mở hạn (analyze F1)
        assertThat(state(HAN.plusDays(3), false, HAN.minusDays(2), null)).isEqualTo(EduDeadline.OVERDUE);
    }

    @Test
    void revisionsCanBeExtendedWithoutReopeningTheIssuedVersion() {
        LocalDate firstRelease = HAN.minusDays(3);
        var revision = EduDeadline.of(HAN, null, HAN, false, firstRelease);
        assertThat(revision.canExtend(EduClassDocStatus.DRAFT, true)).isTrue();
        assertThat(revision.canExtend(EduClassDocStatus.DRAFT, false)).isFalse();
        assertThat(revision.canExtend(EduClassDocStatus.REVIEW, true)).isTrue();
        assertThat(revision.canExtend(EduClassDocStatus.REVIEW, false)).isTrue();
        assertThat(revision.canExtend(EduClassDocStatus.APPROVED, true)).isFalse();
        var extended = EduDeadline.of(HAN, HAN.plusDays(2), HAN, false, firstRelease);
        assertThat(extended.canExtend(EduClassDocStatus.DRAFT, true)).isFalse();
        var expired = EduDeadline.of(HAN, HAN.plusDays(2), HAN.plusDays(2), false, firstRelease);
        assertThat(expired.canExtend(EduClassDocStatus.DRAFT, true)).isTrue();
    }

    @Test
    void extensionMovesDeadline() {
        LocalDate moi = HAN.plusDays(5);
        assertThat(state(HAN.plusDays(1), false, null, moi)).isEqualTo(EduDeadline.NEAR);
        assertThat(state(moi, false, null, moi)).isEqualTo(EduDeadline.OVERDUE);
        assertThat(state(moi.plusDays(1), true, HAN.plusDays(2), moi)).isEqualTo(EduDeadline.ON_TIME);
    }

    @Test
    void classOpenedAfterDeadlineIsStillOverdue() {
        // EDU-109 (9): bỏ ngoại lệ lớp mở sau hạn
        assertThat(EduDeadline.of(HAN, null, HAN.plusDays(10), false, null).state())
                .isEqualTo(EduDeadline.OVERDUE);
        assertThat(EduDeadline.of(null, null, HAN, false, null).state()).isEqualTo(EduDeadline.NORMAL);
    }

    @Test
    void thirtyFiveWeekYearGivesSemesterOfThemeStart() {
        // Năm 35 tuần: HK1 18 tuần từ 07/09/2026, HK2 17 tuần sau 2 tuần nghỉ Tết
        LocalDate s1 = LocalDate.of(2026, 9, 7);
        LocalDate e1 = s1.plusWeeks(18).minusDays(3);
        LocalDate s2 = s1.plusWeeks(20);
        LocalDate e2 = s2.plusWeeks(17).minusDays(3);
        var year = new SchoolYearDetailResponse(
                1L, "2026-2027", s1, e2, s1, e1, s2, e2, null, 0, null, null, null, null, null, null);
        assertThat(EduSemesters.of(year, s1.plusWeeks(17))).contains(1);
        assertThat(EduSemesters.of(year, e1.plusDays(3))).contains(2); // bắt đầu trong kỳ nghỉ ⇒ kỳ sau
        assertThat(EduSemesters.of(year, s2.plusWeeks(16))).contains(2);
        assertThat(EduSemesters.start(year, 2)).isEqualTo(s2);
        assertThat(EduDeadline.of(EduSemesters.start(year, 2), null, s2.minusDays(7), false, null)
                        .state())
                .isEqualTo(EduDeadline.NEAR);
        var unconfigured = new SchoolYearDetailResponse(
                1L, "x", s1, e2, null, null, null, null, null, 0, null, null, null, null, null, null);
        assertThat(EduSemesters.of(unconfigured, s1)).isEmpty();
    }
}
