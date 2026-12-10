package com.carenest.service.eduplan;

import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduPlan;
import com.carenest.service.eduplan.impl.EduWorkflowPolicy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Service điều phối quy trình tạo/duyệt kế hoạch giáo dục (EDU-54).
 */
public interface EduWorkflowService {

    EduWorkflowPolicy.RolePolicy loadPolicy(String docType);

    Map<String, EduWorkflowPolicy.RolePolicy> loadAllPolicies();

    long getPolicyRevision();

    EduWorkflowPolicy.Evaluation evaluateYearPlan(EduPlan plan, LocalDate date);

    EduWorkflowPolicy.Evaluation evaluateClassDoc(EduClassDoc doc, Long ageGroupId, LocalDate date);

    Map<Long, EduWorkflowPolicy.Evaluation> evaluateClassDocs(java.util.Collection<EduClassDoc> docs, LocalDate date);

    Set<Long> getAuthorUserIdsForYearPlan(Long yearPlanId);

    Set<Long> getUnionAuthorUserIdsForDossier(EduClassDoc doc);

    Map<Long, Set<Long>> getUnionAuthorUserIdsForDossiers(java.util.Collection<EduClassDoc> docs);

    void reconcilePending(Long userId, Instant now);

    void activateLegacyPending(Instant now);

    Map<EduWorkflowPolicy.Role, Set<Long>> resolveActiveCandidates(
            EduWorkflowPolicy.RolePolicy policy, Long ageGroupId, Long schoolYearId, Long classroomId, LocalDate date);

    void validateClassDocVersion(EduClassDoc doc, Long expectedVersion, Long expectedRootVersion);

    com.carenest.dto.eduplan.EduWorkflowPolicyResponse getPolicy(com.carenest.security.CurrentUser currentUser);

    com.carenest.dto.eduplan.EduWorkflowPolicyResponse savePolicy(
            com.carenest.security.CurrentUser currentUser, com.carenest.dto.eduplan.EduWorkflowPolicyRequest request);

    /**
     * EDU-110: ghi policy (gộp với policy hiện có theo loại) khi khác, tăng revision, đối chiếu hồ sơ chờ. Người gọi
     * đã kiểm quyền và lấy khóa cài đặt trong cùng giao dịch. Trả true khi có ghi.
     */
    boolean applyPolicy(Map<String, EduWorkflowPolicy.RolePolicy> policies, Long actorUserId, Instant now);

    boolean hasReviewerPrecedence(
            com.carenest.security.CurrentUser user, String docType, Long ageGroupId, Long classroomId);

    boolean isAuthorEligible(com.carenest.security.CurrentUser user, String docType, Long ageGroupId, Long classroomId);

    /** Như trên trong đúng năm học (Tổ trưởng năm khác không tính); schoolYearId null ⇒ mọi năm. */
    boolean isAuthorEligible(
            com.carenest.security.CurrentUser user,
            String docType,
            Long schoolYearId,
            Long ageGroupId,
            Long classroomId);

    String buildPrintSnapshot(
            String docType,
            long revision,
            List<EduWorkflowPolicy.Approval> approvals,
            EduWorkflowPolicy.RolePolicy policy,
            Instant now);

    String buildPrintSnapshot(
            String docType,
            long revision,
            List<EduWorkflowPolicy.Approval> approvals,
            EduWorkflowPolicy.RolePolicy policy,
            Instant now,
            Set<Long> authorIds);

    String buildPrintSnapshot(String docType, long revision, EduWorkflowPolicy.Role completionRole, Instant now);

    List<EduWorkflowPolicy.Approval> parseApprovals(String approvalsJson);

    /** EDU-21 (Tiền 08/12/2026): người ban hành = người duyệt cuối của lượt đã ban hành, ngày = completedAt. */
    com.carenest.dto.eduplan.PlanActorResponse publisherOf(EduPlan plan);

    String serializeApprovals(List<EduWorkflowPolicy.Approval> approvals);

    com.carenest.dto.eduplan.EduReviewStateResponse toReviewStateResponse(
            Long policyRevision,
            int round,
            EduWorkflowPolicy.RolePolicy policy,
            EduWorkflowPolicy.Evaluation evaluation,
            String approvalsJson,
            Instant completedAt,
            String completionPolicyJson,
            String printSnapshotJson);
}
