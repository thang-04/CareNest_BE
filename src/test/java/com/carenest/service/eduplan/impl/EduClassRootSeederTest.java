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
import com.carenest.entity.eduplan.EduClassBranch;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduPlan;
import com.carenest.entity.eduplan.EduPlanBranchTemplate;
import com.carenest.repository.eduplan.EduClassBranchRepository;
import com.carenest.repository.eduplan.EduClassDocRepository;
import com.carenest.repository.eduplan.EduPlanBranchTemplateRepository;
import com.carenest.repository.eduplan.EduPlanRepository;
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

/** EDU-98 (Tiền 09/12/2026): kế hoạch tổ ban hành ⇒ chỉ tạo sẵn gói học kỳ; hồ sơ chủ đề tạo khi gói học kỳ ban hành. */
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
    private EduClassBranchRepository classBranchRepository;

    @Mock
    private EduPlanBranchTemplateRepository templateRepository;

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
        when(schoolYearService.findSchoolYearDetail(YEAR)).thenReturn(Optional.of(year(true)));
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(clock.instant()).thenReturn(Instant.parse("2026-11-29T10:00:00Z"));
        when(staffAssignmentService.findHomeroomTeacherIds(anyCollection(), any()))
                .thenReturn(Map.of(1L, 5L, 2L, 6L));
    }

    @Test
    void publishedTeamPlanCreatesOnlySemesterPackagesForEveryClassOfTheAgeGroup() {
        when(classDocRepository.findAllByClassroomIdAndYearPlanId(any(), any())).thenReturn(List.of());

        EduPlan plan = plan(EduPlanLevel.TEAM, EduPlanStatus.APPROVED, 1);
        int created = seeder.seed(plan);

        assertThat(created).isEqualTo(4);
        // Người tạo là GV phụ trách chính của lớp (tính là tác giả), không phải tổ trưởng soạn kế hoạch tổ
        assertThat(saved()).allMatch(d -> d.getCreatedBy().equals(d.getClassroomId() == 1L ? 5L : 6L));
        assertThat(saved())
                .extracting(EduClassDoc::getDocKey)
                .containsExactlyInAnyOrder("sp_1_50_1", "sp_1_50_2", "sp_2_50_1", "sp_2_50_2");
    }

    @Test
    void existingPackagesAreKept() {
        EduClassDoc existing = EduClassDoc.createSemester(1L, PLAN, 1, 5L);
        when(classDocRepository.findAllByClassroomIdAndYearPlanId(1L, PLAN)).thenReturn(List.of(existing));
        when(classDocRepository.findAllByClassroomIdAndYearPlanId(2L, PLAN)).thenReturn(List.of());

        seeder.seed(plan(EduPlanLevel.TEAM, EduPlanStatus.APPROVED, 1));

        assertThat(saved())
                .extracting(EduClassDoc::getDocKey)
                .containsExactlyInAnyOrder("sp_1_50_2", "sp_2_50_1", "sp_2_50_2");
    }

    @Test
    void nothingIsCreatedWhenYearHasNoSemesterDates() {
        when(schoolYearService.findSchoolYearDetail(YEAR)).thenReturn(Optional.of(year(false)));
        when(classDocRepository.findAllByClassroomIdAndYearPlanId(any(), any())).thenReturn(List.of());

        assertThat(seeder.seed(plan(EduPlanLevel.TEAM, EduPlanStatus.APPROVED, 1)))
                .isZero();
        verify(classDocRepository, never()).saveAllAndFlush(anyList());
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

    @Test
    void copiesTeamBranchesOnlyForClassesThatHaveNothingYet() {
        EduClassDoc existing = EduClassDoc.createSemester(1L, PLAN, 1, 5L);
        when(classDocRepository.findAllByClassroomIdAndYearPlanId(1L, PLAN)).thenReturn(List.of(existing));
        when(classDocRepository.findAllByClassroomIdAndYearPlanId(2L, PLAN)).thenReturn(List.of());
        LocalDate monday = LocalDate.of(2026, 9, 7);
        EduPlanBranchTemplate template =
                EduPlanBranchTemplate.create(PLAN, 100L, null, 1L, "Gia đình", monday, monday.plusDays(4), 0);
        when(templateRepository.findAllByYearPlanIdOrderBySortOrderAsc(PLAN)).thenReturn(List.of(template));

        seeder.seed(plan(EduPlanLevel.TEAM, EduPlanStatus.APPROVED, 1));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<EduClassBranch>> captor = ArgumentCaptor.forClass(List.class);
        verify(classBranchRepository).saveAllAndFlush(captor.capture());
        assertThat(captor.getValue()).singleElement().satisfies(b -> {
            assertThat(b.getClassroomId()).isEqualTo(2L);
            assertThat(b.getName()).isEqualTo("Gia đình");
            assertThat(b.getUpdatedBy()).isEqualTo(6L);
        });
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
