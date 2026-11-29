package com.carenest.service.eduplan.impl;

import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduTheme;
import com.carenest.repository.eduplan.EduClassDocRepository;
import com.carenest.repository.eduplan.EduThemeRepository;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.SemesterUsageCheck;
import com.carenest.utils.enums.EduClassDocStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * EDU-76: hồ sơ kế hoạch học kỳ đã gửi duyệt hoặc đã ban hành gắn với khoảng ngày học kỳ (chủ đề thuộc kỳ theo ngày
 * bắt đầu, hạn là ngày bắt đầu kỳ) nên không đổi ngày làm chủ đề chuyển học kỳ hoặc dời hạn.
 */
@Component
@RequiredArgsConstructor
class EduSemesterPlanUsage implements SemesterUsageCheck {

    private final ClassroomService classroomService;
    private final EduClassDocRepository classDocRepository;
    private final EduThemeRepository themeRepository;
    private final ObjectMapper objectMapper;

    // Không khóa ngày theo kiểu "đã có dữ liệu": xét từng thay đổi ở semesterChangeConflict
    @Override
    public boolean usedBySemester(Long schoolYearId, LocalDate start, LocalDate end) {
        return false;
    }

    @Override
    public Optional<String> semesterChangeConflict(Long schoolYearId, SemesterDates before, SemesterDates after) {
        Map<Long, String> classNames = classroomService.findYearClassrooms(schoolYearId).stream()
                .collect(Collectors.toMap(ClassroomInfoResponse::id, ClassroomInfoResponse::name));
        if (classNames.isEmpty()) {
            return Optional.empty();
        }
        List<EduClassDoc> docs = classDocRepository.findAllByClassroomIdInOrderByIdAsc(classNames.keySet());
        for (EduClassDoc plan : docs) {
            if (!EduClassDoc.SEMESTER.equals(plan.getKind()) || !sent(plan) || plan.getSemesterNo() == null) {
                continue;
            }
            int no = plan.getSemesterNo();
            String className = classNames.get(plan.getClassroomId());
            Map<Long, LocalDate> classDates = classThemeStarts(docs, plan);
            for (EduTheme theme : themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(plan.getYearPlanId())) {
                LocalDate date = classDates.getOrDefault(theme.getId(), theme.getStartDate());
                int from = semesterOf(before, date);
                int to = semesterOf(after, date);
                if (from != to && (from == no || to == no)) {
                    return Optional.of("Chủ đề \"" + theme.getName() + "\" của " + className
                            + " sẽ chuyển học kỳ, trong khi kế hoạch học kỳ " + roman(no)
                            + " đã gửi duyệt hoặc đã ban hành");
                }
            }
            // Nêu chủ đề bị chuyển học kỳ trước vì cụ thể hơn việc dời hạn
            if (!start(before, no).equals(start(after, no))) {
                return Optional.of("Kế hoạch học kỳ " + roman(no) + " của " + className
                        + " đã gửi duyệt hoặc đã ban hành, không đổi được ngày bắt đầu học kỳ này");
            }
        }
        return Optional.empty();
    }

    // Bản đang điều chỉnh (nháp sau khi đã ban hành) vẫn còn hiệu lực bản cũ
    private static boolean sent(EduClassDoc doc) {
        return doc.getStatus() != EduClassDocStatus.DRAFT
                || (doc.getHistory() != null && doc.getHistory().contains("\"revise_future\""));
    }

    // Lịch chủ đề riêng của lớp (chủ đề nhánh) thay ngày của kế hoạch năm
    private Map<Long, LocalDate> classThemeStarts(List<EduClassDoc> docs, EduClassDoc plan) {
        return docs.stream()
                .filter(d -> EduClassDoc.BRANCH.equals(d.getKind())
                        && d.getClassroomId().equals(plan.getClassroomId())
                        && d.getYearPlanId().equals(plan.getYearPlanId())
                        && d.getContent() != null
                        && !d.getContent().isBlank())
                .flatMap(d -> objectMapper
                        .readTree(d.getContent())
                        .path("themeSchedules")
                        .valueStream())
                .filter(s -> s.hasNonNull("startDate"))
                .collect(Collectors.toMap(
                        s -> s.path("themeId").asLong(),
                        s -> LocalDate.parse(s.path("startDate").asString("")),
                        (first, second) -> first));
    }

    private static LocalDate start(SemesterDates dates, int no) {
        return no == 1 ? dates.semester1Start() : dates.semester2Start();
    }

    // Cùng cách xếp với EduSemesters: ngoài năm học = 0, giữa hai kỳ tính vào kỳ sau
    private static int semesterOf(SemesterDates dates, LocalDate date) {
        if (date == null || date.isBefore(dates.semester1Start()) || date.isAfter(dates.semester2End())) {
            return 0;
        }
        return date.isAfter(dates.semester1End()) ? 2 : 1;
    }

    private static String roman(int no) {
        return no == 1 ? "I" : "II";
    }
}
