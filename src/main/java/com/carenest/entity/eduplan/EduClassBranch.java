package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Nhánh của lớp (EDU-14): dòng của edu_branches có classroom_id. */
@Getter
@Entity
@DiscriminatorValue("C")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduClassBranch extends EduBranch {
    @Column(name = "classroom_id", updatable = false)
    private Long classroomId;

    @Column(name = "branch_key", updatable = false)
    private UUID branchKey;

    // EDU-111 (9): mỗi nhánh một ghi chú
    @Column(columnDefinition = "text")
    private String note;

    @Column(name = "updated_by")
    private Long updatedBy;

    // Số lần lưu lịch nhánh của lớp; lớn nhất trong các nhánh = phiên bản chống ghi đè
    @Column(name = "lock_version", nullable = false)
    private long lockVersion;

    @org.hibernate.annotations.UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private java.time.Instant updatedAt;

    /** Mã chủ đề và mẫu nguồn bất biến sau khi lưu (validateBranchIdentity). */
    public static EduClassBranch create(
            EduPlan teamPlan,
            Long classroomId,
            UUID key,
            Long themeId,
            Long sourceTemplateId,
            String name,
            LocalDate start,
            LocalDate end,
            int order) {
        EduClassBranch b = new EduClassBranch();
        b.initializeOwner(teamPlan);
        b.classroomId = classroomId;
        b.branchKey = key;
        b.fill(themeId, sourceTemplateId, null, name, start, end, order);
        return b;
    }

    public void stamp(Long userId, long version) {
        this.updatedBy = userId;
        this.lockVersion = version;
    }

    public void changeNote(String note) {
        this.note = note == null || note.isBlank() ? null : note;
    }

    public void edit(String name, LocalDate start, LocalDate end, int order) {
        fill(getThemeId(), getSourceTemplateId(), getLineageId(), name, start, end, order);
    }
}
