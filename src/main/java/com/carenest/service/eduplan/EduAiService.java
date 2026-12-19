package com.carenest.service.eduplan;

import com.carenest.dto.eduplan.EduAiRequest;
import com.carenest.dto.eduplan.EduAiResponse;
import com.carenest.security.CurrentUser;
import java.util.List;

/** AI hỗ trợ soạn và kế hoạch giáo dục (EDU-95): chỉ trả nháp, không ghi DB. */
public interface EduAiService {
    EduAiResponse.LessonEdit suggestLessonEdit(CurrentUser currentUser, EduAiRequest.LessonEdit request);


    EduAiResponse.LessonSteps suggestLessonSteps(CurrentUser currentUser, EduAiRequest.LessonSteps request);

    List<EduAiResponse.Activity> suggestActivities(CurrentUser currentUser, EduAiRequest.Activities request);

    /** EDU-103: gợi ý gom nội dung vào chủ đề của kế hoạch tổ (người tick được ở bản đang soạn), không lưu. */
    EduAiResponse.ThemeContentMap matchThemeContents(
            CurrentUser currentUser, Long planId, EduAiRequest.ThemeContentMap request);

    /** EDU-103: ghi log số gợi ý / số giữ của một lần Áp dụng; không lưu DB. */
    void logFeedback(CurrentUser currentUser, EduAiRequest.Feedback request);

    /** EDU-115: nội dung thay thế (nháp) cho kế hoạch chủ đề của lớp; không ghi. */
    EduAiResponse.GoalContentMap rewriteClassContents(CurrentUser currentUser, EduAiRequest.ClassContents request);

    /** EDU-106 (mỗi mục tiêu tối đa 3 câu): goalId null ⇒ mọi mục tiêu chưa có nội dung; có ⇒ đúng mục tiêu đó. */
    EduAiResponse.GoalContentMap matchGoalContents(
            CurrentUser currentUser, Long planId, EduAiRequest.GoalContents request);
}
