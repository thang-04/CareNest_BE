package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.carenest.dto.organization.SchoolYearDetailResponse;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduTheme;
import com.carenest.repository.eduplan.EduClassDocRepository;
import com.carenest.repository.eduplan.EduThemeRepository;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** EDU-98 (Tiền 09/12/2026): hồ sơ chủ đề tạo khi gói học kỳ ban hành; năm chưa cấu hình học kỳ không có gói cho KH chủ đề/tuần. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EduClassDocDossierOnReleaseTest {
    private static final Long CLASS_ID = 1L;
    private static final Long PLAN_ID = 20L;
    private static final Long HOMEROOM = 5L;
    private static final Long AUTHOR = 9L;
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 1);

    @Mock
    EduClassDocRepository classDocRepository;

    @Mock
    StaffAssignmentService staffAssignmentService;

    @Mock
    EduThemeRepository themeRepository;

    @InjectMocks
    EduClassDocServiceImpl service;

    @Test
    void releasingSemesterPackageCreatesDossierForEachThemePlanInIt() {
        homeroom(Map.of(CLASS_ID, HOMEROOM));

        service.createDossiersOfRelease(
                List.of(semester(), themePlan(31L), themePlan(32L), week(31L)), List.of(), TODAY);

        assertThat(saved()).extracting(EduClassDoc::getDocKey).containsExactlyInAnyOrder("ds_1_31", "ds_1_32");
        assertThat(saved())
                .allMatch(d -> EduClassDoc.DOSSIER.equals(d.getKind())
                        && HOMEROOM.equals(d.getCreatedBy())
                        && PLAN_ID.equals(d.getYearPlanId()));
    }

    @Test
    void dossierCreatorFallsBackToThemePlanLastAuthor() {
        homeroom(Map.of());

        service.createDossiersOfRelease(List.of(semester(), themePlan(31L)), List.of(), TODAY);

        assertThat(saved())
                .singleElement()
                .extracting(EduClassDoc::getCreatedBy)
                .isEqualTo(AUTHOR);
    }

    @Test
    void rereleaseCreatesOnlyMissingDossiers() {
        homeroom(Map.of(CLASS_ID, HOMEROOM));
        EduClassDoc existing =
                EduClassDoc.create("ds_1_31", EduClassDoc.DOSSIER, CLASS_ID, PLAN_ID, 31L, null, HOMEROOM);

        service.createDossiersOfRelease(List.of(semester(), themePlan(31L), themePlan(33L)), List.of(existing), TODAY);

        assertThat(saved()).extracting(EduClassDoc::getDocKey).containsExactly("ds_1_33");
    }

    @Test
    void packageWithoutThemePlansCreatesNothing() {
        service.createDossiersOfRelease(List.of(semester(), week(31L)), List.of(), TODAY);

        verify(classDocRepository, never()).saveAllAndFlush(anyList());
    }

    @Test
    void themeAndWeekPlansHaveNoContainerWhenYearHasNoSemesters() {
        themeStart(31L, LocalDate.of(2026, 10, 5));
        SchoolYearDetailResponse year = year(false);

        assertThat(service.containerKey(EduClassDoc.THEME, CLASS_ID, PLAN_ID, 31L, List.of(), year))
                .isNull();
        assertThat(service.containerKey(EduClassDoc.WEEK, CLASS_ID, PLAN_ID, 31L, List.of(), year))
                .isNull();
        assertThat(service.containerKey(EduClassDoc.DAY, CLASS_ID, PLAN_ID, 31L, List.of(), year))
                .isEqualTo("ds_1_31");
    }

    @Test
    void themeAndWeekPlansBelongToTheirSemesterPackage() {
        themeStart(31L, LocalDate.of(2026, 10, 5));
        themeStart(32L, LocalDate.of(2027, 2, 1));
        SchoolYearDetailResponse year = year(true);

        assertThat(service.containerKey(EduClassDoc.THEME, CLASS_ID, PLAN_ID, 31L, List.of(), year))
                .isEqualTo("sp_1_20_1");
        assertThat(service.containerKey(EduClassDoc.WEEK, CLASS_ID, PLAN_ID, 32L, List.of(), year))
                .isEqualTo("sp_1_20_2");
    }

    private void homeroom(Map<Long, Long> ids) {
        when(staffAssignmentService.findHomeroomTeacherIds(anyCollection(), any()))
                .thenReturn(ids);
    }

    private void themeStart(Long id, LocalDate start) {
        EduTheme theme = org.mockito.Mockito.mock(EduTheme.class);
        when(theme.getStartDate()).thenReturn(start);
        when(themeRepository.findById(id)).thenReturn(Optional.of(theme));
    }

    private List<EduClassDoc> saved() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<EduClassDoc>> captor = ArgumentCaptor.forClass(List.class);
        verify(classDocRepository).saveAllAndFlush(captor.capture());
        return captor.getValue();
    }

    private static EduClassDoc semester() {
        return EduClassDoc.createSemester(CLASS_ID, PLAN_ID, 1, HOMEROOM);
    }

    private static EduClassDoc themePlan(Long themeId) {
        return EduClassDoc.create("tp_1_" + themeId, EduClassDoc.THEME, CLASS_ID, PLAN_ID, themeId, null, AUTHOR);
    }

    private static EduClassDoc week(Long themeId) {
        return EduClassDoc.create(
                "wp_1_" + themeId, EduClassDoc.WEEK, CLASS_ID, PLAN_ID, themeId, LocalDate.of(2026, 10, 5), AUTHOR);
    }

    private static SchoolYearDetailResponse year(boolean semesters) {
        LocalDate s = LocalDate.of(2026, 9, 7);
        return new SchoolYearDetailResponse(
                17L,
                "2026-2027",
                s,
                LocalDate.of(2027, 5, 28),
                semesters ? s : null,
                semesters ? LocalDate.of(2027, 1, 15) : null,
                semesters ? LocalDate.of(2027, 1, 25) : null,
                semesters ? LocalDate.of(2027, 5, 28) : null,
                SchoolYearStatus.ACTIVE,
                0,
                null,
                null,
                null,
                null,
                null,
                null);
    }
}
