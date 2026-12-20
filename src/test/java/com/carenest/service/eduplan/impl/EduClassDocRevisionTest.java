package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduClassDocRelease;
import com.carenest.repository.eduplan.EduClassDocReleaseRepository;
import com.carenest.repository.eduplan.EduClassDocRepository;
import com.carenest.security.CurrentUser;
import com.carenest.utils.enums.EduClassDocStatus;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class EduClassDocRevisionTest {
    @Mock
    private EduClassDocReleaseRepository releaseRepository;

    @Mock
    private EduClassDocRepository classDocRepository;

    @InjectMocks
    private EduClassDocServiceImpl service;

    private final ObjectMapper mapper = new ObjectMapper();
    private final Instant released = Instant.parse("2026-09-01T00:00:00Z");

    @Test
    void revisionSummaryKeepsServerPermissionForBothRoots() {
        for (String kind : List.of(EduClassDoc.SEMESTER, EduClassDoc.DOSSIER)) {
            var root = mapper.createObjectNode().put("kind", kind).put("version", 7);
            assertThat(EduClassDocServiceImpl.summaryOf(root).has("canDiscardRevision"))
                    .isFalse();
            for (boolean allowed : List.of(true, false)) {
                root.put("canDiscardRevision", allowed);
                var summary = EduClassDocServiceImpl.summaryOf(root);
                assertThat(summary.get("canDiscardRevision")).isEqualTo(root.get("canDiscardRevision"));
                assertThat(summary.path("version").asInt()).isEqualTo(7);
            }
        }
    }

    @Test
    void dailyVersionsUseSemesterReleaseEffectiveAtPublication() {
        var semester = EduClassDoc.createSemester(6L, 66L, 1, 9L);
        var first = EduClassDocRelease.create(semester, 1L, "{}", 9L, released);
        var second = EduClassDocRelease.create(semester, 2L, "{}", 9L, released.plusSeconds(60));
        var day = mapper.createObjectNode();
        var history = day.putArray("releases");
        history.addObject().put("releasedAt", released.minusSeconds(1).toString());
        history.addObject().put("releasedAt", released.plusSeconds(30).toString());
        history.addObject().put("releasedAt", released.plusSeconds(60).toString());

        EduClassDocServiceImpl.putSemesterVersions(day, List.of());
        assertThat(day.path("semesterVersion").asLong()).isEqualTo(1L);
        assertThat(history.get(0).path("semesterVersion").asLong()).isEqualTo(1L);
        EduClassDocServiceImpl.putSemesterVersions(day, List.of(first, second));
        assertThat(day.path("semesterVersion").asLong()).isEqualTo(2L);
        assertThat(history.get(0).path("semesterVersion").asLong()).isEqualTo(1L);
        assertThat(history.get(1).path("semesterVersion").asLong()).isEqualTo(1L);
        assertThat(history.get(2).path("semesterVersion").asLong()).isEqualTo(2L);
    }

    @Test
    @DisplayName(
            "EDU-116: chỉ phiên bản điều chỉnh mở sau lần ban hành gần nhất mới còn đang dở; lấy người mở lần cuối")
    void openRevisionIsTheLatestAfterRelease() {
        var history = mapper.readTree("""
                [{"action":"revise_future","actorId":1,"at":"2026-08-20T00:00:00Z"},
                 {"action":"approve","actorId":2,"at":"2026-09-01T00:00:00Z"}]""");
        // Điều chỉnh đã ban hành xong thì không còn gì để xóa
        assertThat(EduClassDocServiceImpl.openRevision(history)).isNull();
        var open = mapper.readTree("""
                [{"action":"revise_future","actorId":1,"at":"2026-08-20T00:00:00Z"},
                 {"action":"revise_future","actorId":3,"at":"2026-09-02T00:00:00Z"},
                 {"action":"week_changed","actorId":4,"at":"2026-09-03T00:00:00Z"}]""");
        assertThat(EduClassDocServiceImpl.openRevision(open).path("actorId").asInt())
                .isEqualTo(3);
    }

    @Test
    void clockRollbackKeepsTheActualOpenerForBothRoots() {
        ReflectionTestUtils.setField(service, "objectMapper", mapper);
        var opener = new CurrentUser(3L, "", "", "", "", Set.of());
        var other = new CurrentUser(9L, "", "", "", "", Set.of());
        for (var root : List.of(
                EduClassDoc.createSemester(6L, 66L, 1, 9L),
                EduClassDoc.create("ds_6_10", EduClassDoc.DOSSIER, 6L, 66L, 10L, null, 9L))) {
            ReflectionTestUtils.setField(root, "id", 12L);
            root.changeHistory("""
                    [{"action":"approve","actorId":9,"at":"2026-09-01T00:00:00Z"},
                     {"action":"revise_future","actorId":3,"round":1,"at":"2026-08-20T00:00:00Z"}]""", 3L);
            when(releaseRepository.findAllByClassDocIdInOrderByReleasedAtAscIdAsc(List.of(12L)))
                    .thenReturn(List.of(), List.of(EduClassDocRelease.create(root, 1L, "{}", 9L, released)));
            assertThat(canDiscard(opener, root)).isFalse();
            assertThat(canDiscard(opener, root)).isTrue();
            assertThat(canDiscard(other, root)).isFalse();
            root.changeStatus(EduClassDocStatus.REVIEW, "[]", root.getHistory(), 3L);
            assertThat(canDiscard(opener, root)).isFalse();
            root.changeStatus(EduClassDocStatus.APPROVED, "[]", root.getHistory(), 9L);
            assertThat(canDiscard(opener, root)).isFalse();
        }
    }

    private boolean canDiscard(CurrentUser user, EduClassDoc root) {
        return Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(service, "canDiscardRevision", user, root));
    }

    @Test
    void intermediateApprovalInReturnedRoundKeepsRevisionAndOriginalRound() {
        var history = mapper.readTree("""
                [{"action":"approve"},{"action":"revise_future","actorId":3,"round":2},
                 {"action":"submit"},{"action":"approve"},{"action":"reject"},{"action":"extend"}]""");
        assertThat(EduClassDocServiceImpl.openRevision(history)).isEqualTo(history.get(1));
    }

    @Test
    void closedRevisionCannotBeRevivedByAnAutomaticDraft() {
        for (String end : List.of("approve", "principal_publish", "COMPLETED_BY_POLICY", "discard_revision")) {
            var history = mapper.createArrayNode();
            history.addObject().put("action", "revise_future").put("actorId", 3);
            history.addObject().put("action", end);
            history.addObject().put("action", "week_changed");
            history.addObject().put("action", "submit");
            history.addObject().put("action", "reject");
            assertThat(EduClassDocServiceImpl.openRevision(history)).isNull();
        }
    }

    @Test
    void discardRestoresLatestVersionAndMemberRoundEvenWhenClockMovesBack() {
        ReflectionTestUtils.setField(service, "objectMapper", mapper);
        var opener = new CurrentUser(3L, "", "", "", "", Set.of());
        var root = EduClassDoc.createSemester(6L, 66L, 1, 9L);
        var child = EduClassDoc.create("theme1", EduClassDoc.THEME, 6L, 66L, 10L, null, 9L);
        ReflectionTestUtils.setField(root, "id", 12L);
        ReflectionTestUtils.setField(child, "id", 13L);
        var docs = List.of(root, child);
        String history = """
                [{"action":"approve"},{"action":"revise_future","round":2,"actorId":3,"at":"2026-08-20T00:00:00Z"},
                 {"action":"submit","round":3},{"action":"approve","round":3},{"action":"reject","round":3}]""";
        for (var doc : docs) {
            doc.updateWorkflowState(EduClassDocStatus.DRAFT, 3, "[]", history, 1L, null, null, null, 3L);
        }
        String snapshot = """
                {"members":[{"docKey":"theme1","content":{"title":"V2"},"approvals":[{"round":2}]}]}""";
        var latest = EduClassDocRelease.create(root, 2L, snapshot, 9L, released);
        var first = EduClassDocRelease.create(root, 1L, "{}", 9L, released.plusSeconds(60));
        when(releaseRepository.findAllByClassDocIdInOrderByReleasedAtAscIdAsc(List.of(12L)))
                .thenReturn(List.of(latest, first));

        ReflectionTestUtils.invokeMethod(service, "discardRevision", opener, root, docs, released.minusSeconds(1));

        for (var doc : docs) {
            assertThat(doc.getStatus()).isEqualTo(EduClassDocStatus.APPROVED);
            assertThat(doc.getReviewRound()).isEqualTo(2);
            assertThat(EduClassDocServiceImpl.openRevision(mapper.readTree(doc.getHistory())))
                    .isNull();
        }
        assertThat(mapper.readTree(child.getContent()).path("title").asString()).isEqualTo("V2");
        assertThat(mapper.readTree(child.getApprovals()).get(0).path("round").asInt())
                .isEqualTo(2);
    }
}
