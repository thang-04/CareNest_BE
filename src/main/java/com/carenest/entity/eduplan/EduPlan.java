package com.carenest.entity.eduplan;

import com.carenest.utils.enums.EduPlanLevel;
import com.carenest.utils.enums.EduPlanStatus;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Kế hoạch giáo dục năm học của 1 nhóm tuổi (EDU-01); trạng thái chỉ đổi qua các method nghiệp vụ dưới đây. */
@Getter
@Entity
@Table(name = "edu_plans")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "plan_level", length = 20)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class EduPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "edu_plan_ids")
    @SequenceGenerator(name = "edu_plan_ids", sequenceName = "edu_plan_id_seq", allocationSize = 1)
    protected Long id;

    @Column(nullable = false, updatable = false, length = 30)
    protected String code;

    @Transient
    protected Long curriculumSourcePlanId;

    @Transient
    protected boolean legacyTeamWithoutSource;

    public void initializePlanSource(EduPlanLevel level, Long sourceId, boolean legacy) {
        if (level != getPlanLevel()) throw new IllegalArgumentException("Plan type cannot change");
        this.curriculumSourcePlanId = sourceId;
        this.legacyTeamWithoutSource = legacy;
    }

    public String sourceMode() {
        return getPlanLevel() == EduPlanLevel.SCHOOL_YEAR
                ? "ROOT"
                : curriculumSourcePlanId == null ? "LEGACY" : "INHERITED";
    }

    public String workflowKey() {
        return getPlanLevel().workflowKey();
    }

    @Column(name = "school_year_id", nullable = false, updatable = false)
    protected Long schoolYearId;

    @Column(name = "age_group_id", nullable = false, updatable = false)
    protected Long ageGroupId;

    // Spec 004: số phiên bản trong chuỗi (năm học, nhóm tuổi) và phiên bản được chép
    @Column(name = "version_no", nullable = false, updatable = false)
    protected int versionNo = 1;

    @Column(name = "source_plan_id", updatable = false)
    protected Long sourcePlanId;

    @Column(nullable = false, length = 150)
    protected String title;

    @Column(nullable = false, length = 500)
    protected String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    protected EduPlanStatus status;

    @Column(name = "disabled", nullable = false)
    protected boolean disabled = false;

    @Column(name = "owner_id", nullable = false, updatable = false)
    protected Long ownerId;

    @Column(name = "owner_title", length = 100)
    protected String ownerTitle;

    @Column(name = "sent_by")
    protected Long sentBy;

    @Column(name = "sent_at")
    protected Instant sentAt;

    @Column(name = "issued_by")
    protected Long issuedBy;

    @Column(name = "issued_at")
    protected Instant issuedAt;

    @Column(name = "content_revision", nullable = false)
    protected long contentRevision;

    @Column(name = "last_save_request_id")
    protected UUID lastSaveRequestId;

    @Column(name = "created_request_id", updatable = false)
    protected UUID createdRequestId;

    @Column(name = "review_round", nullable = false)
    protected int reviewRound = 0;

    // Lượt duyệt lưu bảng edu_plan_approvals; service vẫn đọc/ghi dạng JSON qua getApprovals/setApprovals
    @lombok.Getter(AccessLevel.NONE)
    @ElementCollection
    @CollectionTable(name = "edu_plan_approvals", joinColumns = @JoinColumn(name = "plan_id"))
    @OrderColumn(name = "sort_order")
    protected List<EduPlanApproval> approvalRows = new ArrayList<>();

    @Column(name = "applied_policy_revision")
    protected Long appliedPolicyRevision;

    // Bản chụp vai trò soạn/duyệt lúc hoàn tất (thay cột completion_policy JSON)
    @lombok.Getter(AccessLevel.NONE)
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "creator_roles", columnDefinition = "varchar(30)[]")
    protected String[] creatorRoles;

    @lombok.Getter(AccessLevel.NONE)
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "reviewer_roles", columnDefinition = "varchar(30)[]")
    protected String[] reviewerRoles;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "print_snapshot", columnDefinition = "jsonb")
    protected String printSnapshot;

    @Column(name = "published_by")
    protected Long publishedBy;

    @Column(name = "completion_mode", length = 50)
    protected String completionMode;

    @Column(name = "completed_at")
    protected Instant completedAt;

    @Column(name = "author_tracking_since", nullable = false)
    protected Instant authorTrackingSince;

    @Column(name = "author_coverage", nullable = false, length = 50)
    protected String authorCoverage = "COMPLETE";

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    protected Instant createdAt;

    // Gán tay mỗi lần lưu: sửa bảng con không làm Hibernate cập nhật dòng cha
    @Column(name = "updated_at", nullable = false)
    protected Instant updatedAt;

    public abstract EduPlanLevel getPlanLevel();

    private static final ObjectMapper JSON = new ObjectMapper();

    /** JSON mảng lượt duyệt {userId, name, roleKey, at, note, round} như dạng cũ của cột approvals. */
    public String getApprovals() {
        ArrayNode out = JSON.createArrayNode();
        for (EduPlanApproval a : approvalRows) {
            ObjectNode n = out.addObject();
            n.put("userId", a.getUserId());
            n.put("name", a.getApproverName());
            n.put("roleKey", a.getRoleKey());
            n.put("at", a.getApprovedAt() == null ? null : a.getApprovedAt().toString());
            n.put("note", a.getNote());
            n.put("round", a.getRound());
        }
        return JSON.writeValueAsString(out);
    }

    protected void setApprovals(String json) {
        approvalRows.clear();
        if (json == null || json.isBlank()) return;
        for (JsonNode n : JSON.readTree(json)) {
            String at = textOrNull(n.get("at"));
            approvalRows.add(new EduPlanApproval(
                    n.hasNonNull("userId") ? n.get("userId").asLong() : null,
                    textOrNull(n.get("name")),
                    textOrNull(n.get("roleKey")),
                    n.path("round").asInt(0),
                    textOrNull(n.get("note")),
                    at == null ? null : Instant.parse(at)));
        }
    }

    /** JSON {creators, reviewers} như dạng cũ của cột completion_policy; null khi chưa chụp. */
    public String getCompletionPolicy() {
        if (creatorRoles == null && reviewerRoles == null) return null;
        ObjectNode n = JSON.createObjectNode();
        ArrayNode creators = n.putArray("creators");
        if (creatorRoles != null) for (String r : creatorRoles) creators.add(r);
        ArrayNode reviewers = n.putArray("reviewers");
        if (reviewerRoles != null) for (String r : reviewerRoles) reviewers.add(r);
        return JSON.writeValueAsString(n);
    }

    protected void setCompletionPolicy(String json) {
        if (json == null || json.isBlank() || "null".equals(json.trim())) {
            creatorRoles = null;
            reviewerRoles = null;
            return;
        }
        JsonNode n = JSON.readTree(json);
        creatorRoles = roles(n.path("creators"));
        reviewerRoles = roles(n.path("reviewers"));
    }

    private static String[] roles(JsonNode arr) {
        List<String> out = new ArrayList<>();
        for (JsonNode r : arr) out.add(r.asText());
        return out.toArray(String[]::new);
    }

    private static String textOrNull(JsonNode n) {
        return n == null || n.isNull() ? null : n.asText();
    }

    public static EduPlan createDraft(
            String code,
            Long schoolYearId,
            Long ageGroupId,
            String title,
            String description,
            Long ownerId,
            String ownerTitle,
            Instant now) {
        return createDraft(
                EduPlanLevel.TEAM, code, schoolYearId, ageGroupId, title, description, ownerId, ownerTitle, now);
    }

    public static EduPlan createDraft(
            EduPlanLevel level,
            String code,
            Long schoolYearId,
            Long ageGroupId,
            String title,
            String description,
            Long ownerId,
            String ownerTitle,
            Instant now) {
        EduPlan plan = level == EduPlanLevel.SCHOOL_YEAR ? new EduYearPlan() : new EduTeamPlan();
        plan.code = code;
        plan.schoolYearId = schoolYearId;
        plan.ageGroupId = ageGroupId;
        plan.title = title;
        plan.description = description;
        plan.ownerId = ownerId;
        plan.ownerTitle = ownerTitle;
        plan.status = EduPlanStatus.DRAFT;
        plan.reviewRound = 0;
        plan.setApprovals("[]");
        plan.authorTrackingSince = now;
        plan.authorCoverage = "COMPLETE";
        plan.updatedAt = now;
        return plan;
    }

    /** Phiên bản n+1 chép từ bản đã ban hành; nội dung con do service chép, người tạo là owner (EDU-02). */
    public static EduPlan createVersion(EduPlan source, String code, Long ownerId, String ownerTitle, Instant now) {
        EduPlan plan = createDraft(
                source.getPlanLevel(),
                code,
                source.schoolYearId,
                source.ageGroupId,
                source.title,
                source.description,
                ownerId,
                ownerTitle,
                now);
        plan.versionNo = source.versionNo + 1;
        plan.sourcePlanId = source.id;
        plan.initializePlanSource(source.getPlanLevel(), source.curriculumSourcePlanId, source.legacyTeamWithoutSource);
        return plan;
    }

    public void initializeSave(UUID requestId) {
        this.createdRequestId = requestId;
        recordSave(requestId);
    }

    public void recordSave(UUID requestId) {
        this.lastSaveRequestId = requestId;
        this.contentRevision++;
    }

    public void updateInfo(String title, String description, Instant now) {
        this.title = title;
        this.description = description;
        this.updatedAt = now;
    }

    public EduPlanStatus publicStatus() {
        return status;
    }

    public boolean isDisabled() {
        return disabled;
    }

    public void markDisabled() {
        this.disabled = true;
    }

    public void markDisabled(Instant now) {
        this.disabled = true;
        this.updatedAt = now;
    }

    public void touch(Instant now) {
        this.updatedAt = now;
    }

    public void submit(Long userId, Instant now) {
        this.status = EduPlanStatus.REVIEW;
        this.sentBy = userId;
        this.sentAt = now;
        this.reviewRound++;
        setApprovals("[]");
        this.updatedAt = now;
    }

    public void advanceReview(String approvals, Instant now) {
        this.status = EduPlanStatus.REVIEW;
        setApprovals(approvals);
        this.updatedAt = now;
    }

    public void publish(
            Long publisherId,
            Long legacyIssuedBy,
            Instant legacyIssuedAt,
            String approvals,
            Long policyRevision,
            String completionPolicy,
            String printSnapshot,
            Instant now) {
        this.status = EduPlanStatus.APPROVED;
        this.publishedBy = publisherId;
        this.completedAt = now;
        this.completionMode = "HUMAN_APPROVAL";
        setApprovals(approvals);
        this.appliedPolicyRevision = policyRevision;
        setCompletionPolicy(completionPolicy);
        this.printSnapshot = printSnapshot;
        this.issuedBy = legacyIssuedBy;
        this.issuedAt = legacyIssuedAt;
        this.updatedAt = now;
    }

    public void publish(
            Long publisherId,
            String approvals,
            Long policyRevision,
            String completionPolicy,
            String printSnapshot,
            Instant now) {
        publish(publisherId, publisherId, now, approvals, policyRevision, completionPolicy, printSnapshot, now);
    }

    public void issue(Long userId, Instant now) {
        this.status = EduPlanStatus.APPROVED;
        this.issuedBy = userId;
        this.issuedAt = now;
        this.publishedBy = userId;
        this.completedAt = now;
        this.completionMode = "HUMAN_APPROVAL";
        this.updatedAt = now;
    }

    public void returnToDraft(Instant now) {
        this.status = EduPlanStatus.DRAFT;
        this.updatedAt = now;
    }

    public void projectLegacyIssuer(Long vicePrincipalId, Instant approvedAt) {
        this.issuedBy = vicePrincipalId;
        this.issuedAt = approvedAt;
    }

    public void updateWorkflowState(
            EduPlanStatus status,
            int reviewRound,
            String approvals,
            Long appliedPolicyRevision,
            String completionPolicy,
            String printSnapshot,
            Long publishedBy,
            String completionMode,
            Instant completedAt,
            Instant now) {
        this.status = status;
        this.reviewRound = reviewRound;
        setApprovals(approvals);
        this.appliedPolicyRevision = appliedPolicyRevision;
        setCompletionPolicy(completionPolicy);
        this.printSnapshot = printSnapshot;
        this.publishedBy = publishedBy;
        this.completionMode = completionMode;
        this.completedAt = completedAt;
        this.updatedAt = now;
    }

    public void backfillLegacySnapshot(String printSnapshot, String authorCoverage, Instant now) {
        if (this.printSnapshot == null || this.printSnapshot.isBlank()) {
            this.printSnapshot = printSnapshot;
        }
        if (this.authorCoverage == null) {
            this.authorCoverage = authorCoverage;
        }
        this.updatedAt = now;
    }
}
