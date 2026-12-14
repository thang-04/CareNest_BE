package com.carenest.entity.eduplan;

/**
 * Lịch chủ đề nhánh của lớp (EDU-12). D21/D28: không có trạng thái, không có dòng ở edu_plan_documents ⇒ không phải
 * entity; repository dựng từ edu_branches rồi ghép vào danh sách hồ sơ lớp để luồng chung xử lý như trước.
 */
public class EduBranchCalendar extends EduClassDoc {
    EduBranchCalendar() {}

    @Override
    public String getKind() {
        return BRANCH;
    }
}
