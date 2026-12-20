package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.carenest.dto.eduplan.EduAiRequest;
import com.carenest.dto.eduplan.EduAiResponse;
import com.carenest.dto.eduplan.EduConfigResponse;
import com.carenest.dto.eduplan.YearPlanDetailResponse;
import com.carenest.exception.GlobalException;
import com.carenest.integration.ai.AiClientException;
import com.carenest.integration.ai.AiGateway;
import com.carenest.integration.ai.AiRawResult;
import com.carenest.integration.ai.AiRequest;
import com.carenest.security.CurrentUser;
import com.carenest.service.eduplan.EduClassDocService;
import com.carenest.service.eduplan.EduConfigService;
import com.carenest.service.eduplan.EduYearPlanService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.AiErrorReason;
import com.carenest.utils.enums.AiTask;
import com.carenest.utils.enums.EduPlanLevel;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

/** EDU-95/96: server lọc output AI (chỉ MT, loại giờ, tuần, ô có trong yêu cầu); AI tắt/lỗi ⇒ 8001/8002. */
class EduAiServiceImplTest {
    private final AiGateway ai = mock(AiGateway.class);
    private final EduConfigService config = mock(EduConfigService.class);
    private final EduClassDocService docs = mock(EduClassDocService.class);
    private final EduYearPlanService plans = mock(EduYearPlanService.class);
    private final com.carenest.service.eduplan.EduCurriculumService curriculum =
            mock(com.carenest.service.eduplan.EduCurriculumService.class);
    private final com.carenest.service.eduplan.impl.rag.EduRagRetriever rag =
            mock(com.carenest.service.eduplan.impl.rag.EduRagRetriever.class);
    private final com.carenest.service.eduplan.EduPreviousYearContentService previous =
            mock(com.carenest.service.eduplan.EduPreviousYearContentService.class);
    private final com.carenest.integration.ai.EmbeddingClient embedding =
            mock(com.carenest.integration.ai.EmbeddingClient.class);
    private final CurrentUser user = mock(CurrentUser.class);
    private final com.carenest.service.organization.ClassChildNameLookup childNames =
            mock(com.carenest.service.organization.ClassChildNameLookup.class);
    private EduAiServiceImpl service;

    @BeforeEach
    void setUp() {
        ObjectMapper mapper = new ObjectMapper();
        var matcher = new com.carenest.service.eduplan.impl.match.EduGoalContentMatcher(
                curriculum,
                previous,
                rag,
                new com.carenest.service.eduplan.impl.match.EduCandidateRanker(embedding),
                mapper);
        service = new EduAiServiceImpl(ai, mapper, config, docs, plans, rag, matcher, childNames);
        when(ai.isAvailable(any())).thenReturn(true);
        when(user.userId()).thenReturn(7L);
    }

    @Test
    void lessonEditMasksInputsAndReturnsOnlyReplacement() {
        when(childNames.childNames(any(), any())).thenReturn(List.of("Nguyễn Gia An"));
        aiReturns("{\"replacement\":\"Cùng quan sát\",\"prep\":\"Không lấy\"}");
        var input = new EduAiRequest.LessonEdit(
                3L, "teacher", "Góc xây dựng của Gia An", "Cô hướng dẫn Gia An", 3, 12, "Mời Gia An tham gia");
        assertThat(service.suggestLessonEdit(user, input).replacement()).isEqualTo("Cùng quan sát");
        verify(docs).requireThemeAuthor(user, 3L);
        var sent = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(sent.capture());
        assertThat(sent.getValue().userPrompt())
                .contains("Góc xây dựng", "Mời trẻ tham gia", "soạn mới): hướng dẫn")
                .doesNotContain("Gia An");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void lessonEditAcceptsOptionalRequest(String request) {
        var input = new EduAiRequest.LessonEdit(3L, "prep", "Góc xây dựng", "Gỗ", 0, 2, request);
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(input)).isEmpty();
        }
        aiReturns("{\"replacement\":\"Khối gỗ\"}");
        assertThat(service.suggestLessonEdit(user, input).replacement()).isEqualTo("Khối gỗ");
        var sent = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(sent.capture());
        assertThat(sent.getValue().userPrompt())
                .contains("Góc xây dựng", "giữ nguyên ý")
                .doesNotContain("null");
    }

    @Test
    void lessonEditDraftsBlankCellWithoutRequest() {
        var input = new EduAiRequest.LessonEdit(3L, "prep", "Góc xây dựng", "", 0, 0, null);
        aiReturns("{\"replacement\":\"Khối gỗ\"}");
        service.suggestLessonEdit(user, input);
        var sent = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(sent.capture());
        assertThat(sent.getValue().userPrompt()).contains("Soạn nội dung mới", "Góc xây dựng");
    }

    @Test
    void lessonEditRejectsInvalidRangeBeforeAi() {
        var input = new EduAiRequest.LessonEdit(3L, "teacher", "Học", "Cô", 0, 3, "Viết lại");
        assertThatThrownBy(() -> service.suggestLessonEdit(user, input))
                .extracting("apiCode")
                .isEqualTo(ApiCode.BAD_REQUEST);
        verify(ai, never()).complete(any());
    }

    @Test
    void lessonEditRequiresAuthor() {
        org.mockito.Mockito.doThrow(com.carenest.exception.GlobalException.of(ApiCode.YEAR_PLAN_EDIT_FORBIDDEN))
                .when(docs)
                .requireThemeAuthor(user, 3L);
        var input = new EduAiRequest.LessonEdit(3L, "prep", "Góc", "", 0, 0, "Thêm đồ dùng");
        assertThatThrownBy(() -> service.suggestLessonEdit(user, input))
                .extracting("apiCode")
                .isEqualTo(ApiCode.YEAR_PLAN_EDIT_FORBIDDEN);
        verify(ai, never()).complete(any());
    }

    private void aiReturns(String json) {
        when(ai.complete(any())).thenReturn(new AiRawResult(json, "test", "test", "edu/test", null, null, 0));
    }

    private static com.carenest.service.eduplan.impl.rag.EduRagRetriever.Hit hit(
            String id, String content, String url) {
        var meta = new ObjectMapper().createObjectNode();
        if (url != null) meta.put("url", url);
        return new com.carenest.service.eduplan.impl.rag.EduRagRetriever.Hit(id, "lesson", "WEB", content, 0.8, meta);
    }

    @Test
    void activitiesUseRagReferencesAndDropInventedFrom() {
        // EDU-113 (RAG bước b): tham khảo vào prompt; "from" lạ ⇒ bỏ gợi ý; from đúng ⇒ trả ref có tiêu đề + link
        EduConfigResponse cfg = mock(EduConfigResponse.class);
        when(cfg.weekRows())
                .thenReturn(List.of(new EduConfigResponse.WeekRow("hoc", "Hoạt động học", false, false, null)));
        when(config.getEduConfig()).thenReturn(cfg);
        when(rag.retrieve(
                        any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyDouble()))
                .thenReturn(List.of(hit("WEB-1", "Đề tài: Bật xa\nI. Mục đích", "https://x/1")));
        when(ai.complete(any())).thenAnswer(inv -> {
            AiRequest req = inv.getArgument(0);
            assertThat(req.userPrompt()).contains("[WEB-1] Đề tài: Bật xa");
            return new AiRawResult(
                    "{\"items\":[{\"goalId\":\"1\",\"slot\":\"hoc\",\"name\":\"Bật xa\",\"lines\":[0],\"from\":\"WEB-1\"},"
                            + "{\"goalId\":\"2\",\"slot\":\"hoc\",\"name\":\"Bịa\",\"lines\":[0],\"from\":\"WEB-9\"}]}",
                    "t",
                    "t",
                    "t",
                    null,
                    null,
                    0);
        });
        var out = service.suggestActivities(
                user,
                new EduAiRequest.Activities(
                        "Gia đình",
                        List.of(
                                new EduAiRequest.Goal("1", 1, "MT1", List.of("Bật xa", "Chạy")),
                                new EduAiRequest.Goal("2", 2, "MT2", List.of("Đọc thơ")))));
        assertThat(out).hasSize(1);
        assertThat(out.getFirst().ref().id()).isEqualTo("WEB-1");
        assertThat(out.getFirst().ref().title()).isEqualTo("Đề tài: Bật xa");
        assertThat(out.getFirst().ref().url()).isEqualTo("https://x/1");
    }

    @Test
    void lessonStepsStillWorkWhenRagFails() {
        // AI-03: RAG lỗi ⇒ không có tham khảo, AI vẫn soạn
        when(rag.retrieve(
                        any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyDouble()))
                .thenThrow(new IllegalStateException("down"));
        aiReturns("{\"a\":{\"teacher\":\"Cô hỏi\",\"child\":\"Trẻ đáp\"},\"b\":{},\"c\":{}}");
        var out =
                service.suggestLessonSteps(user, new EduAiRequest.LessonSteps("Thể dục", List.of("Bật xa"), List.of()));
        assertThat(out.a().teacher()).isEqualTo("Cô hỏi");
        assertThat(out.refs()).isEmpty();
    }

    @Test
    void lessonStepsFollowRequestedStepsOfActivity() {
        // Tiền 25/11/2026: gợi ý theo từng hoạt động; có tên bước ⇒ prompt liệt kê bước, trả rows đúng thứ tự
        when(ai.complete(any())).thenAnswer(inv -> {
            AiRequest req = inv.getArgument(0);
            assertThat(req.userPrompt()).contains("Hoạt động ngoài trời").contains("2) Trò chơi vận động");
            return new AiRawResult(
                    "{\"rows\":[{\"teacher\":\"Cô dẫn trẻ ra sân\",\"child\":\"Trẻ quan sát\"},"
                            + "{\"teacher\":\"Cô giới thiệu trò chơi\",\"child\":\"Trẻ chơi\"}]}",
                    "t",
                    "t",
                    "t",
                    null,
                    null,
                    0);
        });
        var out = service.suggestLessonSteps(
                user,
                new EduAiRequest.LessonSteps(
                        "",
                        List.of("Quan sát cây"),
                        List.of(),
                        "Hoạt động ngoài trời",
                        List.of("Hoạt động có mục đích", "Trò chơi vận động")));
        assertThat(out.rows())
                .extracting(EduAiResponse.Step::teacher)
                .containsExactly("Cô dẫn trẻ ra sân", "Cô giới thiệu trò chơi");
    }

    @Test
    @DisplayName("EDU-114: bỏ MT/loại giờ/dòng lạ, mỗi dòng chỉ một hoạt động, được gộp dòng; MT trống bỏ qua")
    void activitiesFollowContentLines() {
        EduConfigResponse cfg = mock(EduConfigResponse.class);
        when(cfg.weekRows())
                .thenReturn(List.of(new EduConfigResponse.WeekRow("hoc", "Hoạt động học", false, false, null)));
        when(config.getEduConfig()).thenReturn(cfg);
        aiReturns("""
                {"items":[{"goalId":"1","slot":"hoc","name":"Gộp","lines":[0,1,7]},
                {"goalId":"1","slot":"hoc","name":"Trùng dòng","lines":[1]},
                {"goalId":"1","slot":"hoc","name":"Không dòng"},
                {"goalId":"99","slot":"hoc","name":"MT lạ","lines":[0]},
                {"goalId":"3","slot":"hoc","name":"MT trống","lines":[0]},
                {"goalId":"2","slot":"bay","name":"Loại giờ lạ","lines":[0]}]}""");
        var out = service.suggestActivities(
                user,
                new EduAiRequest.Activities(
                        "Trường mầm non",
                        List.of(
                                new EduAiRequest.Goal("1", 1, "MT1", List.of("Hát", "Vỗ tay")),
                                new EduAiRequest.Goal("2", 2, "MT2", List.of("Đọc thơ")),
                                new EduAiRequest.Goal("3", 3, "MT3", List.of()))));
        assertThat(out).extracting(EduAiResponse.Activity::name).containsExactly("Gộp");
        assertThat(out.getFirst().lines()).containsExactly(0, 1);
        org.mockito.ArgumentCaptor<AiRequest> request = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(request.capture());
        assertThat(request.getValue().userPrompt()).contains("[1] Vỗ tay").doesNotContain("MT3");
        // Một lượt tìm tham khảo cho mỗi dòng nội dung
        verify(rag, org.mockito.Mockito.times(3))
                .retrieve(
                        any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyDouble());
    }

    @Test
    @DisplayName("EDU-114 bấm lại: gửi tên hoạt động đã có vào prompt, bỏ gợi ý trùng tên")
    void activitiesSkipExistingNames() {
        EduConfigResponse cfg = mock(EduConfigResponse.class);
        when(cfg.weekRows())
                .thenReturn(List.of(new EduConfigResponse.WeekRow("hoc", "Hoạt động học", false, false, null)));
        when(config.getEduConfig()).thenReturn(cfg);
        aiReturns("""
                {"items":[{"goalId":"1","slot":"hoc","name":"  thể dục SÁNG:  tập theo hiệu lệnh ","lines":[0]},
                {"goalId":"1","slot":"hoc","name":"Trò chơi kéo co","lines":[0]}]}""");
        var out = service.suggestActivities(
                user,
                new EduAiRequest.Activities(
                        "Trường mầm non",
                        List.of(new EduAiRequest.Goal(
                                "1",
                                1,
                                "MT1",
                                List.of("Tập thể dục"),
                                List.of("Thể dục sáng: Tập theo hiệu lệnh", " ")))));
        assertThat(out).extracting(EduAiResponse.Activity::name).containsExactly("Trò chơi kéo co");
        org.mockito.ArgumentCaptor<AiRequest> request = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(request.capture());
        assertThat(request.getValue().userPrompt()).contains("Đã có: Thể dục sáng: Tập theo hiệu lệnh\n");
    }

    @Test
    @DisplayName("EDU-114: yêu cầu cho AI vào prompt, che tên trẻ, kiểm người soạn; thiếu lớp thì từ chối")
    void suggestActivitiesFollowsTeacherRequest() {
        EduConfigResponse cfg = mock(EduConfigResponse.class);
        when(cfg.weekRows())
                .thenReturn(List.of(new EduConfigResponse.WeekRow("hoc", "Hoạt động học", false, false, null)));
        when(config.getEduConfig()).thenReturn(cfg);
        when(childNames.childNames(any(), any())).thenReturn(List.of("Nguyễn Gia An"));
        aiReturns("{\"items\":[{\"goalId\":\"1\",\"slot\":\"hoc\",\"name\":\"Chơi với khối gỗ\",\"lines\":[0]}]}");
        var goals = List.of(new EduAiRequest.Goal("1", 1, "MT1", List.of("Xếp hình")));
        var out = service.suggestActivities(
                user, new EduAiRequest.Activities("Gia đình", goals, 3L, "Gia An thích khối gỗ"));
        assertThat(out).extracting(EduAiResponse.Activity::name).containsExactly("Chơi với khối gỗ");
        verify(docs).requireThemeAuthor(user, 3L);
        org.mockito.ArgumentCaptor<AiRequest> request = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(request.capture());
        assertThat(request.getValue().userPrompt())
                .contains("Yêu cầu của giáo viên", "trẻ thích khối gỗ")
                .doesNotContain("Gia An");
        assertThatThrownBy(() -> service.suggestActivities(
                        user, new EduAiRequest.Activities("Gia đình", goals, null, "viết ngắn")))
                .extracting("apiCode")
                .isEqualTo(ApiCode.BAD_REQUEST);
    }

    private EduAiResponse.LessonSteps dayResponse(String json) {
        aiReturns(json);
        var day = new EduAiRequest.DayContext("4 tuổi", "", "", "normal", "", "", "", "", false);
        return service.suggestLessonSteps(
                user,
                new EduAiRequest.LessonSteps(
                        "", List.of("Vẽ lá"), List.of(), "Hoạt động học", List.of("Một", "Hai", "Ba"), 3L, "", day));
    }

    @Test
    void dayDraftPreservesLegacyThreeStepsInOrder() {
        var result = dayResponse("""
                {"a":{"teacher":"Hỏi"},"b":{"teacher":["Vẽ lá"],"child":"Vẽ"},"c":{"teacher":"Nhận xét"}}
                """);
        assertThat(result.rows()).extracting(EduAiResponse.Step::teacher).containsExactly("Hỏi", "- Vẽ lá", "Nhận xét");
        assertThat(result.rows().get(1).child()).isEqualTo("Vẽ");
    }

    @Test
    void dayDraftEmptyAnswerAllowsActivityRetryWithoutDuplicateGatewayCall() {
        var result = dayResponse("   ");
        assertThat(result.rows()).hasSize(3).allSatisfy(row -> {
            assertThat(row.teacher()).isBlank();
            assertThat(row.child()).isBlank();
        });
        verify(ai).complete(any());
    }

    @Test
    void dayDraftUsesClassContextWithoutSendingChildNamesOrClassNotesToRetrieval() {
        when(childNames.childNames(any(), any())).thenReturn(List.of("Nguyễn Gia An"));
        aiReturns("""
                {"aims":["Quan sát lá"],"prep":"Giỏ lá",
                "mediaHints":{"videoQuery":"Bé phân loại lá","imageQuery":"Tranh lá xanh và lá vàng",
                "imagePrompt":"Vẽ Gia An nhặt lá trong sân trường."},"rows":[
                {"title":"Khám phá","teacher":"Đưa lá","child":"So sánh"},{"title":"Dòng ngoài yêu cầu"}]}
                """);
        var day = new EduAiRequest.DayContext(
                "4–5 tuổi",
                "Thực vật",
                "Cây xanh",
                "detailed",
                "Gia An cần thêm thời gian",
                "So sánh màu sắc",
                "Gieo hạt",
                "Nguyễn Gia An quan sát",
                false);
        var result = service.suggestLessonSteps(
                user,
                new EduAiRequest.LessonSteps(
                        "",
                        List.of("Gia An nhặt lá"),
                        List.of("Nhận biết lá"),
                        "Hoạt động ngoài trời",
                        List.of("Khám phá"),
                        3L,
                        "Làm theo nhóm",
                        day));
        verify(docs).requireThemeAuthor(user, 3L);
        var prompt = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(prompt.capture());
        assertThat(prompt.getValue().userPrompt())
                .contains("mediaHints", "videoQuery", "imageQuery", "imagePrompt")
                .contains("đề xuất sửa nội dung hiện có", "Giữ nguyên câu chữ")
                .contains("4–5 tuổi", "Cây xanh", "Chi tiết", "Gieo hạt", "cần thêm thời gian", "Làm theo nhóm")
                .doesNotContain("Gia An");
        var query = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(rag)
                .retrieve(
                        query.capture(),
                        any(),
                        org.mockito.ArgumentMatchers.anyInt(),
                        org.mockito.ArgumentMatchers.anyDouble());
        assertThat(query.getValue())
                .contains("nhặt lá")
                .doesNotContain("Gia An", "cần thêm thời gian", "Làm theo nhóm");
        assertThat(result.aims()).isEqualTo("- Quan sát lá");
        assertThat(result.prep()).isEqualTo("Giỏ lá");
        assertThat(result.mediaHints())
                .isEqualTo(new EduAiResponse.MediaHints(
                        "Bé phân loại lá", "Tranh lá xanh và lá vàng", "Vẽ trẻ nhặt lá trong sân trường."));
        assertThat(result.rows()).containsExactly(new EduAiResponse.Step("Đưa lá", "So sánh", "Khám phá"));
    }

    @Test
    void dayDraftIgnoresMissingHintsAndLinks() {
        var mapper = new ObjectMapper();
        assertThat(EduAiServiceImpl.mediaHints(mapper.createObjectNode().path("mediaHints"), List.of()))
                .isNull();
        var hints = mapper.createObjectNode();
        hints.put("videoQuery", "https://example.com");
        hints.put("imageQuery", 23);
        hints.put("imagePrompt", "...");
        assertThat(EduAiServiceImpl.mediaHints(hints, List.of())).isNull();
        hints.put("imageQuery", "  Lá mùa thu  ");
        assertThat(EduAiServiceImpl.mediaHints(hints, List.of()))
                .isEqualTo(new EduAiResponse.MediaHints("", "Lá mùa thu", ""));
    }

    @Test
    void dayDraftRequiresClassEvenWithNoFreeText() {
        var day = new EduAiRequest.DayContext(null, null, null, "normal", null, null, null, null, true);
        assertThatThrownBy(() -> service.suggestLessonSteps(
                        user,
                        new EduAiRequest.LessonSteps(
                                "", List.of(), List.of(), "Hoạt động học", List.of("Bước 1"), null, null, day)))
                .isInstanceOf(GlobalException.class);
        verify(ai, never()).complete(any());
    }

    @Test
    void lessonStepsFollowTeacherRequest() {
        when(childNames.childNames(any(), any())).thenReturn(List.of("Nguyễn Gia An"));
        aiReturns("{\"rows\":[{\"teacher\":\"Cô đọc thơ\",\"child\":\"Trẻ nghe\"}]}");
        service.suggestLessonSteps(
                user,
                new EduAiRequest.LessonSteps(
                        "Văn học",
                        List.of("Thơ"),
                        List.of(),
                        "Hoạt động học",
                        List.of("Bước 1"),
                        3L,
                        "Gia An cần ngắn"));
        verify(docs).requireThemeAuthor(user, 3L);
        org.mockito.ArgumentCaptor<AiRequest> request = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(request.capture());
        assertThat(request.getValue().userPrompt())
                .contains("Yêu cầu của giáo viên", "cần ngắn")
                .doesNotContain("Gia An");
        assertThatThrownBy(() -> service.suggestLessonSteps(
                        user,
                        new EduAiRequest.LessonSteps("Văn học", List.of(), List.of(), null, null, null, "viết ngắn")))
                .extracting("apiCode")
                .isEqualTo(ApiCode.BAD_REQUEST);
    }

    @Test
    void aiOffOrBrokenJsonGivesServiceUnavailable() {
        when(ai.isAvailable(any())).thenReturn(false);
        assertThatThrownBy(() -> service.ask("t", "p"))
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(ApiCode.AI_SERVICE_UNAVAILABLE);
        when(ai.isAvailable(any())).thenReturn(true);
        aiReturns("không phải JSON");
        assertThatThrownBy(() -> service.ask("t", "p")).extracting("apiCode").isEqualTo(ApiCode.AI_SERVICE_UNAVAILABLE);
        when(ai.complete(any())).thenThrow(new AiClientException(AiErrorReason.TIMEOUT, "slow", null));
        assertThatThrownBy(() -> service.ask("t", "p")).extracting("apiCode").isEqualTo(ApiCode.AI_TIMEOUT);
    }

    // EDU-103: kế hoạch tổ dựng tay — 2 lĩnh vực (nội dung 11, 12 | 21), 2 chủ đề (lễ hội, tên nhánh)
    private YearPlanDetailResponse teamPlan(boolean canAssign) {
        YearPlanDetailResponse plan = mock(YearPlanDetailResponse.class);
        when(plan.planLevel()).thenReturn(EduPlanLevel.TEAM);
        when(plan.canAssignContents()).thenReturn(canAssign);
        when(plan.themes())
                .thenReturn(List.of(
                        new YearPlanDetailResponse.Theme(
                                1L, "Trường mầm non", "TMN", null, null, "Tết Trung thu", null),
                        new YearPlanDetailResponse.Theme(2L, "Gia đình", "GĐ", null, null, null, null)));
        when(plan.branchTemplates())
                .thenReturn(
                        List.of(new YearPlanDetailResponse.BranchTemplate(5L, 2L, 5L, null, "Nhà của bé", null, null)));
        when(plan.domains())
                .thenReturn(List.of(
                        domain(
                                100L,
                                "Phát triển thể chất",
                                new YearPlanDetailResponse.Content(11L, "Đi theo đường hẹp", List.of()),
                                new YearPlanDetailResponse.Content(12L, "Bé làm đèn ông sao", List.of()),
                                new YearPlanDetailResponse.Content(13L, "  ", List.of())),
                        domain(
                                200L,
                                "Phát triển ngôn ngữ",
                                new YearPlanDetailResponse.Content(21L, "Thơ: Bé và mẹ", List.of()))));
        when(plans.getYearPlan(user, 9L)).thenReturn(plan);
        return plan;
    }

    private static YearPlanDetailResponse.Domain domain(
            Long id, String name, YearPlanDetailResponse.Content... contents) {
        return new YearPlanDetailResponse.Domain(
                id,
                name,
                name,
                List.of(new YearPlanDetailResponse.Row(
                        id + 1, "goal", "MT", (short) 1, List.of(contents), null, null, null, null, null, null, null)));
    }

    private void aiReturnsByDomain(String physical, String language) {
        when(ai.complete(any())).thenAnswer(inv -> {
            AiRequest req = inv.getArgument(0);
            assertThat(req.task()).isEqualTo(AiTask.EDU_MATCH);
            String body = req.userPrompt().contains("Phát triển thể chất") ? physical : language;
            if (body == null) throw new AiClientException(AiErrorReason.TIMEOUT, "slow", null);
            return new AiRawResult(body, "test", "test", "edu/test", 10, 5, 0);
        });
    }

    private YearPlanDetailResponse annual(boolean allowed) {
        var p = mock(YearPlanDetailResponse.class);
        when(p.planLevel()).thenReturn(EduPlanLevel.SCHOOL_YEAR);
        when(p.canEditCurriculum()).thenReturn(allowed);
        when(p.ageGroupId()).thenReturn(5L);
        var empty = new YearPlanDetailResponse.Row(
                10L,
                "goal",
                "Trẻ hát đúng giai điệu",
                (short) 1,
                List.of(new YearPlanDetailResponse.Content(1L, " ", List.of())),
                null,
                null,
                null,
                null,
                null,
                null,
                null);
        var custom = new YearPlanDetailResponse.Row(
                11L, "goal", "Trẻ đọc thơ rõ lời", (short) 2, List.of(), null, null, null, null, null, null, null);
        var full = new YearPlanDetailResponse.Row(
                12L,
                "goal",
                "Trẻ hát",
                (short) 3,
                List.of(new YearPlanDetailResponse.Content(2L, "Đã có", List.of())),
                null,
                null,
                null,
                null,
                null,
                null,
                null);
        when(p.domains())
                .thenReturn(
                        List.of(new YearPlanDetailResponse.Domain(100L, "Âm nhạc", "", List.of(empty, custom, full))));
        when(plans.getYearPlan(user, 9L)).thenReturn(p);
        when(curriculum.getContents(5L))
                .thenReturn(List.of(
                        catalog(20L, 100L, "Hát đúng giai điệu"),
                        catalog(21L, 100L, "Đọc thơ, ca dao"),
                        catalog(22L, 200L, "Khác lĩnh vực")));
        return p;
    }

    private static com.carenest.dto.eduplan.CurriculumContentResponse catalog(long id, long domain, String text) {
        return new com.carenest.dto.eduplan.CurriculumContentResponse(
                id, 1L, domain, "", null, "", "", "", "", text, "C", 1);
    }

    @Test
    @DisplayName("EDU-106: nút chung chỉ mục tiêu trống, chữ lấy từ nguồn, lọc key/điểm/căn cứ/trùng")
    void annualKeepsOnlyEmptyGoalsAndUsesSourceText() {
        annual(true);
        aiReturns("""
                {"matches":[{"goalId":10,"key":"C20","score":3,"from":"hát đúng","text":"CHỮ BỊA"},
                {"goalId":11,"key":"C21","score":2,"from":"đọc  thơ"},
                {"goalId":12,"key":"C20","score":3,"from":"hát"},
                {"goalId":10,"key":"C22","score":3,"from":"hát"},
                {"goalId":99,"key":"C20","score":3,"from":"hát"},
                {"goalId":10,"key":"C20","score":3,"from":"hát"},
                {"goalId":11,"key":"C20","score":3,"from":"không nằm trong mục tiêu"},
                {"goalId":11,"key":"C20","score":1,"from":"đọc thơ"}],
                "written":[{"goalId":10,"text":"Hát theo nhạc","from":"hát"}]}
                """);
        var out = service.matchGoalContents(user, 9L, null);
        assertThat(out.matches()).extracting("text").containsExactly("Hát đúng giai điệu", "Đọc thơ, ca dao");
        assertThat(out.matches()).extracting("source").containsOnly("CURRICULUM_C");
        org.mockito.ArgumentCaptor<AiRequest> request = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(request.capture());
        assertThat(request.getValue().task()).isEqualTo(AiTask.EDU_MATCH);
        assertThat(request.getValue().userPrompt()).doesNotContain("Đã có", "Khác lĩnh vực", "\"goalId\":12");
    }

    @Test
    @DisplayName("EDU-106: nút từng mục tiêu nhận mục tiêu đã có nội dung, không gợi ý lại câu đang có")
    void annualSingleGoalIncludesGoalWithContents() {
        annual(true);
        when(curriculum.getContents(5L))
                .thenReturn(List.of(catalog(20L, 100L, "Hát đúng giai điệu"), catalog(23L, 100L, "Đã có")));
        aiReturns("{\"matches\":[{\"goalId\":12,\"key\":\"C20\",\"score\":3,\"from\":\"hát\"},"
                + "{\"goalId\":12,\"key\":\"C23\",\"score\":3,\"from\":\"hát\"}]}");
        var out = service.matchGoalContents(user, 9L, new EduAiRequest.GoalContents(12L, null));
        assertThat(out.matches())
                .extracting("goalId", "text")
                .containsExactly(org.assertj.core.groups.Tuple.tuple(12L, "Hát đúng giai điệu"));
        org.mockito.ArgumentCaptor<AiRequest> request = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(request.capture());
        assertThat(request.getValue().userPrompt()).contains("\"goalId\":12").doesNotContain("\"goalId\":10", "C23");
        assertThatThrownBy(() -> service.matchGoalContents(user, 9L, new EduAiRequest.GoalContents(77L, null)))
                .extracting("apiCode")
                .isEqualTo(ApiCode.BAD_REQUEST);
    }

    @Test
    @DisplayName("EDU-106: nguồn mục D, năm trước, RAG; AI tự viết chỉ khi không chọn được ứng viên")
    void annualUsesAllSourcesAndWritesOnlyWhenNothingFits() {
        annual(true);
        when(curriculum.getContents(5L)).thenReturn(List.of());
        when(curriculum.getGoals(5L))
                .thenReturn(List.of(new com.carenest.dto.eduplan.CurriculumGoalResponse(
                        40L, 1L, 100L, "", null, "", null, "", "", "", "", "", 1, List.of("Hát cùng cô"))));
        when(previous.previousYearContents(any(), any()))
                .thenReturn(List.of(new com.carenest.service.eduplan.EduPreviousYearContentService.PreviousContent(
                        100L, "g", "Hát dân ca")));
        when(rag.active(any()))
                .thenReturn(List.of(new com.carenest.service.eduplan.impl.rag.EduRagRetriever.Hit(
                        "MT-1", "mt", "SEED", "YCCĐ A1: Trẻ hát\nNội dung: hát theo nhịp; vỗ tay", 0, null)));
        aiReturns("""
                {"matches":[{"goalId":10,"key":"D40_0","score":3,"from":"hát"},
                {"goalId":10,"key":"Y0","score":2,"from":"hát"},
                {"goalId":10,"key":"RMT-1_0","score":3,"from":"giai điệu"}],
                "written":[{"goalId":11,"text":"đọc thơ theo cô","from":"đọc thơ"},
                {"goalId":11,"text":"Bịa căn cứ","from":"không có"},
                {"goalId":11,"text":"đọc thơ theo cô.","from":"đọc thơ"}]}
                """);
        var out = service.matchGoalContents(user, 9L, null);
        assertThat(out.matches())
                .extracting("goalId", "text", "source")
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(10L, "Hát cùng cô", "CURRICULUM_D"),
                        org.assertj.core.groups.Tuple.tuple(10L, "Hát theo nhịp.", "RAG"),
                        org.assertj.core.groups.Tuple.tuple(10L, "Hát dân ca", "PREVIOUS_YEAR"),
                        org.assertj.core.groups.Tuple.tuple(11L, "Đọc thơ theo cô.", "AI"));
        assertThat(out.matches().get(1).ref().id()).isEqualTo("MT-1");
    }

    @Test
    @DisplayName("EDU-106: tối đa 3 câu mỗi mục tiêu theo điểm cao; câu đã gợi ý không đưa lại cho AI")
    void annualCapsAtThreeAndSkipsShownLines() {
        annual(true);
        when(curriculum.getContents(5L))
                .thenReturn(List.of(
                        catalog(20L, 100L, "Hát một"),
                        catalog(21L, 100L, "Hát hai"),
                        catalog(22L, 100L, "Hát ba"),
                        catalog(23L, 100L, "Hát bốn"),
                        catalog(24L, 100L, "Hát đã gợi ý")));
        aiReturns("""
                {"matches":[{"goalId":10,"key":"C20","score":2,"from":"hát"},
                {"goalId":10,"key":"C21","score":3,"from":"hát"},
                {"goalId":10,"key":"C22","score":2,"from":"hát"},
                {"goalId":10,"key":"C23","score":3,"from":"hát"},
                {"goalId":10,"key":"C24","score":3,"from":"hát"}]}""");
        var out = service.matchGoalContents(
                user, 9L, new EduAiRequest.GoalContents(10L, java.util.Map.of(10L, List.of("Hát đã gợi ý"))));
        assertThat(out.matches()).extracting("text").containsExactly("Hát hai", "Hát bốn", "Hát một");
        org.mockito.ArgumentCaptor<AiRequest> request = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(request.capture());
        assertThat(request.getValue().userPrompt())
                .contains("\"limit\":3", "\"current\":[\"Hát đã gợi ý\"]")
                .doesNotContain("C24");
    }

    @Test
    void annualDeniedBeforeCatalogAndAiForWrongLevelOrNoEdit() {
        var p = annual(false);
        assertThatThrownBy(() -> service.matchGoalContents(user, 9L, null))
                .extracting("apiCode")
                .isEqualTo(ApiCode.YEAR_PLAN_EDIT_FORBIDDEN);
        when(p.canEditCurriculum()).thenReturn(true);
        when(p.planLevel()).thenReturn(EduPlanLevel.TEAM);
        assertThatThrownBy(() -> service.matchGoalContents(user, 9L, null))
                .extracting("apiCode")
                .isEqualTo(ApiCode.YEAR_PLAN_EDIT_FORBIDDEN);
        verify(curriculum, never()).getContents(any());
        verify(ai, never()).complete(any());
    }

    @Test
    void annualNoEmptyGoalReturnsEmptyWithoutAi() {
        var p = annual(true);
        when(p.domains()).thenReturn(List.of());
        assertThat(service.matchGoalContents(user, 9L, null).matches()).isEmpty();
        verify(ai, never()).complete(any());
    }

    @Test
    void annualAiOffTimeoutAndBrokenJsonRetainExistingErrors() {
        annual(true);
        when(ai.isAvailable(AiTask.EDU_MATCH)).thenReturn(false);
        assertThatThrownBy(() -> service.matchGoalContents(user, 9L, null))
                .extracting("apiCode")
                .isEqualTo(ApiCode.AI_SERVICE_UNAVAILABLE);
        when(ai.isAvailable(AiTask.EDU_MATCH)).thenReturn(true);
        aiReturns("not json");
        assertThatThrownBy(() -> service.matchGoalContents(user, 9L, null))
                .extracting("apiCode")
                .isEqualTo(ApiCode.AI_SERVICE_UNAVAILABLE);
        when(ai.complete(any())).thenThrow(new AiClientException(AiErrorReason.TIMEOUT, "slow", null));
        assertThatThrownBy(() -> service.matchGoalContents(user, 9L, null))
                .extracting("apiCode")
                .isEqualTo(ApiCode.AI_TIMEOUT);
    }

    @Test
    void annualPartialFailureStillReturnsOtherDomain() {
        var p = annual(true);
        var other = new YearPlanDetailResponse.Row(
                30L, "goal", "Trẻ đếm số", (short) 5, List.of(), null, null, null, null, null, null, null);
        var first = p.domains().getFirst();
        when(p.domains())
                .thenReturn(List.of(first, new YearPlanDetailResponse.Domain(200L, "Toán", "", List.of(other))));
        when(ai.complete(any())).thenAnswer(inv -> {
            AiRequest r = inv.getArgument(0);
            if (r.userPrompt().contains("Toán")) throw new AiClientException(AiErrorReason.TIMEOUT, "slow", null);
            return new AiRawResult(
                    "{\"matches\":[{\"goalId\":10,\"key\":\"C20\",\"score\":3,\"from\":\"hát\"}]}",
                    "t",
                    "t",
                    "t",
                    0,
                    0,
                    0);
        });
        var out = service.matchGoalContents(user, 9L, null);
        assertThat(out.matches()).hasSize(1);
        assertThat(out.failedDomains()).extracting("domainId").containsExactly(200L);
    }

    private EduAiRequest.ClassContents classAsk(String situation, Integer lineIndex) {
        return new EduAiRequest.ClassContents(
                3L, 9L, situation, List.of(new EduAiRequest.ClassGoal(10L, List.of("Hát cũ", "Vỗ tay"), lineIndex)));
    }

    @Test
    @DisplayName("EDU-115: có yêu cầu cho AI thì viết lại, che tên trẻ trước khi gửi, một dòng thay đúng một câu")
    void rewriteClassContentsMasksNamesAndKeepsOneLine() {
        annual(true);
        when(childNames.childNames(any(), any())).thenReturn(List.of("Nguyễn Gia An"));
        aiReturns("""
                {"matches":[],"written":[{"goalId":10,"text":"hát cùng bạn","from":"vỗ tay"},
                {"goalId":10,"text":"hát theo cô","from":"hát"}]}
                """);
        var out = service.rewriteClassContents(user, classAsk("Gia An còn nhút nhát", 1));
        assertThat(out.matches())
                .extracting("text", "source")
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Hát cùng bạn.", "AI"));
        verify(docs).requireThemeAuthor(user, 3L);
        org.mockito.ArgumentCaptor<AiRequest> request = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(request.capture());
        assertThat(request.getValue().systemPrompt()).contains("VIẾT LẠI");
        assertThat(request.getValue().userPrompt())
                .contains("trẻ còn nhút nhát", "\"current\":[\"Vỗ tay\"]", "\"others\":[\"Hát cũ\"]", "\"limit\":1")
                .contains("\"options\":[]", "\"teacherRequest\":")
                .doesNotContain("Gia An");
        // Tiền 08/12/2026: một dòng + yêu cầu ⇒ AI tự viết, không nạp câu có sẵn
        verify(curriculum, never()).getContents(any());
    }

    @Test
    @DisplayName("EDU-115: một dòng, bỏ trống yêu cầu ⇒ AI vẫn tự viết theo dòng cũ, không nạp câu có sẵn")
    void rewriteOneLineWithoutSituationWritesFromOldLine() {
        annual(true);
        aiReturns("{\"matches\":[],\"written\":[{\"goalId\":10,\"text\":\"vỗ tay theo nhịp\",\"from\":\"vỗ tay\"}]}");
        var out = service.rewriteClassContents(user, classAsk(" ", 1));
        assertThat(out.matches())
                .extracting("text", "source")
                .containsExactly(org.assertj.core.groups.Tuple.tuple("Vỗ tay theo nhịp.", "AI"));
        org.mockito.ArgumentCaptor<AiRequest> request = org.mockito.ArgumentCaptor.forClass(AiRequest.class);
        verify(ai).complete(request.capture());
        assertThat(request.getValue().systemPrompt()).contains("VIẾT LẠI");
        assertThat(request.getValue().userPrompt()).contains("\"options\":[]").doesNotContain("teacherRequest");
        verify(curriculum, never()).getContents(any());
    }

    @Test
    @DisplayName("EDU-115: bỏ trống yêu cầu thì chọn lại theo luồng ghép; dòng ngoài phạm vi bị từ chối")
    void rewriteClassContentsWithoutSituationUsesSources() {
        annual(true);
        aiReturns("{\"matches\":[{\"goalId\":10,\"key\":\"C20\",\"score\":3,\"from\":\"hát\"}]}");
        var out = service.rewriteClassContents(user, classAsk(" ", null));
        assertThat(out.matches()).extracting("source").containsExactly("CURRICULUM_C");
        verify(childNames, never()).childNames(any(), any());
        assertThatThrownBy(() -> service.rewriteClassContents(user, classAsk(null, 5)))
                .extracting("apiCode")
                .isEqualTo(ApiCode.BAD_REQUEST);
    }

    private EduAiRequest.ThemeContentMap asks() {
        return new EduAiRequest.ThemeContentMap(
                List.of(new EduAiRequest.ThemeRequest(1L, "đèn ông sao, đi dạo sân trường")));
    }

    @Test
    @DisplayName("EDU-103: trả cặp hợp lệ của mọi lĩnh vực, bỏ cặp trùng")
    void themeMapReturnsValidMatchesWithoutDuplicates() {
        teamPlan(true);
        aiReturnsByDomain("""
                {"matches":[{"contentId":12,"themeId":1,"from":"Đèn ông sao"},
                {"contentId":12,"themeId":1,"from":"Tết Trung thu"}]}""", """
                {"matches":[{"contentId":"21","themeId":"2","from":"Nhà của bé"}]}""");
        var out = service.matchThemeContents(user, 9L, asks());
        assertThat(out.failedDomains()).isEmpty();
        assertThat(out.matches())
                .extracting("themeId", "contentId", "from")
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(1L, 12L, "Đèn ông sao"),
                        org.assertj.core.groups.Tuple.tuple(2L, 21L, "Nhà của bé"));
    }

    @Test
    @DisplayName("EDU-103: bỏ contentId của lĩnh vực khác, nội dung trống và themeId lạ")
    void themeMapDropsForeignContentAndUnknownTheme() {
        teamPlan(true);
        aiReturnsByDomain("""
                {"matches":[{"contentId":21,"themeId":1,"from":"đèn ông sao"},
                {"contentId":13,"themeId":1,"from":"đèn ông sao"},
                {"contentId":11,"themeId":99,"from":"đèn ông sao"},
                {"contentId":11,"themeId":1,"from":"đi dạo sân trường"}]}""", """
                {"matches":[]}""");
        var out = service.matchThemeContents(user, 9L, asks());
        assertThat(out.matches()).extracting("contentId").containsExactly(11L);
    }

    @Test
    @DisplayName("EDU-103: bỏ dòng có from không nằm trong chữ của đúng chủ đề")
    void themeMapDropsUngroundedFrom() {
        teamPlan(true);
        aiReturnsByDomain("""
                {"matches":[{"contentId":11,"themeId":2,"from":"đi dạo sân trường"},
                {"contentId":12,"themeId":1,"from":"lồng đèn kéo quân"},
                {"contentId":11,"themeId":1,"from":""}]}""", """
                {"matches":[{"contentId":21,"themeId":2,"from":"Gia đình"}]}""");
        var out = service.matchThemeContents(user, 9L, asks());
        assertThat(out.matches()).extracting("contentId").containsExactly(21L);
    }

    @Test
    @DisplayName("EDU-103: không tick được nội dung ⇒ lỗi quyền, không gọi AI")
    void themeMapDeniedWithoutAssignRight() {
        teamPlan(false);
        assertThatThrownBy(() -> service.matchThemeContents(user, 9L, asks()))
                .extracting("apiCode")
                .isEqualTo(ApiCode.YEAR_PLAN_EDIT_FORBIDDEN);
        verify(ai, never()).complete(any());
    }

    @Test
    @DisplayName("EDU-103: một lĩnh vực lỗi ⇒ lĩnh vực khác vẫn trả, lĩnh vực lỗi nằm trong failedDomains")
    void themeMapReportsFailedDomain() {
        teamPlan(true);
        aiReturnsByDomain(null, """
                {"matches":[{"contentId":21,"themeId":2,"from":"Nhà của bé"}]}""");
        var out = service.matchThemeContents(user, 9L, asks());
        assertThat(out.matches()).extracting("contentId").containsExactly(21L);
        assertThat(out.failedDomains()).extracting("domainId").containsExactly(100L);
    }

    @Test
    @DisplayName("EDU-103: AI tắt ⇒ 8001; mọi lĩnh vực quá hạn ⇒ 8002")
    void themeMapAiOffOrAllTimedOut() {
        teamPlan(true);
        when(ai.isAvailable(AiTask.EDU_MATCH)).thenReturn(false);
        assertThatThrownBy(() -> service.matchThemeContents(user, 9L, asks()))
                .extracting("apiCode")
                .isEqualTo(ApiCode.AI_SERVICE_UNAVAILABLE);
        verify(ai, never()).complete(any());
        when(ai.isAvailable(AiTask.EDU_MATCH)).thenReturn(true);
        aiReturnsByDomain(null, null);
        assertThatThrownBy(() -> service.matchThemeContents(user, 9L, asks()))
                .extracting("apiCode")
                .isEqualTo(ApiCode.AI_TIMEOUT);
    }

    @org.junit.jupiter.api.Test
    void lessonStepAcceptsBulletArrayOrPlainText() {
        var mapper = tools.jackson.databind.json.JsonMapper.builder().build();
        var step = EduAiServiceImpl.step(
                mapper.readTree("{\"teacher\":[\"Cô giới thiệu\",\"- Cô làm mẫu\"],\"child\":\"- Trẻ quan sát\"}"));
        assertThat(step.teacher()).isEqualTo("- Cô giới thiệu\n- Cô làm mẫu");
        assertThat(step.child()).isEqualTo("- Trẻ quan sát");
    }
}
