package com.carenest.entity.eduplan;

import com.carenest.utils.enums.EduPlanLevel;
import com.carenest.utils.enums.EduPlanStatus;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Kế hoạch giáo dục năm học của 1 nhóm tuổi (EDU-01); trạng thái chỉ đổi qua các method nghiệp vụ dưới đây. */
@Getter
@MappedSuperclass
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class EduPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "edu_plan_ids")
    @SequenceGenerator(name = "edu_plan_ids", sequenceName = "edu_class_doc_id_seq", allocationSize = 1)
    protected Long id;

    @Column(nullable = false, updatable = false, length = 30)
    protected String code;

    // Bảng chung edu_plan_documents (V269): loại hồ sơ YEAR/TEAM, gán ở lớp con
    @Column(name = "doc_type", nullable = false, updatable = false, length = 20)
    protected String docType;

    // Người thao tác cuối trên dòng chung: người soạn cuối, chưa có thì người tạo
    @Column(name = "updated_by", nullable = false)
    protected Long updatedBy;

    @jakarta.persistence.PrePersist
    @jakarta.persistence.PreUpdate
    void stampUpdatedBy() {
        updatedBy = lastAuthorId != null ? lastAuthorId : createdBy;
    }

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

    @Column(name = "source_id", updatable = false)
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

    // EDU-54 (Tiền 08/12/2026): người gửi/ban hành lấy từ sự kiện và approvals, không lưu cột riêng
    @Column(name = "created_by", nullable = false, updatable = false)
    protected Long createdBy;

    @Column(name = "lock_version", nullable = false)
    protected long contentRevision;

    @Column(name = "last_save_request_id")
    protected UUID lastSaveRequestId;

    @Column(name = "created_request_id", updatable = false)
    protected UUID createdRequestId;

    @Column(name = "review_round", nullable = false)
    protected int reviewRound = 0;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    protected String approvals = "[]";

    @Column(name = "applied_policy_revision")
    protected Long appliedPolicyRevision;

    // V268 bỏ cột completion_policy; giữ trong bộ nhớ cho luồng duyệt như khi còn view
    @Transient
    protected String completionPolicy;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "print_snapshot", columnDefinition = "jsonb")
    protected String printSnapshot;

    @Column(name = "completed_at")
    protected Instant completedAt;

    // EDU-54/EDU-21: người soạn cuối = người lưu nội dung gần nhất
    @Column(name = "last_author_id")
    protected Long lastAuthorId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    protected Instant createdAt;

    // Gán tay mỗi lần lưu: sửa bảng con không làm Hibernate cập nhật dòng cha
    @Column(name = "updated_at", nullable = false)
    protected Instant updatedAt;

    public abstract EduPlanLevel getPlanLevel();

    public static EduPlan createDraft(
            String code,
            Long schoolYearId,
            Long ageGroupId,
            String title,
            String description,
            Long createdBy,
            Instant now) {
        return createDraft(EduPlanLevel.TEAM, code, schoolYearId, ageGroupId, title, description, createdBy, now);
    }

    public static EduPlan createDraft(
            EduPlanLevel level,
            String code,
            Long schoolYearId,
            Long ageGroupId,
            String title,
            String description,
            Long createdBy,
            Instant now) {
        EduPlan plan = level == EduPlanLevel.SCHOOL_YEAR ? new EduYearPlan() : new EduTeamPlan();
        plan.code = code;
        plan.schoolYearId = schoolYearId;
        plan.ageGroupId = ageGroupId;
        plan.title = title;
        plan.description = description;
        plan.createdBy = createdBy;
        plan.status = EduPlanStatus.DRAFT;
        plan.reviewRound = 0;
        plan.approvals = "[]";
        plan.lastAuthorId = createdBy;
        plan.updatedAt = now;
        return plan;
    }

    /** Phiên bản n+1 chép từ bản đã ban hành; nội dung con do service chép, người tạo là người lập bản mới (EDU-02). */
    public static EduPlan createVersion(EduPlan source, String code, Long createdBy, Instant now) {
        EduPlan plan = createDraft(
                source.getPlanLevel(),
                code,
                source.schoolYearId,
                source.ageGroupId,
                source.title,
                source.description,
                createdBy,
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

    public void recordAuthor(Long userId) {
        this.lastAuthorId = userId;
    }

    public Long lastAuthorOrCreator() {
        return lastAuthorId != null ? lastAuthorId : createdBy;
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

    public void submit(Instant now) {
        this.status = EduPlanStatus.REVIEW;
        this.reviewRound++;
        this.approvals = "[]";
        this.updatedAt = now;
    }

    public void advanceReview(String approvals, Instant now) {
        this.status = EduPlanStatus.REVIEW;
        this.approvals = approvals != null ? approvals : "[]";
        this.updatedAt = now;
    }

    public void publish(
            String approvals, Long policyRevision, String completionPolicy, String printSnapshot, Instant now) {
        this.status = EduPlanStatus.APPROVED;
        this.completedAt = now;
        this.approvals = approvals != null ? approvals : "[]";
        this.appliedPolicyRevision = policyRevision;
        this.completionPolicy = completionPolicy;
        this.printSnapshot = printSnapshot;
        this.updatedAt = now;
    }

    public void issue(Instant now) {
        this.status = EduPlanStatus.APPROVED;
        this.completedAt = now;
        this.updatedAt = now;
    }

    public void returnToDraft(Instant now) {
        this.status = EduPlanStatus.DRAFT;
        this.updatedAt = now;
    }

    public void updateWorkflowState(
            EduPlanStatus status,
            int reviewRound,
            String approvals,
            Long appliedPolicyRevision,
            String completionPolicy,
            String printSnapshot,
            Instant completedAt,
            Instant now) {
        this.status = status;
        this.reviewRound = reviewRound;
        this.approvals = approvals != null ? approvals : "[]";
        this.appliedPolicyRevision = appliedPolicyRevision;
        this.completionPolicy = completionPolicy;
        this.printSnapshot = printSnapshot;
        this.completedAt = completedAt;
        this.updatedAt = now;
    }

    public void backfillLegacySnapshot(String printSnapshot, Instant now) {
        if (this.printSnapshot == null || this.printSnapshot.isBlank()) {
            this.printSnapshot = printSnapshot;
        }
        this.updatedAt = now;
    }
}
