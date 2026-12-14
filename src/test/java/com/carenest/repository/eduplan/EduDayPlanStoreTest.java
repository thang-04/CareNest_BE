package com.carenest.repository.eduplan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.carenest.entity.eduplan.EduClassDoc;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

class EduDayPlanStoreTest {
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 14);
    private final EntityManager em = mock(EntityManager.class);
    private final EduDayPlanStore store = new EduDayPlanStore(em, mock(EduClassDocHistory.class));

    private Query query(String prefix) {
        Query q = mock(Query.class, RETURNS_SELF);
        when(em.createNativeQuery(startsWith(prefix))).thenReturn(q);
        return q;
    }

    private EduClassDoc editedWeek() {
        EduClassDoc doc = EduClassDoc.create("dd_test", EduClassDoc.DAY, 6L, 2L, 11L, MONDAY, 1L);
        doc.acceptStored(17L, 2L, null);
        doc.changeContent("""
                {"days":[{},{"act":"Vẽ"},{},{},{"act":"Hát"}]}
                """, 1L);
        return doc;
    }

    @Test
    @DisplayName("EDU-98: one bounded lookup preserves day IDs and attached resources on sparse weeks")
    void loadsWeekOnceAndMatchesDaysByDate() {
        when(query("update edu_plan_documents set lock_version").executeUpdate())
                .thenReturn(1);
        when(query("select w.id from edu_week_plans").getResultList()).thenReturn(List.of(8L));
        when(query("select id from edu_plan_documents").getResultList()).thenReturn(List.of(15L));
        Query days = query("select day_date, id from edu_day_plans");
        when(days.getResultList())
                .thenReturn(List.of(
                        new Object[] {MONDAY.plusDays(4), 21L},
                        new Object[] {Date.valueOf(MONDAY.plusDays(1)), 18L},
                        new Object[] {MONDAY.plusDays(2), 19L},
                        new Object[] {MONDAY.plusDays(3), 20L},
                        new Object[] {MONDAY, 17L}));
        when(query("select 1 from edu_resource_attachments").getResultList()).thenReturn(List.of(1), List.of());
        query("insert into edu_plan_documents");
        Query save = query("insert into edu_day_plans");
        Query delete = query("delete from edu_plan_documents");
        query("select id from edu_week_plans");

        EduClassDoc doc = editedWeek();
        store.store(doc);

        verify(em).createNativeQuery(contains("from edu_day_plans where day_dossier_id"));
        verify(days).setParameter("dossier", 15L);
        verify(days).setParameter("monday", MONDAY);
        verify(days).setParameter("friday", MONDAY.plusDays(4));
        verify(days).getResultList();
        verify(save, times(4)).executeUpdate();
        for (long id : List.of(17L, 18L, 19L, 21L)) verify(save).setParameter("id", id);
        verify(delete).setParameter("id", 20L);
        verify(delete).executeUpdate();
        assertEquals(3L, doc.getVersion());
    }

    @Test
    @DisplayName("EDU-98: stale version stops before reading or changing days")
    void staleVersionDoesNotLoadDays() {
        query("update edu_plan_documents set lock_version");
        EduClassDoc doc = editedWeek();
        assertThrows(ObjectOptimisticLockingFailureException.class, () -> store.store(doc));
        verify(em, never()).createNativeQuery(contains("edu_day_plans"));
    }
}
