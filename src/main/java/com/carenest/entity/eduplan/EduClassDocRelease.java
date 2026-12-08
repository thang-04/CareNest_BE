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

/** Một lần kế hoạch giáo dục ngày của lớp được ban hành; giữ nội dung + chuỗi ký để xem lại bản cũ (spec 002 FR-018). */
@Getter
@Entity
@Table(name = "edu_class_doc_releases")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduClassDocRelease {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // V237: bản phát hành của gói học kỳ hoặc hồ sơ giáo án ngày (đúng một cột có giá trị)
    @Column(name = "semester_package_id", updatable = false)
    private Long semesterPackageId;

    @Column(name = "day_dossier_id", updatable = false)
    private Long dayDossierId;

    @Column(name = "dossier_version", nullable = false, updatable = false)
    private Long dossierVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "print_snapshot", columnDefinition = "jsonb", nullable = false, updatable = false)
    private String printSnapshot;

    @Column(name = "approved_by", nullable = false, updatable = false)
    private Long approvedBy;

    @Column(name = "released_at", nullable = false, updatable = false)
    private Instant releasedAt;

    public static EduClassDocRelease create(
            EduClassDoc root, Long dossierVersion, String printSnapshot, Long approvedBy, Instant releasedAt) {
        EduClassDocRelease release = new EduClassDocRelease();
        if (root instanceof EduSemesterPackage) release.semesterPackageId = root.getId();
        else if (root instanceof EduDayDossier) release.dayDossierId = root.getId();
        else throw new IllegalArgumentException("kind=" + root.getKind());
        release.dossierVersion = dossierVersion;
        release.printSnapshot = printSnapshot;
        release.approvedBy = approvedBy;
        release.releasedAt = releasedAt;
        return release;
    }

    public Long getClassDocId() {
        return semesterPackageId != null ? semesterPackageId : dayDossierId;
    }
}
