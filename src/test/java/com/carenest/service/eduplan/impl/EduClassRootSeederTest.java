package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.dto.organization.SchoolYearDetailResponse;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduPlan;
import com.carenest.entity.eduplan.EduTheme;
import com.carenest.repository.eduplan.EduClassDocRepository;
import com.carenest.repository.eduplan.EduPlanRepository;
import com.carenest.repository.eduplan.EduThemeRepository;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.enums.EduPlanLevel;
import com.carenest.utils.enums.EduPlanStatus;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** EDU-98 (Tiền 29/11/2026): kế hoạch tổ ban hành ⇒ tạo sẵn gói học kỳ và hồ sơ chủ đề cho lớp của nhóm tuổi. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EduClassRootSeederTest {
    private static final Long YEAR = 17L;
    private static final Long AGE = 10L;
    private static final Long PLAN = 50L;

    @Mock
    private EduClassDocRepository classDocRepository;

    @Mock
    private EduPlanRepository planRepository;

    @Mock
    private EduThemeRepository themeRepository;

    @Mock
    private ClassroomService classroomService;

    @Mock
    private SchoolYearService schoolYearService;

    @Mock
    private StaffAssignmentService staffAssignmentService;

    @Mock
    private Clock clock;

    @InjectMocks
    private EduClassRootSeeder seeder;

    @BeforeEach
    void setUp() {
        when(classroomService.findYearClassrooms(YEAR))
                .thenReturn(List.of(classroom(1L, AGE), classroom(2L, AGE), classroom(3L, 11L)));
        List<EduTheme> themes = List.of(theme(7L), theme(8L));
        when(themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(PLAN)).thenReturn(themes);
        when(schoolYearService.findSchoolYearDetail(YEAR)).thenReturn(Optional.of(year(true)));
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(clock.instant()).thenReturn(Instant.parse("2026-11-29T10:00:00Z"));
        when(staffAssignmentService.findHomeroomTeacherIds(anyCollection(), any()))
                .thenReturn(Map.of(1L, 5L, 2L, 6L));
    }

    @Test
    void publishedTeamPlanCreatesSemestersAndDossiersForEveryClassOfTheAgeGroup() {
        when(classDocRepository.findAllByClassroomIdAndYearPlanId(any(), any())).thenReturn(List.of());

        EduPlan plan = plan(EduPlanLevel.TEAM, EduPlanStatus.APPROVED, 1);
        int created = seeder.seed(plan);

        assertThat(created).isEqualTo(8);
        // Người tạo là GV phụ trách chính của lớp (tính là tác giả), không phải tổ trưởng soạn kế hoạch tổ
        assertThat(saved()).allMatch(d -> d.getCreatedBy().equals(d.getClassroomId() == 1L ? 5L : 6L));
        assertThat(saved())
                .extracting(EduClassDoc::getDocKey)
                .containsExactlyInAnyOrder(
                        "sp_1_50_1", "sp_1_50_2", "ds_1_7", "ds_1_8", "sp_2_50_1", "sp_2_50_2", "ds_2_7", "ds_2_8");
    }

    @Test
    void existingRootsAreKeptAndSemestersSkippedWhenYearHasNoSemesterDates() {
        when(schoolYearService.findSchoolYearDetail(YEAR)).thenReturn(Optional.of(year(false)));
        EduClassDoc existing = EduClassDoc.create("ds_1_7", EduClassDoc.DOSSIER, 1L, PLAN, 7L, null, 5L);
        when(classDocRepository.findAllByClassroomIdAndYearPlanId(1L, PLAN)).thenReturn(List.of(existing));
        when(classDocRepository.findAllByClassroomIdAndYearPlanId(2L, PLAN)).thenReturn(List.of());

        EduPlan plan = plan(EduPlanLevel.TEAM, EduPlanStatus.APPROVED, 1);
        seeder.seed(plan);

        assertThat(saved()).extracting(EduClassDoc::getDocKey).containsExactlyInAnyOrder("ds_1_8", "ds_2_7", "ds_2_8");
    }

    @Test
    void classWithoutHomeroomTeacherIsLeftForTheFirstSave() {
        when(staffAssignmentService.findHomeroomTeacherIds(anyCollection(), any()))
                .thenReturn(Map.of(2L, 6L));
        when(classDocRepository.findAllByClassroomIdAndYearPlanId(any(), any())).thenReturn(List.of());
        EduPlan plan = plan(EduPlanLevel.TEAM, EduPlanStatus.APPROVED, 1);

        seeder.seed(plan);

        assertThat(saved()).allMatch(d -> d.getClassroomId() == 2L);
    }

    @Test
    void schoolYearPlanOrUnpublishedTeamPlanCreatesNothing() {
        EduPlan annual = plan(EduPlanLevel.SCHOOL_YEAR, EduPlanStatus.APPROVED, 1);
        EduPlan pending = plan(EduPlanLevel.TEAM, EduPlanStatus.REVIEW, 1);
        assertThat(seeder.seed(annual)).isZero();
        assertThat(seeder.seed(pending)).isZero();
        verify(classDocRepository, never()).saveAllAndFlush(anyList());
    }

    @Test
    void backfillSeedsOnlyTheLatestPublishedTeamPlanOfOpenYears() {
        EduPlan old = plan(EduPlanLevel.TEAM, EduPlanStatus.APPROVED, 1);
        when(old.getId()).thenReturn(49L);
        EduPlan latest = plan(EduPlanLevel.TEAM, EduPlanStatus.APPROVED, 2);
        when(planRepository.findAll()).thenReturn(List.of(old, latest));
        when(classDocRepository.findAllByClassroomIdAndYearPlanId(any(), any())).thenReturn(List.of());

        seeder.backfill();

        assertThat(saved()).allMatch(d -> PLAN.equals(d.getYearPlanId()));
    }

    private List<EduClassDoc> saved() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<EduClassDoc>> captor = ArgumentCaptor.forClass(List.class);
        verify(classDocRepository).saveAllAndFlush(captor.capture());
        return captor.getValue();
    }

    private static EduPlan plan(EduPlanLevel level, EduPlanStatus status, int version) {
        EduPlan plan = mock(EduPlan.class);
        when(plan.getId()).thenReturn(PLAN);
        when(plan.getPlanLevel()).thenReturn(level);
        when(plan.getStatus()).thenReturn(status);
        when(plan.getSchoolYearId()).thenReturn(YEAR);
        when(plan.getAgeGroupId()).thenReturn(AGE);
        when(plan.getCreatedBy()).thenReturn(9L);
        when(plan.getVersionNo()).thenReturn(version);
        return plan;
    }

    private static EduTheme theme(Long id) {
        EduTheme theme = mock(EduTheme.class);
        when(theme.getId()).thenReturn(id);
        return theme;
    }

    private static ClassroomInfoResponse classroom(Long id, Long ageGroup) {
        return new ClassroomInfoResponse(id, "Lớp " + id, 1L, YEAR, null, null, null, ageGroup, List.of(), null, null);
    }

    private static SchoolYearDetailResponse year(boolean semesters) {
        LocalDate s = LocalDate.of(2026, 9, 7);
        return new SchoolYearDetailResponse(
                YEAR,
                "2026-2027",
                s,
                s.plusMonths(9),
                semesters ? s : null,
                semesters ? s.plusMonths(4) : null,
                semesters ? s.plusMonths(4).plusDays(7) : null,
                semesters ? s.plusMonths(9) : null,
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
