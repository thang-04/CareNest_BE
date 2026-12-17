package com.carenest.entity.eduplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.carenest.repository.eduplan.EduClassDocRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** FEAT-185 phương án A (V256): mỗi loại tài liệu lớp là một bảng (lớp con) riêng. */
class EduClassDocSplitTest {
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);

    @Test
    void createPicksTableOfKind() {
        assertThat(EduClassDoc.create("br", "branch", 1L, 2L, null, null, 9L)).isInstanceOf(EduBranchCalendar.class);
        assertThat(EduClassDoc.create("th", "theme", 1L, 2L, 3L, null, 9L)).isInstanceOf(EduThemePlan.class);
        assertThat(EduClassDoc.create("ds", "dossier", 1L, 2L, 3L, null, 9L)).isInstanceOf(EduDayDossier.class);
        EduClassDoc day = EduClassDoc.create("dy", "day", 1L, 2L, 3L, MONDAY, 9L);
        assertThat(day).isInstanceOf(EduDayPlan.class);
        assertThat(day.getKind()).isEqualTo("day");
        assertThat(day.getThemeId()).isEqualTo(3L);
        assertThat(day.getWeekStart()).isEqualTo(MONDAY);
        assertThat(day.getSemesterNo()).isNull();
        EduClassDoc semester = EduClassDoc.createSemester(1L, 2L, 2, 9L);
        assertThat(semester).isInstanceOf(EduSemesterPackage.class);
        assertThat(semester.getSemesterNo()).isEqualTo(2);
        assertThat(semester.getThemeId()).isNull();
        assertThatThrownBy(() -> EduClassDoc.create("x", "other", 1L, 2L, null, null, 9L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void releaseBelongsToSemesterPackageOrDayDossierOnly() {
        EduClassDoc semester = EduClassDoc.createSemester(1L, 2L, 1, 9L);
        ReflectionTestUtils.setField(semester, "id", 10L);
        EduClassDoc dossier = EduClassDoc.create("ds", "dossier", 1L, 2L, 3L, null, 9L);
        ReflectionTestUtils.setField(dossier, "id", 11L);

        var r1 = EduClassDocRelease.create(semester, 1L, "{}", 9L, Instant.EPOCH);
        var r2 = EduClassDocRelease.create(dossier, 1L, "{}", 9L, Instant.EPOCH);

        assertThat(r1.getSemesterPackageId()).isEqualTo(10L);
        assertThat(r1.getDayDossierId()).isNull();
        assertThat(r2.getDayDossierId()).isEqualTo(11L);
        assertThat(r2.getClassDocId()).isEqualTo(11L);
        EduClassDoc week = EduClassDoc.create("wk", "week", 1L, 2L, 3L, MONDAY, 9L);
        assertThatThrownBy(() -> EduClassDocRelease.create(week, 1L, "{}", 9L, Instant.EPOCH))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void kindFilterMapsToTables() {
        // D28: giáo án tuần, lịch nhánh chưa là entity ⇒ repository nạp riêng, không lọc theo type()
        assertThat(EduClassDocRepository.typesOf(List.of("week", "day", "branch")))
                .containsExactly(EduWeekPlan.class);
        // Loại lạ (vd. "-" khi không lọc) không khớp dòng nào
        assertThat(EduClassDocRepository.typesOf(List.of("-"))).containsExactly(EduNoClassDoc.class);
    }
}
