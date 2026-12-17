package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Một lần kế hoạch giáo dục chủ đề / ngày của lớp được ban hành; giữ nội dung + chuỗi ký để xem lại bản cũ (spec 002
 * FR-018). D28: là dòng doc_type = RELEASE của edu_plan_documents, source_id = hồ sơ được ban hành.
 */
@Getter
@Entity
@Table(name = "edu_plan_documents")
@org.hibernate.annotations.SQLRestriction("doc_type = 'RELEASE'")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduClassDocRelease {

    @Id
    @jakarta.persistence.SequenceGenerator(
            name = "edu_release_id",
            sequenceName = "edu_class_doc_id_seq",
            allocationSize = 1)
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "edu_release_id")
    private Long id;

    @Column(name = "doc_type", nullable = false, updatable = false, length = 20)
    @lombok.Getter(AccessLevel.NONE)
    private String docType = "RELEASE";

    @Column(name = "code", nullable = false, updatable = false, length = 80)
    private String code;

    @Column(name = "status", nullable = false, updatable = false, length = 20)
    @lombok.Getter(AccessLevel.NONE)
    private String status = "APPROVED";

    @Column(name = "classroom_id", updatable = false)
    private Long classroomId;

    @Column(name = "team_plan_id", updatable = false)
    private Long teamPlanId;

    @Column(name = "theme_id", updatable = false)
    private Long themeId;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "semester_no", updatable = false)
    private Integer semesterNo;

    // Hồ sơ được ban hành (gói học kỳ hoặc hồ sơ giáo án ngày)
    @Column(name = "source_id", nullable = false, updatable = false)
    private Long sourceId;

    @org.hibernate.annotations.Formula(
            "(case when (select r.doc_type from edu_plan_documents r where r.id = source_id) = 'SEMESTER'"
                    + " then source_id end)")
    private Long semesterPackageId;

    @org.hibernate.annotations.Formula(
            "(case when (select r.doc_type from edu_plan_documents r where r.id = source_id) = 'DOSSIER'"
                    + " then source_id end)")
    private Long dayDossierId;

    // Cột int chung với kế hoạch năm/tổ; giữ kiểu Long cho API cũ
    @JdbcTypeCode(SqlTypes.INTEGER)
    @Column(name = "version_no", nullable = false, updatable = false)
    private Long dossierVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "print_snapshot", columnDefinition = "jsonb", nullable = false, updatable = false)
    private String printSnapshot;

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long approvedBy;

    @Column(name = "completed_at", nullable = false, updatable = false)
    private Instant releasedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    @lombok.Getter(AccessLevel.NONE)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, updatable = false)
    @lombok.Getter(AccessLevel.NONE)
    private Instant updatedAt;

    public static EduClassDocRelease create(
            EduClassDoc root, Long dossierVersion, String printSnapshot, Long approvedBy, Instant releasedAt) {
        EduClassDocRelease release = new EduClassDocRelease();
        if (root instanceof EduSemesterPackage) release.semesterPackageId = root.getId();
        else if (root instanceof EduDayDossier) release.dayDossierId = root.getId();
        else throw new IllegalArgumentException("kind=" + root.getKind());
        release.sourceId = root.getId();
        release.code = root.getDocKey() + "_v" + dossierVersion;
        release.classroomId = root.getClassroomId();
        release.teamPlanId = root.getYearPlanId();
        release.themeId = root.getThemeId();
        release.semesterNo = root.getSemesterNo();
        release.dossierVersion = dossierVersion;
        release.printSnapshot = printSnapshot;
        release.approvedBy = approvedBy;
        release.releasedAt = releasedAt;
        release.createdAt = releasedAt;
        release.updatedAt = releasedAt;
        return release;
    }

    public Long getClassDocId() {
        return sourceId;
    }
}
