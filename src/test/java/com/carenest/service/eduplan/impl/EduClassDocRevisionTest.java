package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduClassDocRelease;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class EduClassDocRevisionTest {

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
        assertThat(EduClassDocServiceImpl.openRevision(history, released)).isNull();
        var open = mapper.readTree("""
                [{"action":"revise_future","actorId":1,"at":"2026-08-20T00:00:00Z"},
                 {"action":"revise_future","actorId":3,"at":"2026-09-02T00:00:00Z"},
                 {"action":"week_changed","actorId":4,"at":"2026-09-03T00:00:00Z"}]""");
        assertThat(EduClassDocServiceImpl.openRevision(open, released)
                        .path("actorId")
                        .asInt())
                .isEqualTo(3);
    }
}
