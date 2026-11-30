package com.carenest.service.eduplan.impl;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.carenest.dto.organization.AgeGroupDetailResponse;
import com.carenest.repository.eduplan.EduCurriculumContentRepository;
import com.carenest.repository.eduplan.EduCurriculumExpectedResultRepository;
import com.carenest.repository.eduplan.EduCurriculumGoalRepository;
import com.carenest.repository.eduplan.EduCurriculumSubDomainRepository;
import com.carenest.repository.eduplan.EduDomainRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.organization.AgeGroupService;
import com.carenest.service.organization.SchoolStructureService;
import com.carenest.utils.enums.CareNestRole;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class EduCurriculumServiceImplTest {
    @Mock
    private AgeGroupService ageGroupService;

    @Mock
    private SchoolStructureService schoolStructureService;

    @Mock
    private EduCurriculumGoalRepository goalRepository;

    @Mock
    private EduCurriculumContentRepository contentRepository;

    @Mock
    private EduCurriculumExpectedResultRepository expectedResultRepository;

    @Mock
    private EduCurriculumSubDomainRepository subDomainRepository;

    @Mock
    private EduDomainRepository domainRepository;

    @InjectMocks
    private EduCurriculumServiceImpl service;

    @ParameterizedTest
    @CsvSource({"42, 24", "43, 25"})
    void bothListsFilterByTheSelectedYearsMonths(Long schoolYearId, short startMonth) {
        CurrentUser reader = new CurrentUser(1L, "teacher", "teacher", "Teacher", null, Set.of(CareNestRole.TEACHER));
        AgeGroupDetailResponse group = new AgeGroupDetailResponse(
                2L, "ag-2", "Nhà trẻ", "Nhà trẻ", (short) 3, (int) startMonth, 36, List.of(), 0, 25, "");
        when(ageGroupService.getYearAgeGroups(reader, schoolYearId)).thenReturn(List.of(group));

        service.getGoals(2L, schoolYearId, reader);
        service.getContents(2L, schoolYearId, reader);

        verify(goalRepository)
                .findAllByAgeFromMonthsAndAgeToMonthsOrderBySourceIdAscSortOrderAsc(startMonth, (short) 36);
        verify(contentRepository)
                .findAllByAgeFromMonthsAndAgeToMonthsOrderBySourceIdAscSortOrderAsc(startMonth, (short) 36);
        verifyNoInteractions(schoolStructureService);
    }
}
