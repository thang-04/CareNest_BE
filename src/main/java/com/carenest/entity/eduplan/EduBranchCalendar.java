package com.carenest.entity.eduplan;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Lịch chủ đề nhánh của lớp (EDU-12). */
@Entity
@Table(name = "edu_branch_calendars")
public class EduBranchCalendar extends EduClassDoc {
    @Override
    public String getKind() {
        return BRANCH;
    }
}
