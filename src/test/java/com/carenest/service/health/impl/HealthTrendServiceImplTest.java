package com.carenest.service.health.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.carenest.dto.child.ChildBriefResponse;
import com.carenest.dto.health.HealthMeasurementResponse;
import com.carenest.dto.health.HealthTrendAnalysisResponse;
import com.carenest.dto.health.HealthTrendApproveRequest;
import com.carenest.dto.health.HealthTrendContent;
import com.carenest.dto.health.HealthTrendContent.AttentionPoint;
import com.carenest.dto.health.HealthTrendContent.FollowUp;
import com.carenest.dto.health.HealthTrendDraftRequest;
import com.carenest.dto.health.PublishedHealthResponse.GrowthPoint;
import com.carenest.dto.health.PublishedHealthResponse.TrendWarning;
import com.carenest.entity.health.HealthCheckCampaign;
import com.carenest.entity.health.HealthInterpretation;
import com.carenest.exception.GlobalException;
import com.carenest.integration.ai.AiClientException;
import com.carenest.integration.ai.AiGateway;
import com.carenest.integration.ai.AiRawResult;
import com.carenest.integration.ai.AiRequest;
import com.carenest.repository.health.HealthInterpretationRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.TestPermissions;
import com.carenest.security.authorization.ChildAccessPolicy;
import com.carenest.service.account.AccountService;
import com.carenest.service.child.ChildService;
import com.carenest.service.child.EnrollmentService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.AiErrorReason;
import com.carenest.utils.enums.AiTask;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.Gender;
import com.carenest.utils.enums.HealthCheckKind;
import com.carenest.utils.enums.HealthCheckStatus;
import com.carenest.utils.enums.HealthTrendFollowUpType;
import com.carenest.utils.enums.HealthTrendPeriod;
import com.carenest.utils.enums.HealthTrendWarningCode;
import com.carenest.utils.enums.InterpretationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

class HealthTrendServiceImplTest {
    private static final Long CHILD_ID = 1L;
    private static final CurrentUser TEACHER = TestPermissions.userWithDefaults(7L, CareNestRole.TEACHER);
    private static final String AI_JSON = "{\"overview\": \"Trẻ tăng cân đều.\", \"attentionPoints\": [],"
            + " \"positives\": [\"Chiều cao tăng 1,5 cm.\"],"
            + " \"followUps\": [{\"type\": \"RECHECK_NEXT_ROUND\", \"text\": \"Theo dõi ở kỳ cân đo sau.\"}],"
            + " \"limitations\": \"Mới có 2 lần đo.\"}";

    private final ChildAccessPolicy policy = mock(ChildAccessPolicy.class);
    private final ChildService childService = mock(ChildService.class);
    private final HealthRecords records = mock(HealthRecords.class);
    private final HealthCheckRules rules = mock(HealthCheckRules.class);
    private final HealthInterpretationRepository repository = mock(HealthInterpretationRepository.class);
    private final AccountService accountService = mock(AccountService.class);
    private final AiGateway aiGateway = mock(AiGateway.class);
    private final EnrollmentService enrollmentService = mock(EnrollmentService.class);
    private final HealthNotifier notifier = mock(HealthNotifier.class);
    private final HealthTrendServiceImpl service = new HealthTrendServiceImpl(
            policy,
            childService,
            records,
            rules,
            repository,
            accountService,
            aiGateway,
            JsonMapper.builder().build(),
            enrollmentService,
            notifier);
    private final HealthRecords.Snapshot snapshot = mock(HealthRecords.Snapshot.class);

    @BeforeEach
    void setUp() {
        given(policy.canViewChild(TEACHER, CHILD_ID)).willReturn(true);
        given(policy.canReadChild(TEACHER, CHILD_ID)).willReturn(true);
        given(childService.findChildBriefs(any()))
                .willReturn(Map.of(
                        CHILD_ID,
                        new ChildBriefResponse(CHILD_ID, "HS26001", "Bé An", LocalDate.of(2022, 3, 1), Gender.FEMALE)));
        given(records.load(List.of(CHILD_ID))).willReturn(snapshot);
        given(rules.now()).willReturn(Instant.parse("2026-11-10T03:00:00Z"));
        given(repository.save(any())).willAnswer(invocation -> {
            HealthInterpretation i = invocation.getArgument(0);
            ReflectionTestUtils.setField(i, "id", 90L);
            return i;
        });
        given(aiGateway.isAvailable(AiTask.HEALTH_TREND)).willReturn(true);
        given(enrollmentService.findActiveClassroomIds(any(), any())).willReturn(List.of(10L));
        given(rules.teaches(TEACHER, 10L)).willReturn(true);
        given(rules.isHomeroom(TEACHER, 10L)).willReturn(true);
    }

    @Test
    @DisplayName("HLT-02: dưới 2 lần đo đã công bố ⇒ NOT_ENOUGH_DATA, không gọi AI, không lưu")
    void notEnoughData() {
        given(records.views(any(), any(), any(), any(), anyBoolean())).willReturn(List.of(point(1L, "2026-09-10")));

        HealthTrendAnalysisResponse response = service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.ALL);

        assertThat(response.status()).isEqualTo(HealthTrendAnalysisResponse.NOT_ENOUGH_DATA);
        verify(aiGateway, never()).complete(any());
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("HLT-05, AI-01, AI-04: đủ dữ liệu ⇒ nháp source=AI kèm model; prompt không có tên, ngày sinh, mã trẻ")
    void savesAiDraftWithoutIdentity() {
        given(records.views(any(), any(), any(), any(), anyBoolean()))
                .willReturn(List.of(point(2L, "2026-11-01"), point(1L, "2026-09-10")));
        given(aiGateway.complete(any())).willReturn(raw(AI_JSON, "gemini-x"));

        HealthTrendAnalysisResponse response = service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.ALL);

        assertThat(response.draft()).isTrue();
        assertThat(response.content().overview()).isEqualTo("Trẻ tăng cân đều.");
        assertThat(response.content().positives()).containsExactly("Chiều cao tăng 1,5 cm.");
        assertThat(response.summary())
                .startsWith("Tổng quan: Trẻ tăng cân đều.")
                .contains("Điểm tích cực:");
        assertThat(response.warnings()).isNotEmpty();
        ArgumentCaptor<AiRequest> request = ArgumentCaptor.forClass(AiRequest.class);
        verify(aiGateway).complete(request.capture());
        assertThat(request.getValue().task()).isEqualTo(AiTask.HEALTH_TREND);
        // HLT-21: tổng quan mở đầu bằng khoảng phân tích; chỉ NORMAL mới "trẻ phát triển ổn định"
        assertThat(request.getValue().systemPrompt())
                .contains("'Trong 6 tháng qua,'")
                .contains("trẻ phát triển ổn định")
                .contains("chỉ có NORMAL");
        assertThat(response.period()).isEqualTo(HealthTrendPeriod.ALL);
        assertThat(request.getValue().userPrompt())
                .doesNotContain("Bé An")
                .doesNotContain("HS26001")
                .doesNotContain("2022");
        ArgumentCaptor<HealthInterpretation> saved = ArgumentCaptor.forClass(HealthInterpretation.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getSource()).isEqualTo(HealthInterpretation.SOURCE_AI);
        assertThat(saved.getValue().getModel()).isEqualTo("gemini-x");
        assertThat(saved.getValue().getStatus()).isEqualTo(InterpretationStatus.DRAFT);
        assertThat(saved.getValue().getContent()).contains("\"overview\"");
    }

    @Test
    @DisplayName("HLT-21: khoảng 6 tháng ⇒ AI chỉ nhận lần đo trong 6 tháng tính lùi từ hôm nay; lưu khoảng đã chọn")
    void analyzeOnlyMeasurementsInPeriod() {
        given(rules.today()).willReturn(LocalDate.of(2026, 11, 10));
        given(records.views(any(), any(), any(), any(), anyBoolean()))
                .willReturn(List.of(
                        point(2L, "2026-11-01"),
                        point(1L, "2026-09-10"),
                        measurement(4L, "2026-01-10", "95.0", "14.0", null)));
        given(aiGateway.complete(any())).willReturn(raw(AI_JSON, "m"));

        HealthTrendAnalysisResponse response = service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.MONTHS_6);

        assertThat(lastPrompt()).contains("Khoảng phân tích: 6 tháng qua.").contains("Số lần đo: 2");
        assertThat(response.period()).isEqualTo(HealthTrendPeriod.MONTHS_6);
        ArgumentCaptor<HealthInterpretation> saved = ArgumentCaptor.forClass(HealthInterpretation.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getPeriod()).isEqualTo(HealthTrendPeriod.MONTHS_6);
        assertThat(saved.getValue().getMeasurementIds()).isEqualTo("[1,2]");
    }

    @Test
    @DisplayName("HLT-21: khoảng đang chọn có dưới 2 lần đo ⇒ NOT_ENOUGH_DATA kèm khoảng, không gọi AI")
    void notEnoughDataInPeriod() {
        given(rules.today()).willReturn(LocalDate.of(2026, 11, 10));
        given(records.views(any(), any(), any(), any(), anyBoolean()))
                .willReturn(List.of(point(2L, "2026-11-01"), point(1L, "2026-01-10")));

        HealthTrendAnalysisResponse response = service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.MONTHS_6);

        assertThat(response.status()).isEqualTo(HealthTrendAnalysisResponse.NOT_ENOUGH_DATA);
        assertThat(response.period()).isEqualTo(HealthTrendPeriod.MONTHS_6);
        verify(aiGateway, never()).complete(any());
    }

    @Test
    @DisplayName("HLT-21: bản 6 tháng — lần đo cũ trôi khỏi khoảng ⇒ stale; bản toàn bộ cùng số đo ⇒ không stale")
    void staleWhenMeasurementLeavesPeriod() {
        given(records.views(any(), any(), any(), any(), anyBoolean()))
                .willReturn(List.of(point(2L, "2026-11-01"), point(1L, "2026-09-10")));
        HealthInterpretation sixMonths = HealthInterpretation.draft(
                CHILD_ID, HealthTrendPeriod.MONTHS_6, "Tổng quan", null, "[]", "[1,2]", "m", 7L, Instant.now());
        given(repository.findFirstByChildIdOrderByGeneratedAtDescIdDesc(CHILD_ID))
                .willReturn(Optional.of(sixMonths));

        given(rules.today()).willReturn(LocalDate.of(2026, 11, 10));
        assertThat(service.latest(TEACHER, CHILD_ID).stale()).isFalse();
        given(rules.today()).willReturn(LocalDate.of(2027, 3, 20));
        assertThat(service.latest(TEACHER, CHILD_ID).stale()).isTrue();
    }

    @Test
    @DisplayName("AI-04, HLT-21: prompt không có ngày đo; có mã cảnh báo, loại gợi ý được phép, số lần đo")
    void promptReplacesMeasurementDatesWithAge() {
        List<GrowthPoint> drop = List.of(growth("2026-06-01", "100.0", "16.0"), growth("2026-09-15", "100.0", "15.5"));
        List<TrendWarning> warnings = HealthGrowth.warnings(drop);

        String prompt = HealthTrendServiceImpl.userPrompt(
                Gender.FEMALE, HealthTrendPeriod.ALL, drop, warnings, HealthGrowth.allowedFollowUps(warnings, false));

        assertThat(prompt)
                .doesNotContain("2026")
                .doesNotContain("/06/")
                .contains("[WEIGHT_DROP] Cân nặng lần đo lúc 50 tháng tuổi giảm 0.5 kg")
                .contains("[HEIGHT_STALL]")
                .contains("Số lần đo: 2")
                .contains("Khoảng phân tích: toàn bộ quá trình theo dõi.")
                .contains("RECHECK_NEXT_ROUND")
                .contains("TALK_TO_PARENT")
                .doesNotContain("REMEASURE");
    }

    @Test
    @DisplayName("HLT-04, HLT-21: tổng quan có ngôn ngữ chẩn đoán hoặc output không phải JSON ⇒ bỏ, 503, không lưu")
    void blocksDiagnosticLanguage() {
        given(records.views(any(), any(), any(), any(), anyBoolean()))
                .willReturn(List.of(point(2L, "2026-11-01"), point(1L, "2026-09-10")));
        given(aiGateway.complete(any())).willReturn(raw("{\"overview\": \"Có thể trẻ mắc bệnh tuyến giáp.\"}", "m"));
        expectCode(() -> service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.ALL), ApiCode.AI_SERVICE_UNAVAILABLE);

        given(aiGateway.complete(any())).willReturn(raw("Trẻ tăng cân đều.", "m"));
        expectCode(() -> service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.ALL), ApiCode.AI_SERVICE_UNAVAILABLE);
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("AI-03: AI tắt ⇒ 503; quá giờ ⇒ 504")
    void aiUnavailableOrTimeout() {
        given(records.views(any(), any(), any(), any(), anyBoolean()))
                .willReturn(List.of(point(2L, "2026-11-01"), point(1L, "2026-09-10")));
        given(aiGateway.isAvailable(AiTask.HEALTH_TREND)).willReturn(false);
        expectCode(() -> service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.ALL), ApiCode.AI_SERVICE_UNAVAILABLE);

        given(aiGateway.isAvailable(AiTask.HEALTH_TREND)).willReturn(true);
        given(aiGateway.complete(any())).willThrow(new AiClientException(AiErrorReason.TIMEOUT, "slow", null));
        expectCode(() -> service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.ALL), ApiCode.AI_TIMEOUT);
    }

    @Test
    @DisplayName("AI-02, HLT-21: duyệt có sửa từng mục ⇒ APPROVED, source=HUMAN, summary ghép lại từ bản sửa")
    void approveWithEdit() {
        HealthInterpretation draft = aiDraft();
        HealthTrendContent edited = new HealthTrendContent(
                " Cân nặng giảm nhẹ. ",
                List.of(new AttentionPoint(HealthTrendWarningCode.WEIGHT_DROP, "Giảm 0,5 kg.")),
                null,
                List.of(new FollowUp(HealthTrendFollowUpType.TALK_TO_PARENT, "Trao đổi với phụ huynh.")),
                " ");

        HealthTrendAnalysisResponse response =
                service.approve(TEACHER, CHILD_ID, 90L, new HealthTrendApproveRequest(edited));

        assertThat(response.draft()).isFalse();
        assertThat(response.stale()).isFalse();
        assertThat(response.content().overview()).isEqualTo("Cân nặng giảm nhẹ.");
        assertThat(response.content().positives()).isEmpty();
        assertThat(response.content().limitations()).isNull();
        assertThat(draft.getSummary())
                .startsWith("Tổng quan: Cân nặng giảm nhẹ.")
                .contains("- Giảm 0,5 kg.");
        assertThat(draft.getSource()).isEqualTo(HealthInterpretation.SOURCE_HUMAN);
        assertThat(draft.getApprovedBy()).isEqualTo(TEACHER.userId());
        // HLT-21: phụ huynh nhận tổng quan đã sửa
        verify(notifier).trendApproved(CHILD_ID, "Cân nặng giảm nhẹ.");
    }

    @Test
    @DisplayName("AI-02: duyệt không gửi nội dung, hoặc gửi đúng bản AI ⇒ giữ source=AI")
    void approveWithoutEditKeepsAiSource() {
        HealthInterpretation draft = aiDraft();

        service.approve(TEACHER, CHILD_ID, 90L, null);

        assertThat(draft.getStatus()).isEqualTo(InterpretationStatus.APPROVED);
        assertThat(draft.getSource()).isEqualTo(HealthInterpretation.SOURCE_AI);
        assertThat(draft.getSummary()).isEqualTo("Tổng quan: Trẻ tăng cân đều.");
    }

    @Test
    @DisplayName("HLT-21: duyệt bản nháp ⇒ báo phụ huynh một lần; bấm duyệt lại bản đã duyệt ⇒ không báo thêm")
    void approveNotifiesParentsOnce() {
        aiDraft();

        service.approve(TEACHER, CHILD_ID, 90L, null);
        service.approve(TEACHER, CHILD_ID, 90L, null);

        verify(notifier, times(1)).trendApproved(CHILD_ID, "Trẻ tăng cân đều.");
    }

    @Test
    @DisplayName("AI-02, HLT-21: bản sửa sai (tổng quan trống, mã cảnh báo lạ, mục quá dài) ⇒ 400, không duyệt")
    void approveRejectsInvalidContent() {
        HealthInterpretation draft = aiDraft();
        HealthTrendContent invalid = new HealthTrendContent(
                " ",
                List.of(new AttentionPoint(HealthTrendWarningCode.WFA_LOW, "Cảnh báo không có trong lần phân tích.")),
                List.of("x".repeat(HealthTrendContentRules.MAX_ITEM + 1)),
                List.of(),
                null);

        assertThatThrownBy(() -> service.approve(TEACHER, CHILD_ID, 90L, new HealthTrendApproveRequest(invalid)))
                .isInstanceOfSatisfying(GlobalException.class, ex -> {
                    assertThat(ex.getApiCode()).isEqualTo(ApiCode.INVALID_REQUEST_DATA);
                    assertThat(ex.getFieldErrors())
                            .extracting(e -> e.field())
                            .containsExactly(
                                    "content.overview", "content.attentionPoints.0.warningCode", "content.positives.0");
                });
        assertThat(draft.getStatus()).isEqualTo(InterpretationStatus.DRAFT);
        verify(notifier, never()).trendApproved(any(), any());
    }

    @Test
    @DisplayName("HLT-21: không phải GV chủ nhiệm lớp hiện tại của trẻ (HT, PHT, GV cùng lớp) ⇒ 403, không duyệt")
    void approveDeniedForNonHomeroomTeacher() {
        HealthInterpretation draft = aiDraft();
        CurrentUser principal = TestPermissions.userWithDefaults(9L, CareNestRole.PRINCIPAL);
        given(policy.canViewChild(principal, CHILD_ID)).willReturn(true);

        expectCode(() -> service.approve(principal, CHILD_ID, 90L, null), ApiCode.HEALTH_INTERPRETATION_APPROVE_DENIED);

        given(rules.isHomeroom(TEACHER, 10L)).willReturn(false);
        expectCode(() -> service.approve(TEACHER, CHILD_ID, 90L, null), ApiCode.HEALTH_INTERPRETATION_APPROVE_DENIED);
        assertThat(draft.getStatus()).isEqualTo(InterpretationStatus.DRAFT);
    }

    @Test
    @DisplayName("HLT-21: GV cùng lớp không chủ nhiệm lưu nháp được ⇒ vẫn DRAFT, source=HUMAN, không báo phụ huynh")
    void classTeacherSavesDraftWithoutApproving() {
        HealthInterpretation draft = aiDraft();
        given(rules.isHomeroom(TEACHER, 10L)).willReturn(false);

        HealthTrendAnalysisResponse response =
                service.saveDraft(TEACHER, CHILD_ID, 90L, new HealthTrendDraftRequest(overview(" Cân nặng giảm. ")));

        assertThat(response.draft()).isTrue();
        assertThat(response.content().overview()).isEqualTo("Cân nặng giảm.");
        assertThat(draft.getStatus()).isEqualTo(InterpretationStatus.DRAFT);
        assertThat(draft.getSource()).isEqualTo(HealthInterpretation.SOURCE_HUMAN);
        assertThat(draft.getSummary()).isEqualTo("Tổng quan: Cân nặng giảm.");
        assertThat(draft.getApprovedBy()).isNull();
        verify(repository).save(draft);
        verifyNoInteractions(notifier);
    }

    @Test
    @DisplayName("HLT-21: lưu nháp nội dung sai ⇒ 400 theo ô, giữ bản cũ")
    void saveDraftRejectsInvalidContent() {
        HealthInterpretation draft = aiDraft();

        expectCode(
                () -> service.saveDraft(TEACHER, CHILD_ID, 90L, new HealthTrendDraftRequest(overview(" "))),
                ApiCode.INVALID_REQUEST_DATA);
        assertThat(draft.getSource()).isEqualTo(HealthInterpretation.SOURCE_AI);
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("HLT-21: HT, GV không dạy lớp hiện tại của trẻ lưu nháp ⇒ 403")
    void saveDraftDeniedOutsideClass() {
        aiDraft();
        CurrentUser principal = TestPermissions.userWithDefaults(9L, CareNestRole.PRINCIPAL);
        given(policy.canViewChild(principal, CHILD_ID)).willReturn(true);
        HealthTrendDraftRequest request = new HealthTrendDraftRequest(overview("Cân nặng giảm."));

        expectCode(
                () -> service.saveDraft(principal, CHILD_ID, 90L, request),
                ApiCode.HEALTH_INTERPRETATION_ANALYZE_DENIED);
        given(rules.teaches(TEACHER, 10L)).willReturn(false);
        expectCode(
                () -> service.saveDraft(TEACHER, CHILD_ID, 90L, request), ApiCode.HEALTH_INTERPRETATION_ANALYZE_DENIED);
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("HLT-21: bản đã duyệt không sửa được nữa ⇒ lưu nháp trả nguyên bản")
    void saveDraftKeepsApprovedVersion() {
        HealthInterpretation draft = aiDraft();
        draft.approve(7L, Instant.now());

        HealthTrendAnalysisResponse response =
                service.saveDraft(TEACHER, CHILD_ID, 90L, new HealthTrendDraftRequest(overview("Đổi sau duyệt.")));

        assertThat(response.draft()).isFalse();
        assertThat(response.content().overview()).isEqualTo("Trẻ tăng cân đều.");
        verify(repository, never()).save(any());
    }

    private static HealthTrendContent overview(String text) {
        return new HealthTrendContent(text, List.of(), List.of(), List.of(), null);
    }

    @Test
    @DisplayName("HLT-21: HT, PHT xem được trẻ nhưng không bấm phân tích được ⇒ 403, không gọi AI, không lưu")
    void analyzeDeniedForSchoolLeaders() {
        for (CareNestRole role : List.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL)) {
            CurrentUser leader = TestPermissions.userWithDefaults(9L, role);
            given(policy.canViewChild(leader, CHILD_ID)).willReturn(true);

            expectCode(
                    () -> service.analyze(leader, CHILD_ID, HealthTrendPeriod.ALL),
                    ApiCode.HEALTH_INTERPRETATION_ANALYZE_DENIED);
        }
        verify(aiGateway, never()).complete(any());
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("HLT-21: GV cùng lớp không phải chủ nhiệm vẫn bấm phân tích được")
    void classTeacherWhoIsNotHomeroomCanAnalyze() {
        given(rules.isHomeroom(TEACHER, 10L)).willReturn(false);
        given(records.views(any(), any(), any(), any(), anyBoolean()))
                .willReturn(List.of(point(2L, "2026-11-01"), point(1L, "2026-09-10")));
        given(aiGateway.complete(any())).willReturn(raw(AI_JSON, "m"));

        assertThat(service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.ALL).draft())
                .isTrue();
    }

    @Test
    @DisplayName("HLT-21: có số đo công bố mới sau lần phân tích ⇒ bản mới nhất đánh dấu stale")
    void latestMarksStaleAfterNewMeasurement() {
        HealthInterpretation draft = aiDraft();
        given(repository.findFirstByChildIdOrderByGeneratedAtDescIdDesc(CHILD_ID))
                .willReturn(Optional.of(draft));

        assertThat(service.latest(TEACHER, CHILD_ID).stale()).isFalse();

        given(records.views(any(), any(), any(), any(), anyBoolean()))
                .willReturn(List.of(
                        measurement(3L, "2026-12-01", "102.0", "16.6", null),
                        point(2L, "2026-11-01"),
                        point(1L, "2026-09-10")));
        assertThat(service.latest(TEACHER, CHILD_ID).stale()).isTrue();
    }

    /** Nháp AI dùng lần đo 1, 2 có cảnh báo sụt cân; số đo đã công bố hiện tại cũng là 1, 2. */
    private HealthInterpretation aiDraft() {
        HealthInterpretation draft = HealthInterpretation.draft(
                CHILD_ID,
                HealthTrendPeriod.ALL,
                "Tổng quan: Trẻ tăng cân đều.",
                "{\"overview\":\"Trẻ tăng cân đều.\",\"attentionPoints\":[],\"positives\":[],"
                        + "\"followUps\":[],\"limitations\":null}",
                "[{\"code\":\"WEIGHT_DROP\",\"level\":\"warning\",\"text\":\"Cân nặng giảm.\"}]",
                "[1,2]",
                "m",
                7L,
                Instant.now());
        ReflectionTestUtils.setField(draft, "id", 90L);
        given(repository.findByIdAndChildId(90L, CHILD_ID)).willReturn(Optional.of(draft));
        given(records.views(any(), any(), any(), any(), anyBoolean()))
                .willReturn(List.of(point(2L, "2026-11-01"), point(1L, "2026-09-10")));
        return draft;
    }

    @Test
    @DisplayName("Nhân sự ngoài phạm vi trẻ ⇒ 403")
    void outOfScopeDenied() {
        given(policy.canViewChild(TEACHER, CHILD_ID)).willReturn(false);

        expectCode(
                () -> service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.ALL), ApiCode.HEALTH_RECORD_ACCESS_DENIED);
    }

    @Test
    @DisplayName("AUTH-20: xem kết quả mới nhất theo phạm vi đọc; ngoài phạm vi đọc ⇒ 403")
    void latestUsesReadScope() {
        given(policy.canReadChild(TEACHER, CHILD_ID)).willReturn(false);

        expectCode(() -> service.latest(TEACHER, CHILD_ID), ApiCode.HEALTH_RECORD_ACCESS_DENIED);
    }

    @Test
    @DisplayName("HLT-02: cảnh báo xác định — sụt cân, chiều cao không tăng ≥3 tháng; bình thường ⇒ một dòng info")
    void deterministicWarnings() {
        List<GrowthPoint> drop = List.of(growth("2026-06-01", "100.0", "16.0"), growth("2026-09-15", "100.0", "15.5"));
        List<TrendWarning> warnings = HealthGrowth.warnings(drop);
        assertThat(warnings)
                .extracting(TrendWarning::text)
                .anyMatch(t -> t.startsWith("Cân nặng lần đo ngày 15/09/2026 giảm 0.5 kg"))
                .anyMatch(t -> t.startsWith("Chiều cao chưa tăng"));

        List<TrendWarning> normal = HealthGrowth.warnings(
                List.of(growth("2026-06-01", "100.0", "16.0"), growth("2026-09-15", "102.0", "16.4")));
        assertThat(normal).singleElement().satisfies(w -> assertThat(w.level()).isEqualTo(HealthGrowth.INFO));
    }

    @Test
    @DisplayName(
            "HLT-02, HLT-21: mỗi cảnh báo xác định có mã — sụt cân, chiều cao chững, z thấp, BMI ngoài ±2, BMI đổi nhanh, bình thường")
    void warningCodes() {
        List<GrowthPoint> drop = List.of(growth("2026-06-01", "100.0", "16.0"), growth("2026-09-15", "100.0", "15.5"));
        assertThat(HealthGrowth.warnings(drop))
                .extracting(TrendWarning::code)
                .containsExactly(HealthTrendWarningCode.WEIGHT_DROP, HealthTrendWarningCode.HEIGHT_STALL);

        List<GrowthPoint> lowZ =
                List.of(zPoint("2026-06-01", "-1.00", "-1.00", "0.00"), zPoint("2026-07-01", "-2.10", "-2.20", "2.30"));
        assertThat(HealthGrowth.warnings(lowZ))
                .extracting(TrendWarning::code)
                .containsExactly(
                        HealthTrendWarningCode.WFA_LOW,
                        HealthTrendWarningCode.HFA_LOW,
                        HealthTrendWarningCode.BMI_OUT_OF_RANGE,
                        HealthTrendWarningCode.BMI_Z_JUMP);

        List<TrendWarning> normal = HealthGrowth.warnings(
                List.of(growth("2026-06-01", "100.0", "16.0"), growth("2026-09-15", "102.0", "16.4")));
        assertThat(normal).extracting(TrendWarning::code).containsExactly(HealthTrendWarningCode.NORMAL);
    }

    @Test
    @DisplayName(
            "HLT-21: gợi ý được phép — bình thường chỉ theo dõi kỳ sau; có cảnh báo thêm trao đổi phụ huynh; đo lại chỉ khi còn đo lại được")
    void followUpsAllowedByWarnings() {
        TrendWarning normal = new TrendWarning(HealthTrendWarningCode.NORMAL, HealthGrowth.INFO, "bình thường");
        TrendWarning drop = new TrendWarning(HealthTrendWarningCode.WEIGHT_DROP, HealthGrowth.WARNING, "sụt cân");

        assertThat(HealthGrowth.allowedFollowUps(List.of(normal), true))
                .containsExactly(HealthTrendFollowUpType.RECHECK_NEXT_ROUND);
        assertThat(HealthGrowth.allowedFollowUps(List.of(drop), false))
                .containsExactlyInAnyOrder(
                        HealthTrendFollowUpType.RECHECK_NEXT_ROUND, HealthTrendFollowUpType.TALK_TO_PARENT);
        assertThat(HealthGrowth.allowedFollowUps(List.of(drop), true))
                .containsExactlyInAnyOrder(
                        HealthTrendFollowUpType.RECHECK_NEXT_ROUND,
                        HealthTrendFollowUpType.TALK_TO_PARENT,
                        HealthTrendFollowUpType.REMEASURE);
    }

    @Test
    @DisplayName(
            "HLT-21: kỳ cân đo đang diễn ra ⇒ gợi ý đo lại; đã gợi ý đo lại lần đo đó ⇒ lần phân tích sau không lặp")
    void remeasureSuggestedOncePerMeasurement() {
        givenWeightDropInRound(HealthCheckStatus.IN_PROGRESS);
        given(repository.findByChildIdOrderByGeneratedAtDescIdDesc(CHILD_ID)).willReturn(List.of());

        service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.ALL);
        assertThat(lastPrompt()).contains("REMEASURE");

        HealthInterpretation previous = HealthInterpretation.draft(
                CHILD_ID,
                HealthTrendPeriod.ALL,
                "Tổng quan",
                "{\"overview\":\"Tổng quan\",\"attentionPoints\":[],\"positives\":[],"
                        + "\"followUps\":[{\"type\":\"REMEASURE\",\"text\":\"Đo lại.\"}],\"limitations\":null}",
                "[]",
                "[1,2]",
                "m",
                7L,
                Instant.now());
        given(repository.findByChildIdOrderByGeneratedAtDescIdDesc(CHILD_ID)).willReturn(List.of(previous));

        service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.ALL);
        assertThat(lastPrompt()).doesNotContain("REMEASURE").contains("TALK_TO_PARENT");
    }

    @Test
    @DisplayName("HLT-21, HLT-13: kỳ cân đo của lần đo mới nhất đã kết thúc ⇒ không gợi ý đo lại")
    void noRemeasureWhenRoundClosed() {
        givenWeightDropInRound(HealthCheckStatus.CLOSED);
        given(repository.findByChildIdOrderByGeneratedAtDescIdDesc(CHILD_ID)).willReturn(List.of());

        service.analyze(TEACHER, CHILD_ID, HealthTrendPeriod.ALL);

        assertThat(lastPrompt()).doesNotContain("REMEASURE").contains("TALK_TO_PARENT");
    }

    private void givenWeightDropInRound(HealthCheckStatus status) {
        given(records.views(any(), any(), any(), any(), anyBoolean()))
                .willReturn(List.of(
                        measurement(2L, "2026-11-01", "101.5", "15.5", HealthCheckKind.MEASUREMENT),
                        measurement(1L, "2026-09-10", "100.0", "16.0", HealthCheckKind.MEASUREMENT)));
        HealthCheckCampaign round = mock(HealthCheckCampaign.class);
        given(round.statusOn(any())).willReturn(status);
        given(snapshot.campaign(3L)).willReturn(round);
        given(aiGateway.complete(any())).willReturn(raw(AI_JSON, "m"));
    }

    private String lastPrompt() {
        ArgumentCaptor<AiRequest> request = ArgumentCaptor.forClass(AiRequest.class);
        verify(aiGateway, org.mockito.Mockito.atLeastOnce()).complete(request.capture());
        return request.getValue().userPrompt();
    }

    private static GrowthPoint zPoint(String date, String weightZ, String heightZ, String bmiZ) {
        return new GrowthPoint(
                null,
                LocalDate.parse(date),
                50,
                new BigDecimal("100.0"),
                new BigDecimal("16.0"),
                null,
                new BigDecimal(weightZ),
                new BigDecimal(heightZ),
                new BigDecimal(bmiZ));
    }

    private static GrowthPoint growth(String date, String height, String weight) {
        return new GrowthPoint(
                null,
                LocalDate.parse(date),
                50,
                new BigDecimal(height),
                new BigDecimal(weight),
                null,
                null,
                null,
                null);
    }

    private static HealthMeasurementResponse point(Long id, String date) {
        return id == 1L ? measurement(id, date, "100.0", "16.0", null) : measurement(id, date, "101.5", "16.4", null);
    }

    private static HealthMeasurementResponse measurement(
            Long id, String date, String heightCm, String weightKg, HealthCheckKind kind) {
        BigDecimal height = new BigDecimal(heightCm);
        BigDecimal weight = new BigDecimal(weightKg);
        return new HealthMeasurementResponse(
                id,
                CHILD_ID,
                3L,
                "Kỳ cân đo",
                kind,
                10L,
                LocalDate.parse(date),
                54,
                height,
                weight,
                null,
                null,
                null,
                null,
                null,
                HealthMeasurementResponse.SOURCE_MEASUREMENT_ONLY,
                true,
                null,
                7L,
                "GV",
                false,
                List.of(),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    private static void expectCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ApiCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        GlobalException.class, ex -> assertThat(ex.getApiCode()).isEqualTo(code));
    }

    private static AiRawResult raw(String content, String model) {
        return new AiRawResult(content, "groq", model, "health/trend_v1", null, null, 0L);
    }
}
