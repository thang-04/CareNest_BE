package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import java.time.LocalDate;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Nhánh của lớp (EDU-14): dòng của edu_branches thuộc một lịch nhánh (edu_branch_calendars). */
@Getter
@Entity
@DiscriminatorValue("C")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduClassBranch extends EduBranch {
    @Column(name = "calendar_id", insertable = true, updatable = false)
    private Long calendarId;

    @Column(name = "branch_key", updatable = false)
    private UUID branchKey;

    // EDU-111 (9): mỗi nhánh một ghi chú
    @Column(columnDefinition = "text")
    private String note;

    /** Mã chủ đề và mẫu nguồn bất biến sau khi lưu (validateBranchIdentity). */
    public static EduClassBranch create(
            EduPlan teamPlan,
            Long calendarId,
            UUID key,
            Long themeId,
            Long sourceTemplateId,
            String name,
            LocalDate start,
            LocalDate end,
            int order) {
        EduClassBranch b = new EduClassBranch();
        b.initializeOwner(teamPlan);
        b.calendarId = calendarId;
        b.branchKey = key;
        b.fill(themeId, sourceTemplateId, null, name, start, end, order);
        return b;
    }

    public void changeNote(String note) {
        this.note = note == null || note.isBlank() ? null : note;
    }

    public void edit(String name, LocalDate start, LocalDate end, int order) {
        fill(getThemeId(), getSourceTemplateId(), getLineageId(), name, start, end, order);
    }
}
