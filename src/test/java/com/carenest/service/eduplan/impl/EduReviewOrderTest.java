package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.carenest.entity.eduplan.EduPlanEvent;
import com.carenest.entity.eduplan.EduPlanHistoryJson;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;

class EduReviewOrderTest {
    private static final Instant DECEMBER = Instant.parse("2026-12-20T00:00:00Z");
    private static final Instant AUGUST = Instant.parse("2026-08-15T00:00:00Z");

    @Test
    void annualAndTeamReturnSurvivesClockRollbackAndUnlockUntilResubmitted() {
        var submit = event("SUBMIT", DECEMBER);
        var returned = event("RETURN", AUGUST);
        var unlock = event("EXTEND", DECEMBER);
        assertThat(EduYearPlanServiceImpl.lastReviewWasReturned(List.of())).isFalse();
        assertThat(EduYearPlanServiceImpl.lastReviewWasReturned(List.of(submit, returned, unlock)))
                .isTrue();
        var resubmit = event("SUBMIT", AUGUST);
        assertThat(EduYearPlanServiceImpl.lastReviewWasReturned(List.of(submit, returned, unlock, resubmit)))
                .isFalse();
    }

    @Test
    void themeAndDayUseRecordedOrderEvenWhenDatesGoBackwards() {
        var mapper = new ObjectMapper();
        var raw = mapper.createArrayNode();
        raw.addObject().put("a", "SUBMIT").put("o", DECEMBER.toString());
        raw.addObject().put("a", "RETURN").put("o", AUGUST.toString()).put("t", "Revise");
        raw.addObject().put("a", "EXTEND").put("o", DECEMBER.toString());
        var history = (ArrayNode) mapper.readTree(EduPlanHistoryJson.decode(raw.toString()));
        assertThat(EduClassDocServiceImpl.lastClassReviewWasReturned(history)).isTrue();
        history.addObject().put("action", "submit").put("at", AUGUST.toString());
        assertThat(EduClassDocServiceImpl.lastClassReviewWasReturned(history)).isFalse();
    }

    private static EduPlanEvent event(String action, Instant at) {
        return EduPlanEvent.of(1L, action, 2L, "Reviewer", null, null, at);
    }
}
