package com.carenest.dto.eduplan;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/** Yêu cầu AI hỗ trợ soạn kế hoạch giáo dục (EDU-95); chỉ dữ liệu chương trình, không dữ liệu trẻ (AI-04). */
public final class EduAiRequest {
    private EduAiRequest() {}

    @Schema(name = "LessonEditRequest")
    public record LessonEdit(
            @NotNull @Min(1) Long classId,

            @NotNull @Pattern(regexp = "aims|prep|title|teacher|child|note")
            String field,

            @NotBlank @Size(max = 64000) String context,
            @NotNull @Size(max = 4000) String text,
            @NotNull @Min(0) Integer start,
            @NotNull @Min(0) Integer end,
            @Size(max = 500) String request) {}

    public record Theme(
            String id,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 500) String festivals,
            @NotNull @Size(min = 1, max = 10) List<@Valid Week> weeks) {}

    public record Week(@NotBlank String start, Integer no) {}

    /** EDU-95: dữ liệu tối thiểu của một hoạt động, không nhận tên lớp hoặc hồ sơ trẻ. */
    public record DayContext(
            @Size(max = 100) String ageGroup,
            @Size(max = 200) String theme,
            @Size(max = 200) String branch,

            @NotNull @Pattern(regexp = "short|normal|detailed")
            String detail,

            @Size(max = 500) String situation,
            @Size(max = 2000) String contents,
            @Size(max = 1500) String otherActivities,
            @Size(max = 3000) String existing,
            boolean fillOnly) {}

    /** Không có day: giữ hợp đồng gợi ý tiến trình cũ. */
    @Schema(name = "LessonStepsRequest")
    public record LessonSteps(
            @Size(max = 200) String subject,
            @Size(max = 10) List<@Size(max = 500) String> topics,
            @Size(max = 30) List<@Size(max = 500) String> goals,
            @Size(max = 200) String activity,
            @Size(max = 10) List<@Size(max = 200) String> steps,
            Long classId,
            @Size(max = 500) String request,
            @Valid DayContext day) {

        public LessonSteps(
                String subject,
                List<String> topics,
                List<String> goals,
                String activity,
                List<String> steps,
                Long classId,
                String request) {
            this(subject, topics, goals, activity, steps, classId, request, null);
        }

        public LessonSteps(String subject, List<String> topics, List<String> goals) {
            this(subject, topics, goals, null, null, null, null);
        }

        public LessonSteps(
                String subject, List<String> topics, List<String> goals, String activity, List<String> steps) {
            this(subject, topics, goals, activity, steps, null, null);
        }
    }

    /** EDU-114 (08/12/2026): {@code request} = ô "Yêu cầu cho AI" (tùy chọn); có thì cần {@code classId} để che tên trẻ. */
    public record Activities(
            @Size(max = 200) String themeName,
            @NotNull @Size(min = 1, max = 60) List<@Valid Goal> goals,
            Long classId,
            @Size(max = 500) String request) {
        public Activities(String themeName, List<Goal> goals) {
            this(themeName, goals, null, null);
        }
    }

    /** existing (EDU-114, 06/12/2026): tên hoạt động đã có của mục tiêu, để AI không đề xuất lại. */
    public record Goal(
            @NotBlank String id,
            Integer no,
            @Size(max = 1000) String text,
            @Size(max = 20) List<@Size(max = 1000) String> lines,
            @Size(max = 40) List<@Size(max = 300) String> existing) {

        public Goal(String id, Integer no, String text, List<String> lines) {
            this(id, no, text, lines, null);
        }
    }

    /** Sửa theo yêu cầu: một câu giáo viên gõ. */
    /**
     * EDU-106: goalId null ⇒ mọi mục tiêu chưa có nội dung; có ⇒ đúng mục tiêu đó, kể cả đã có nội dung. exclude: theo goalId,
     * các câu đã gợi ý trong lúc đang soạn, không gợi ý lại.
     */
    public record GoalContents(
            Long goalId, @Size(max = 200) Map<Long, @Size(max = 60) List<@Size(max = 1000) String>> exclude) {}

    /**
     * EDU-115: viết lại nội dung kế hoạch chủ đề. lines = các dòng đang có của mục tiêu; lineIndex null thì thay cả mục tiêu.
     * situation (tình hình lớp) để trống thì chọn lại theo luồng ghép.
     */
    public record ClassContents(
            @NotNull Long classId,
            @NotNull Long yearPlanId,
            @Size(max = 500) String situation,
            @NotNull @Size(min = 1, max = 60) List<@Valid ClassGoal> goals) {}

    public record ClassGoal(
            @NotNull Long id, @Size(max = 20) List<@Size(max = 1000) String> lines, Integer lineIndex) {}

    /** EDU-103: yêu cầu tổ trưởng gõ cho từng chủ đề (không bắt buộc); nội dung BE tự đọc từ kế hoạch. */
    @Schema(name = "EduAiThemeContentMapRequest")
    public record ThemeContentMap(@Size(max = 60) List<@Valid ThemeRequest> themes) {}

    @Schema(name = "EduAiThemeRequest")
    public record ThemeRequest(
            @NotNull Long themeId, @Size(max = 500) String request) {}

    /** EDU-103: số đếm mỗi lần Áp dụng, chỉ ghi log để theo dõi tỉ lệ giữ. */
    @Schema(name = "EduAiFeedbackRequest")
    public record Feedback(
            @NotBlank @Pattern(regexp = "TEAM|SCHOOL_YEAR") String kind,
            @NotNull @Min(0) Integer suggested,
            @NotNull @Min(0) Integer kept,
            @Min(0) Integer failedDomains,
            @Min(0) Long waitMs) {}
}
