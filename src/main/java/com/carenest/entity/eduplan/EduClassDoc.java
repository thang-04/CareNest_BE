package com.carenest.entity.eduplan;

import com.carenest.utils.enums.EduClassDocStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * Tài liệu kế hoạch của lớp (EDU-12). FEAT-185 phương án A (V256): mỗi loại một bảng riêng, lớp này chỉ gom cột
 * duyệt dùng chung; truy vấn qua lớp cha là UNION các bảng con nên không khóa dòng trực tiếp (xem
 * EduClassDocRepositoryImpl).
 */
@Getter
@Entity
@jakarta.persistence.Table(name = "edu_plan_documents")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@jakarta.persistence.DiscriminatorColumn(name = "doc_type", length = 20)
// D28: bảng chung có cả kế hoạch năm/tổ, bản ban hành, dòng ngày thứ Ba–Sáu và dòng tuần của hồ sơ ngày ⇒ chỉ lấy hồ sơ
// lớp
@org.hibernate.annotations.SQLRestriction(
        "doc_type in ('SEMESTER', 'DOSSIER', 'THEME', 'WEEK') and not (doc_type = 'WEEK' and code like '%\\_w')")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class EduClassDoc {
    public static final String BRANCH = "branch";
    public static final String THEME = "theme";
    public static final String WEEK = "week";
    // Spec 003: gốc kế hoạch giáo dục chủ đề, gốc kế hoạch giáo dục ngày, giáo án ngày (tách khỏi giáo án tuần)
    public static final String SEMESTER = "semester";
    public static final String DOSSIER = "dossier";
    public static final String DAY = "day";

    /** Loại chuỗi duyệt cấu hình: kế hoạch giáo dục chủ đề theo "chủ đề nhánh", còn lại theo "kế hoạch giáo dục ngày" (EDU-18, Q6). */
    public static String policyType(String kind) {
        return BRANCH.equals(kind) || SEMESTER.equals(kind) ? BRANCH : THEME;
    }

    public static final Map<String, Class<? extends EduClassDoc>> TYPES = Map.of(
            BRANCH, EduBranchCalendar.class,
            SEMESTER, EduSemesterPackage.class,
            THEME, EduThemePlan.class,
            DOSSIER, EduDayDossier.class,
            WEEK, EduWeekPlan.class,
            DAY, EduDayPlan.class);

    /** Gốc giữ trạng thái duyệt của cả gói/hồ sơ. */
    public static boolean isRoot(String kind) {
        return SEMESTER.equals(kind) || DOSSIER.equals(kind);
    }

    // Một sequence chung cho 6 bảng: id không trùng giữa các loại (API, liên kết dùng id)
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "edu_class_doc_id")
    @SequenceGenerator(name = "edu_class_doc_id", sequenceName = "edu_class_doc_id_seq", allocationSize = 1)
    private Long id;

    @Column(name = "code", nullable = false, length = 80)
    private String docKey;

    @Column(name = "classroom_id", nullable = false)
    private Long classroomId;

    @Column(name = "team_plan_id", nullable = false)
    private Long yearPlanId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EduClassDocStatus status;

    // Nội dung nằm ở bảng riêng của từng loại (kế hoạch chủ đề, tuần); gói học kỳ, hồ sơ ngày không có nội dung
    @jakarta.persistence.Transient
    private String content;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String approvals;

    // Lịch sử ở edu_plan_events: đọc qua hàm edu_history, repository ghi lại khi đổi (edu_save_history)
    @jakarta.persistence.Transient
    private String history;

    @org.hibernate.annotations.Formula("edu_history(id)")
    @JdbcTypeCode(SqlTypes.JSON)
    private String storedHistory;

    // Spec 004: bản chép từ tài liệu cùng lớp ở phiên bản kế hoạch năm cũ
    @Column(name = "source_id")
    private Long sourceDocId;

    // EDU-18: chuỗi role duyệt chụp lúc gửi; null = hồ sơ gửi trước khi có cột
    // V268 bỏ cột sign_chain; giữ trong bộ nhớ như khi còn view
    @jakarta.persistence.Transient
    private String signChain;

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    @Column(name = "updated_by", nullable = false)
    private Long updatedBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "lock_version", nullable = false)
    private Long version;

    @Column(name = "review_round", nullable = false)
    private int reviewRound = 0;

    @Column(name = "applied_policy_revision")
    private Long appliedPolicyRevision;

    @jakarta.persistence.Transient
    private String completionPolicy;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "print_snapshot", columnDefinition = "jsonb")
    private String printSnapshot;

    @Column(name = "completed_at")
    private Instant completedAt;

    // EDU-54/EDU-21: người soạn cuối = người lưu nội dung gần nhất (duyệt/trả lại không đổi)
    @Column(name = "last_author_id")
    private Long lastAuthorId;

    public static EduClassDoc create(
            String docKey,
            String kind,
            Long classroomId,
            Long yearPlanId,
            Long themeId,
            LocalDate weekStart,
            Long userId) {
        EduClassDoc doc =
                switch (kind) {
                    case BRANCH -> new EduBranchCalendar();
                    case SEMESTER -> new EduSemesterPackage();
                    case THEME -> new EduThemePlan(themeId);
                    case DOSSIER -> new EduDayDossier(themeId);
                    case WEEK -> new EduWeekPlan(themeId, weekStart);
                    case DAY -> new EduDayPlan(themeId, weekStart);
                    default -> throw new IllegalArgumentException("kind=" + kind);
                };
        doc.docKey = docKey;
        doc.classroomId = classroomId;
        doc.yearPlanId = yearPlanId;
        doc.status = EduClassDocStatus.DRAFT;
        doc.content = "{}";
        doc.storeContent("{}");
        doc.approvals = "[]";
        doc.history = "[]";
        doc.createdBy = userId;
        doc.updatedBy = userId;
        doc.reviewRound = 0;
        doc.lastAuthorId = userId;
        return doc;
    }

    public abstract String getKind();

    @jakarta.persistence.PostLoad
    void afterLoad() {
        history = storedHistory != null ? storedHistory : "[]";
        content = loadContent();
    }

    /** Nội dung đọc từ bảng riêng; loại không có bảng riêng trả "{}". */
    protected String loadContent() {
        return "{}";
    }

    /** Ghi nội dung sang trường ánh xạ bảng riêng (để Hibernate thấy thay đổi). */
    protected void storeContent(String value) {}

    /** Lịch sử đã đổi so với lần đọc/ghi gần nhất (repository ghi edu_plan_events). */
    public boolean historyChanged() {
        return !java.util.Objects.equals(
                history == null ? "[]" : history, storedHistory == null ? "[]" : storedHistory);
    }

    public void markHistorySaved() {
        storedHistory = history;
    }

    /** Giáo án tuần đọc từ view ghép ngày (chưa là entity, D28 bước 2c). */
    public static EduClassDoc dayPlan(
            Long id,
            String docKey,
            Long classroomId,
            Long yearPlanId,
            Long themeId,
            LocalDate weekStart,
            EduClassDocStatus status,
            String content,
            String approvals,
            String history,
            Long sourceDocId,
            int reviewRound,
            Long appliedPolicyRevision,
            String printSnapshot,
            Instant completedAt,
            Long createdBy,
            Long lastAuthorId,
            Long updatedBy,
            Instant createdAt,
            Instant updatedAt,
            Long version) {
        EduClassDoc doc = new EduDayPlan(themeId, weekStart);
        doc.id = id;
        doc.docKey = docKey;
        doc.classroomId = classroomId;
        doc.yearPlanId = yearPlanId;
        doc.status = status;
        doc.content = content;
        doc.approvals = approvals;
        doc.history = history;
        doc.storedHistory = history;
        doc.sourceDocId = sourceDocId;
        doc.reviewRound = reviewRound;
        doc.appliedPolicyRevision = appliedPolicyRevision;
        doc.printSnapshot = printSnapshot;
        doc.completedAt = completedAt;
        doc.createdBy = createdBy;
        doc.lastAuthorId = lastAuthorId;
        doc.updatedBy = updatedBy;
        doc.createdAt = createdAt;
        doc.updatedAt = updatedAt;
        doc.version = version;
        doc.storedState = doc.stateSignature();
        return doc;
    }

    /** Giáo án tuần (không phải entity): lưu xong thì nhận id, phiên bản mới. */
    public void acceptStored(Long id, Long version, Instant updatedAt) {
        this.id = id;
        this.version = version;
        if (updatedAt != null) this.updatedAt = updatedAt;
        this.storedHistory = history;
        this.storedState = stateSignature();
    }

    // Trạng thái lúc đọc/lưu gần nhất: không đổi thì repository không ghi (như Hibernate bỏ qua bản không bẩn)
    @jakarta.persistence.Transient
    private String storedState;

    public String stateSignature() {
        return String.join(
                "\u0001",
                String.valueOf(status),
                String.valueOf(content),
                String.valueOf(approvals),
                String.valueOf(history),
                String.valueOf(sourceDocId),
                String.valueOf(reviewRound),
                String.valueOf(appliedPolicyRevision),
                String.valueOf(printSnapshot),
                String.valueOf(completedAt),
                String.valueOf(lastAuthorId),
                String.valueOf(updatedBy),
                String.valueOf(updatedAt));
    }

    public boolean storedStateChanged() {
        return storedState == null || !storedState.equals(stateSignature());
    }

    /** Lịch nhánh lớp chỉ đọc (không phải entity): repository dựng từ nhánh và gói học kỳ của lớp. */
    public static EduClassDoc branchCalendar(
            Long id,
            String docKey,
            Long classroomId,
            Long yearPlanId,
            EduClassDocStatus status,
            Long createdBy,
            Long lastAuthorId,
            Long updatedBy,
            Instant createdAt,
            Instant updatedAt,
            Long version) {
        EduClassDoc doc = new EduBranchCalendar();
        doc.id = id;
        doc.docKey = docKey;
        doc.classroomId = classroomId;
        doc.yearPlanId = yearPlanId;
        doc.status = status;
        doc.content = "{}";
        doc.approvals = "[]";
        doc.history = "[]";
        doc.createdBy = createdBy;
        doc.lastAuthorId = lastAuthorId;
        doc.updatedBy = updatedBy;
        doc.createdAt = createdAt;
        doc.updatedAt = updatedAt;
        doc.version = version;
        return doc;
    }

    public Long getThemeId() {
        return null;
    }

    public LocalDate getWeekStart() {
        return null;
    }

    public Integer getSemesterNo() {
        return null;
    }

    public EduClassDocStatus publicStatus() {
        return this.status != null ? this.status : EduClassDocStatus.DRAFT;
    }

    public void submit(int reviewRound) {
        this.status = EduClassDocStatus.REVIEW;
        this.reviewRound = reviewRound;
        this.approvals = "[]";
    }

    public void advanceReview(String approvals, Instant now) {
        this.status = EduClassDocStatus.REVIEW;
        this.approvals = approvals != null ? approvals : "[]";
        this.updatedAt = now;
    }

    public void publish(
            Long userId,
            String approvals,
            Long appliedPolicyRevision,
            String completionPolicy,
            String printSnapshot,
            Instant completedAt) {
        this.status = EduClassDocStatus.APPROVED;
        this.approvals = approvals != null ? approvals : "[]";
        this.appliedPolicyRevision = appliedPolicyRevision;
        this.completionPolicy = completionPolicy;
        this.printSnapshot = printSnapshot;
        this.completedAt = completedAt;
        this.updatedBy = userId;
    }

    public void returnToDraft(String history, Long userId) {
        this.status = EduClassDocStatus.DRAFT;
        this.history = history != null ? history : "[]";
        this.updatedBy = userId;
    }

    public void changeContent(String content, Long userId) {
        this.content = content;
        storeContent(content);
        this.updatedBy = userId;
        this.lastAuthorId = userId;
    }

    public void recordAuthor(Long userId) {
        this.lastAuthorId = userId;
    }

    public Long lastAuthorOrCreator() {
        return lastAuthorId != null ? lastAuthorId : createdBy;
    }

    public static EduClassDoc createSemester(Long classroomId, Long yearPlanId, int semesterNo, Long userId) {
        EduClassDoc doc = create(
                "sp_" + classroomId + "_" + yearPlanId + "_" + semesterNo,
                SEMESTER,
                classroomId,
                yearPlanId,
                null,
                null,
                userId);
        ((EduSemesterPackage) doc).semesterNo = semesterNo;
        return doc;
    }

    public void changeHistory(String history, Long userId) {
        this.history = history;
        this.updatedBy = userId;
    }

    public void touchDossier(Instant now) {
        this.updatedAt = updatedAt == null || now.isAfter(updatedAt) ? now : updatedAt.plusNanos(1000);
    }

    public void changeStatus(EduClassDocStatus status, String approvals, String history, Long userId) {
        this.status = status;
        this.approvals = approvals;
        this.history = history;
        this.updatedBy = userId;
    }

    public void snapshotSignChain(String signChain) {
        this.signChain = signChain;
    }

    public void linkSource(Long sourceDocId) {
        this.sourceDocId = sourceDocId;
    }

    public void updateWorkflowState(
            EduClassDocStatus status,
            int reviewRound,
            String approvals,
            String history,
            Long appliedPolicyRevision,
            String completionPolicy,
            String printSnapshot,
            Instant completedAt,
            Long userId) {
        this.status = status;
        this.reviewRound = reviewRound;
        this.approvals = approvals != null ? approvals : "[]";
        this.history = history != null ? history : "[]";
        this.appliedPolicyRevision = appliedPolicyRevision;
        this.completionPolicy = completionPolicy;
        this.printSnapshot = printSnapshot;
        this.completedAt = completedAt;
        this.updatedBy = userId;
    }

    public void backfillLegacySnapshot(String printSnapshot, Long userId) {
        if (this.printSnapshot == null || this.printSnapshot.isBlank()) {
            this.printSnapshot = printSnapshot;
        }
        // Tạo bù lúc khởi động không có người sửa: giữ người sửa cũ (updated_by NOT NULL)
        if (userId != null) {
            this.updatedBy = userId;
        }
    }
}
