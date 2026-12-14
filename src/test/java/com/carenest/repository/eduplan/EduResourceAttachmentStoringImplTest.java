package com.carenest.repository.eduplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.carenest.entity.eduplan.EduResourceAttachment;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class EduResourceAttachmentStoringImplTest {
    @Test
    void oneDayLookupPerActivityInBatch() {
        EntityManager em = mock(EntityManager.class);
        var store = new EduResourceAttachmentStoringImpl();
        ReflectionTestUtils.setField(store, "em", em);
        Query monday = mock(Query.class, RETURNS_SELF);
        Query day = mock(Query.class, RETURNS_SELF);
        when(em.createNativeQuery(contains("for update"))).thenReturn(monday);
        when(em.createNativeQuery(startsWith("select id from edu_day_plans"))).thenReturn(day);
        when(monday.getResultList())
                .thenReturn(Collections.singletonList(new Object[] {1L, LocalDate.of(2026, 9, 7), "week_0"}));
        when(day.getResultList()).thenReturn(List.of(12L), List.of(13L));
        var a = EduResourceAttachment.of(8L, "2026-09-08#hoc", "Học", 5L, 0, 7L, Instant.now());
        var b = EduResourceAttachment.of(8L, "2026-09-08#hoc", "Học", 6L, 1, 7L, Instant.now());
        var c = EduResourceAttachment.of(8L, "2026-09-09#hoc", "Học", 7L, 0, 7L, Instant.now());
        assertThat(store.saveAllAndFlush(List.of(a, b, c)))
                .extracting("dayRowId")
                .containsExactly(12L, 12L, 13L);
        verify(day, times(2)).getResultList();
        verify(em, times(3)).persist(any());
    }
}
