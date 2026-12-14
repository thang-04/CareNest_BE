package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.carenest.dto.eduplan.YearPlanChangesResponse;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduTheme;
import com.carenest.repository.eduplan.EduClassDocRepository;
import com.carenest.repository.eduplan.EduThemeRepository;
import com.carenest.service.eduplan.EduYearPlanService;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class EduClassDocVersionChecksTest {
    @Mock
    EduClassDocRepository docs;

    @Mock
    EduThemeRepository themes;

    @Mock
    EduYearPlanService plans;

    @Spy
    ObjectMapper mapper = new ObjectMapper();

    @InjectMocks
    EduClassDocServiceImpl service;

    @Test
    void compareOncePerPairButCheckEachMemberAndRefreshOnNextSubmission() {
        var source = EduClassDoc.create("old", "theme", 1L, 2L, 3L, null, 7L);
        var a = EduClassDoc.create("a", "theme", 1L, 4L, 3L, null, 7L);
        var b = EduClassDoc.create("b", "theme", 1L, 4L, 3L, null, 7L);
        a.linkSource(10L);
        b.linkSource(11L);
        a.changeContent("{\"rows\":{\"20\":{}}}", 7L);
        b.changeContent("{\"rows\":{\"21\":{}}}", 7L);
        when(docs.findById(10L)).thenReturn(Optional.of(source));
        when(docs.findById(11L)).thenReturn(Optional.of(source));
        var theme = mock(EduTheme.class);
        when(theme.getId()).thenReturn(3L);
        when(themes.findAllByYearPlanIdOrderBySortOrderAsc(4L)).thenReturn(List.of(theme));
        when(plans.compareVersions(2L, 4L))
                .thenReturn(new YearPlanChangesResponse(4L, 2, 2L, 1, List.of(), List.of(), List.of()));
        LocalDate today = LocalDate.of(2026, 9, 1);
        assertThat(service.unresolvedVersionFixes(List.of(a, b), today)).isEqualTo(2);
        verify(plans).compareVersions(2L, 4L);
        verify(themes).findAllByYearPlanIdOrderBySortOrderAsc(4L);
        assertThat(service.unresolvedVersionFixes(List.of(a), today)).isOne();
        verify(plans, times(2)).compareVersions(2L, 4L);
    }
}
