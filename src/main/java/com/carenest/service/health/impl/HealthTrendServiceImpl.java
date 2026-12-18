package com.carenest.service.health.impl;

import com.carenest.dto.child.ChildBriefResponse;
import com.carenest.dto.common.FieldErrorResponse;
import com.carenest.dto.health.HealthMeasurementResponse;
import com.carenest.dto.health.HealthTrendAnalysisResponse;
import com.carenest.dto.health.HealthTrendApproveRequest;
import com.carenest.dto.health.HealthTrendContent;
import com.carenest.dto.health.HealthTrendDraftRequest;
import com.carenest.dto.health.PublishedHealthResponse.GrowthPoint;
import com.carenest.dto.health.PublishedHealthResponse.TrendWarning;
import com.carenest.entity.health.HealthCheckCampaign;
import com.carenest.entity.health.HealthInterpretation;
import com.carenest.exception.GlobalException;
import com.carenest.integration.ai.AiClientException;
import com.carenest.integration.ai.AiGateway;
import com.carenest.integration.ai.AiProperties;
import com.carenest.integration.ai.AiRawResult;
import com.carenest.integration.ai.AiRequest;
import com.carenest.repository.health.HealthInterpretationRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.ChildAccessPolicy;
import com.carenest.service.account.AccountService;
import com.carenest.service.child.ChildService;
import com.carenest.service.child.EnrollmentService;
import com.carenest.service.health.HealthTrendService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.AiErrorReason;
import com.carenest.utils.enums.AiTask;
import com.carenest.utils.enums.Gender;
import com.carenest.utils.enums.HealthCheckKind;
import com.carenest.utils.enums.HealthCheckStatus;
import com.carenest.utils.enums.HealthTrendFollowUpType;
import com.carenest.utils.enums.HealthTrendPeriod;
import java.time.Duration;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Không log số đo, nội dung prompt/response (AI-05) — chỉ id, số lượng, kết quả. */
@Slf4j
@Service
@RequiredArgsConstructor
public class HealthTrendServiceImpl implements HealthTrendService {
    private static final String LOG_PREFIX = "[HealthTrendServiceImpl]";
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    // Ngày đo trong câu cảnh báo của HealthGrowth ("lần đo ngày dd/MM/yyyy", "ngày … và dd/MM/yyyy")
    private static final Pattern MEASUREMENT_DATE = Pattern.compile("(?:ngày )?(\\d{2}/\\d{2}/\\d{4})");
    private static final String PROMPT_VERSION = "health/trend_v1";
    private static final Duration DEFAULT_DEADLINE = Duration.ofSeconds(20);
    // HLT-21: AI chỉ viết lời theo khuôn JSON; cảnh báo và loại gợi ý do hệ thống quyết định (HLT-02, HLT-04)
    private static final String SYSTEM_PROMPT = String.join(
            "\n",
            "Bạn viết giải thích ngắn về số đo tăng trưởng của một trẻ mầm non cho giáo viên, dựa trên số liệu được cho"
                    + " và chuẩn WHO. Chỉ trả về một đối tượng JSON đúng dạng:",
            "{\"overview\": \"...\", \"attentionPoints\": [{\"warningCode\": \"MÃ\", \"text\": \"...\"}],"
                    + " \"positives\": [\"...\"], \"followUps\": [{\"type\": \"LOẠI\", \"text\": \"...\"}],"
                    + " \"limitations\": \"...\"}",
            "- overview: 1 đến 2 câu tổng quan xu hướng cân nặng, chiều cao, BMI trong khoảng phân tích; mở đầu bằng"
                    + " 'Trong <khoảng phân tích>,' (vd. 'Trong 6 tháng qua,'). Nếu cảnh báo chỉ có NORMAL, viết tiếp"
                    + " 'trẻ phát triển ổn định' rồi nêu số liệu (tăng bao nhiêu, trong khoảng chuẩn WHO); có cảnh báo khác"
                    + " thì không dùng cụm 'phát triển ổn định'. Không dùng 'khỏe mạnh', 'phát triển tốt'.",
            "- attentionPoints: mỗi cảnh báo có mã (trừ NORMAL) đúng một mục, giải thích kèm số liệu; chỉ dùng mã đã cho,"
                    + " không thêm cảnh báo mới; không có cảnh báo thì để mảng rỗng.",
            "- positives: tối đa 3 điểm tích cực có trong số liệu; không có thì để mảng rỗng.",
            "- followUps: chỉ dùng loại trong danh sách được phép, mỗi loại tối đa một mục.",
            "- limitations: một câu về giới hạn của dữ liệu (ít lần đo, khoảng thời gian ngắn) hoặc null.",
            "Mỗi mục tối đa 1 câu tiếng Việt, giọng trung tính, dễ hiểu với phụ huynh; z-score chỉ ghi trong ngoặc.",
            "Không chẩn đoán bệnh hay rối loạn phát triển, không khuyên điều trị hoặc dùng thuốc, không đoán nguyên nhân,"
                    + " không gợi ý đưa trẻ đi khám hay chuyển y tế, không nhắc tên trẻ.");
    private static final Map<HealthTrendFollowUpType, String> FOLLOW_UP_LABELS = Map.of(
            HealthTrendFollowUpType.RECHECK_NEXT_ROUND, "theo dõi ở kỳ cân đo sau",
            HealthTrendFollowUpType.TALK_TO_PARENT, "trao đổi với phụ huynh",
            HealthTrendFollowUpType.REMEASURE, "đo lại để xác nhận trong kỳ cân đo đang diễn ra");

    private final ChildAccessPolicy childAccessPolicy;
    private final ChildService childService;
    private final HealthRecords records;
    private final HealthCheckRules rules;
    private final HealthInterpretationRepository interpretationRepository;
    private final AccountService accountService;
    private final AiGateway aiGateway;
    private final ObjectMapper objectMapper;
    private final EnrollmentService enrollmentService;
    private final HealthNotifier notifier;

    @Override
    @Transactional
    public HealthTrendAnalysisResponse analyze(CurrentUser actor, Long childId, HealthTrendPeriod period) {
        String logPrefix =
                LOG_PREFIX + "|analyze|userId=" + actor.userId() + "|childId=" + childId + "|period=" + period;
        log.info("{}|START", logPrefix);
        try {
            checkCanView(actor, childId);
            // HLT-21 (user chốt 2026-12-10): chỉ GV của lớp bấm phân tích; HT, PHT chỉ xem
            if (!inCurrentClass(childId, classId -> rules.teaches(actor, classId))) {
                throw GlobalException.of(ApiCode.HEALTH_INTERPRETATION_ANALYZE_DENIED);
            }
            ChildBriefResponse child = brief(childId);
            HealthRecords.Snapshot s = records.load(List.of(childId));
            List<HealthMeasurementResponse> published =
                    records.views(s, s.results(childId), child.dateOfBirth(), child.gender(), false);
            // HLT-21: AI chỉ đọc lần đo trong khoảng đang chọn trên biểu đồ
            List<GrowthPoint> points =
                    HealthGrowth.within(HealthGrowth.points(published, child.gender()), period, rules.today());
            if (points.size() < 2) {
                log.info("{}|points={}|notEnoughData|END", logPrefix, points.size());
                return HealthTrendAnalysisResponse.notEnoughData(period);
            }
            List<TrendWarning> warnings = HealthGrowth.warnings(points);
            Set<HealthTrendFollowUpType> allowed =
                    HealthGrowth.allowedFollowUps(warnings, remeasurePossible(s, published, points.getLast(), childId));
            if (!aiGateway.isAvailable(AiTask.HEALTH_TREND)) {
                throw GlobalException.of(ApiCode.AI_SERVICE_UNAVAILABLE);
            }
            Duration deadline = aiGateway
                    .taskConfig(AiTask.HEALTH_TREND)
                    .map(AiProperties.TaskConfig::deadline)
                    .orElse(DEFAULT_DEADLINE);
            AiRawResult result;
            try {
                result = aiGateway.complete(new AiRequest(
                        AiTask.HEALTH_TREND,
                        PROMPT_VERSION,
                        SYSTEM_PROMPT,
                        userPrompt(child.gender(), period, points, warnings, allowed),
                        rules.now().plus(deadline)));
            } catch (AiClientException ex) {
                throw GlobalException.withCause(
                        ex.getReason() == AiErrorReason.TIMEOUT ? ApiCode.AI_TIMEOUT : ApiCode.AI_SERVICE_UNAVAILABLE,
                        ex);
            }
            HealthTrendContent content = HealthTrendContentRules.fromAi(result.content(), warnings, allowed)
                    .orElse(null);
            if (content == null) {
                log.warn("{}|blocked=invalidOutput", logPrefix);
                throw GlobalException.of(ApiCode.AI_SERVICE_UNAVAILABLE);
            }
            HealthInterpretation saved = interpretationRepository.save(HealthInterpretation.draft(
                    childId,
                    period,
                    HealthTrendContentRules.render(content),
                    objectMapper.writeValueAsString(content),
                    objectMapper.writeValueAsString(warnings),
                    objectMapper.writeValueAsString(
                            points.stream().map(GrowthPoint::measurementId).toList()),
                    result.model(),
                    actor.userId(),
                    rules.now()));
            HealthTrendAnalysisResponse response = toResponse(saved, false);
            log.info("{}|points={}|warnings={}|id={}|END", logPrefix, points.size(), warnings.size(), saved.getId());
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public HealthTrendAnalysisResponse latest(CurrentUser actor, Long childId) {
        String logPrefix = LOG_PREFIX + "|latest|userId=" + actor.userId() + "|childId=" + childId;
        log.info("{}|START", logPrefix);
        try {
            checkCanRead(actor, childId);
            HealthTrendAnalysisResponse response = interpretationRepository
                    .findFirstByChildIdOrderByGeneratedAtDescIdDesc(childId)
                    .map(i -> toResponse(i, stale(i)))
                    .orElse(null);
            log.info("{}|found={}|END", logPrefix, response != null);
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional
    public HealthTrendAnalysisResponse saveDraft(
            CurrentUser actor, Long childId, Long interpretationId, HealthTrendDraftRequest request) {
        String logPrefix =
                LOG_PREFIX + "|saveDraft|userId=" + actor.userId() + "|childId=" + childId + "|id=" + interpretationId;
        log.info("{}|START", logPrefix);
        try {
            checkCanView(actor, childId);
            // HLT-21 (user chốt 2026-12-11): mọi GV của lớp sửa và lưu nháp được; duyệt vẫn chỉ GV chủ nhiệm
            if (!inCurrentClass(childId, classId -> rules.teaches(actor, classId))) {
                throw GlobalException.of(ApiCode.HEALTH_INTERPRETATION_ANALYZE_DENIED);
            }
            HealthInterpretation interpretation = interpretationRepository
                    .findByIdAndChildId(interpretationId, childId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.HEALTH_INTERPRETATION_NOT_FOUND));
            if (!interpretation.isApproved()) {
                applyEdit(interpretation, request.content());
                interpretationRepository.save(interpretation);
            }
            HealthTrendAnalysisResponse response = toResponse(interpretation, stale(interpretation));
            log.info("{}|status={}|source={}|END", logPrefix, interpretation.getStatus(), interpretation.getSource());
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional
    public HealthTrendAnalysisResponse approve(
            CurrentUser actor, Long childId, Long interpretationId, HealthTrendApproveRequest request) {
        String logPrefix =
                LOG_PREFIX + "|approve|userId=" + actor.userId() + "|childId=" + childId + "|id=" + interpretationId;
        log.info("{}|START", logPrefix);
        try {
            checkCanView(actor, childId);
            // HLT-21 (user chốt 2026-12-10): chỉ GV chủ nhiệm lớp hiện tại của trẻ được duyệt
            if (!inCurrentClass(childId, classId -> rules.isHomeroom(actor, classId))) {
                throw GlobalException.of(ApiCode.HEALTH_INTERPRETATION_APPROVE_DENIED);
            }
            HealthInterpretation interpretation = interpretationRepository
                    .findByIdAndChildId(interpretationId, childId)
                    .orElseThrow(() -> GlobalException.of(ApiCode.HEALTH_INTERPRETATION_NOT_FOUND));
            if (!interpretation.isApproved()) {
                if (request != null && request.content() != null) {
                    applyEdit(interpretation, request.content());
                }
                interpretation.approve(actor.userId(), rules.now());
                interpretationRepository.save(interpretation);
                // HLT-21: chỉ lần duyệt bản nháp mới báo phụ huynh; bấm duyệt lại bản đã duyệt không gửi thêm
                HealthTrendContent approved = contentOf(interpretation);
                notifier.trendApproved(childId, approved == null ? null : approved.overview());
            }
            HealthTrendAnalysisResponse response = toResponse(interpretation, stale(interpretation));
            log.info("{}|source={}|END", logPrefix, interpretation.getSource());
            return response;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    /** Kiểm rồi ghi nội dung nhân sự sửa vào bản nháp; giống bản đang lưu thì giữ nguyên {@code source} (AI-02). */
    private void applyEdit(HealthInterpretation interpretation, HealthTrendContent content) {
        HealthTrendContent edited = HealthTrendContentRules.normalize(content);
        List<FieldErrorResponse> errors = HealthTrendContentRules.checkEdited(edited, warningsOf(interpretation));
        if (!errors.isEmpty()) {
            throw GlobalException.withFieldErrors(ApiCode.INVALID_REQUEST_DATA, errors);
        }
        if (!edited.equals(contentOf(interpretation))) {
            interpretation.editContent(objectMapper.writeValueAsString(edited), HealthTrendContentRules.render(edited));
        }
    }

    /** Cảnh báo đã duyệt đọc lại từ JSON lưu kèm (dùng chung cho màn phụ huynh). */
    List<TrendWarning> warningsOf(HealthInterpretation interpretation) {
        return objectMapper.readValue(interpretation.getWarnings(), new TypeReference<List<TrendWarning>>() {});
    }

    HealthTrendContent contentOf(HealthInterpretation interpretation) {
        return interpretation.getContent() == null
                ? null
                : objectMapper.readValue(interpretation.getContent(), HealthTrendContent.class);
    }

    /**
     * HLT-21: gợi ý đo lại chỉ khi lần đo mới nhất thuộc kỳ cân đo đang diễn ra (còn sửa được số đo — HLT-13) và chưa
     * bản giải thích nào gợi ý đo lại chính lần đo đó (đo lại vẫn thế thì không lặp câu thừa).
     */
    private boolean remeasurePossible(
            HealthRecords.Snapshot s, List<HealthMeasurementResponse> published, GrowthPoint latest, Long childId) {
        HealthMeasurementResponse measurement = published.stream()
                .filter(m -> m.id().equals(latest.measurementId()))
                .findFirst()
                .orElse(null);
        if (measurement == null || measurement.campaignKind() != HealthCheckKind.MEASUREMENT) {
            return false;
        }
        HealthCheckCampaign round = s.campaign(measurement.campaignId());
        if (round == null || round.statusOn(rules.today()) != HealthCheckStatus.IN_PROGRESS) {
            return false;
        }
        return interpretationRepository.findByChildIdOrderByGeneratedAtDescIdDesc(childId).stream()
                .noneMatch(i -> suggestedRemeasure(i, measurement.id()));
    }

    private boolean suggestedRemeasure(HealthInterpretation interpretation, Long measurementId) {
        HealthTrendContent content = contentOf(interpretation);
        if (content == null
                || content.followUps().stream().noneMatch(f -> f.type() == HealthTrendFollowUpType.REMEASURE)) {
            return false;
        }
        return objectMapper
                .readValue(interpretation.getMeasurementIds(), new TypeReference<List<Long>>() {})
                .contains(measurementId);
    }

    /** HLT-21: so lần đo dùng lúc phân tích với lần đo đã công bố hiện tại của trẻ trong cùng khoảng. */
    private boolean stale(HealthInterpretation interpretation) {
        ChildBriefResponse child = brief(interpretation.getChildId());
        HealthRecords.Snapshot s = records.load(List.of(interpretation.getChildId()));
        List<GrowthPoint> current = HealthGrowth.within(
                HealthGrowth.points(
                        records.views(
                                s, s.results(interpretation.getChildId()), child.dateOfBirth(), child.gender(), false),
                        child.gender()),
                interpretation.getPeriod(),
                rules.today());
        return HealthGrowth.stale(
                objectMapper.readValue(interpretation.getMeasurementIds(), new TypeReference<List<Long>>() {}),
                current);
    }

    private HealthTrendAnalysisResponse toResponse(HealthInterpretation i, boolean stale) {
        String approvedByName = i.getApprovedBy() == null
                ? null
                : accountService.findFullNames(Set.of(i.getApprovedBy())).get(i.getApprovedBy());
        return new HealthTrendAnalysisResponse(
                i.getId(),
                HealthTrendAnalysisResponse.OK,
                i.getPeriod(),
                !i.isApproved(),
                stale,
                i.getGeneratedAt(),
                i.getSummary(),
                contentOf(i),
                warningsOf(i),
                i.getSource(),
                i.getModel(),
                i.getApprovedBy(),
                approvedByName,
                i.getApprovedAt());
    }

    /**
     * AI-04: chỉ giới tính, tuổi tháng và số đo; không tên, ngày sinh, mã trẻ, không ngày đo (ngày đo cùng tuổi tháng suy
     * ra được tháng sinh) — câu cảnh báo đổi "ngày dd/MM/yyyy" thành tuổi tháng của lần đo đó.
     */
    static String userPrompt(
            Gender gender,
            HealthTrendPeriod period,
            List<GrowthPoint> points,
            List<TrendWarning> warnings,
            Set<HealthTrendFollowUpType> allowed) {
        Map<String, Integer> ageByDate = new HashMap<>();
        points.forEach(p -> ageByDate.put(DMY.format(p.date()), p.ageMonths()));
        StringBuilder sb = new StringBuilder();
        sb.append("Giới tính: ").append(gender == Gender.MALE ? "nam" : "nữ").append(".\n");
        sb.append("Khoảng phân tích: ").append(period.phrase()).append(".\n");
        sb.append("Các lần đo (cũ đến mới):\n");
        for (GrowthPoint p : points) {
            sb.append("- ")
                    .append(p.ageMonths())
                    .append(" tháng tuổi: chiều cao ")
                    .append(text(p.heightCm()))
                    .append(" cm, cân nặng ")
                    .append(text(p.weightKg()))
                    .append(" kg, BMI ")
                    .append(text(p.bmi()))
                    .append("; z-score cân nặng/tuổi ")
                    .append(text(p.weightForAgeZ()))
                    .append(", chiều cao/tuổi ")
                    .append(text(p.heightForAgeZ()))
                    .append(", BMI/tuổi ")
                    .append(text(p.bmiZScore()))
                    .append('\n');
        }
        GrowthPoint first = points.getFirst();
        GrowthPoint last = points.getLast();
        sb.append("Số lần đo: ")
                .append(points.size())
                .append("; từ ")
                .append(first.ageMonths())
                .append(" đến ")
                .append(last.ageMonths())
                .append(" tháng tuổi (")
                .append(last.ageMonths() - first.ageMonths())
                .append(" tháng).\n");
        sb.append("Cảnh báo đã tính từ số liệu (mã trong ngoặc vuông):\n");
        warnings.forEach(w -> sb.append("- [")
                .append(w.code())
                .append("] ")
                .append(MEASUREMENT_DATE.matcher(w.text()).replaceAll(match -> {
                    Integer age = ageByDate.get(match.group(1));
                    return age == null ? "trước đó" : "lúc " + age + " tháng tuổi";
                }))
                .append('\n'));
        sb.append("Loại gợi ý theo dõi được dùng:\n");
        allowed.stream()
                .sorted()
                .forEach(t -> sb.append("- ")
                        .append(t)
                        .append(": ")
                        .append(FOLLOW_UP_LABELS.get(t))
                        .append('\n'));
        return sb.toString();
    }

    private static String text(Object value) {
        return value == null ? "không có" : value.toString();
    }

    private boolean inCurrentClass(Long childId, Predicate<Long> allowed) {
        return enrollmentService.findActiveClassroomIds(childId, rules.today()).stream()
                .anyMatch(allowed);
    }

    private void checkCanView(CurrentUser actor, Long childId) {
        if (!childAccessPolicy.canViewChild(actor, childId)) {
            throw GlobalException.of(ApiCode.HEALTH_RECORD_ACCESS_DENIED);
        }
    }

    // AUTH-20 (2026-11-15): PHT xem sổ sức khỏe cả trường; phân tích/duyệt vẫn theo checkCanView
    private void checkCanRead(CurrentUser actor, Long childId) {
        if (!childAccessPolicy.canReadChild(actor, childId)) {
            throw GlobalException.of(ApiCode.HEALTH_RECORD_ACCESS_DENIED);
        }
    }

    private ChildBriefResponse brief(Long childId) {
        ChildBriefResponse child = childService.findChildBriefs(Set.of(childId)).get(childId);
        if (child == null) {
            throw GlobalException.of(ApiCode.CHILD_NOT_FOUND);
        }
        return child;
    }
}
