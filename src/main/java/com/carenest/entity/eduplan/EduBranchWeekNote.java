package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Ghi chú của một tuần học trong nhánh của lớp; khóa là chỉ số tuần trong nhánh (0, 1, …). */
@Getter
@Entity
@Table(name = "edu_branch_week_notes")
@IdClass(EduBranchWeekNote.Key.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EduBranchWeekNote {
    @Id
    @Column(name = "branch_id")
    private Long branchId;

    @Id
    @Column(name = "week_offset")
    private Short weekOffset;

    @Column(nullable = false, columnDefinition = "text")
    private String note;

    public static EduBranchWeekNote of(Long branchId, int weekOffset, String note) {
        EduBranchWeekNote n = new EduBranchWeekNote();
        n.branchId = branchId;
        n.weekOffset = (short) weekOffset;
        n.note = note;
        return n;
    }

    public record Key(Long branchId, Short weekOffset) implements Serializable {}
}
