package com.carenest.entity.eduplan;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class EduPlanApprovalColumnsTest {

    @Test
    void approvalsAndCompletionRolesRoundTripThroughColumns() {
        EduYearPlan plan = new EduYearPlan();
        String approvals = "[{\"userId\":5,\"name\":\"HT\",\"roleKey\":\"PRINCIPAL\","
                + "\"at\":\"2026-08-18T03:00:00Z\",\"note\":\"Đồng ý\",\"round\":2}]";
        plan.publish(
                5L,
                null,
                null,
                approvals,
                1L,
                "{\"creators\":[\"VICE_PRINCIPAL\"],\"reviewers\":[\"PRINCIPAL\"]}",
                null,
                Instant.parse("2026-08-18T03:00:00Z"));

        assertThat(plan.getApprovals())
                .contains(
                        "\"userId\":5", "\"roleKey\":\"PRINCIPAL\"", "\"at\":\"2026-08-18T03:00:00Z\"", "\"round\":2");
        assertThat(plan.getCompletionPolicy())
                .isEqualTo("{\"creators\":[\"VICE_PRINCIPAL\"],\"reviewers\":[\"PRINCIPAL\"]}");
    }

    @Test
    void emptyApprovalsAndMissingPolicy() {
        EduYearPlan plan = new EduYearPlan();
        plan.publish(1L, null, null, "[]", 1L, null, null, Instant.now());
        assertThat(plan.getApprovals()).isEqualTo("[]");
        assertThat(plan.getCompletionPolicy()).isNull();
        plan.submit(1L, Instant.now());
        assertThat(plan.getApprovals()).isEqualTo("[]");
    }
}
