package com.carenest.service.eduplan.impl;

import com.carenest.dto.organization.SchoolYearDetailResponse;
import com.carenest.entity.eduplan.EduClassBranch;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduPlan;
import com.carenest.repository.eduplan.EduClassBranchRepository;
import com.carenest.repository.eduplan.EduClassDocRepository;
import com.carenest.repository.eduplan.EduPlanBranchTemplateRepository;
import com.carenest.repository.eduplan.EduPlanRepository;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.enums.EduPlanLevel;
import com.carenest.utils.enums.EduPlanStatus;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * BE:EDU-98: kế hoạch tổ ban hành ⇒ tạo sẵn gói học kỳ 1, 2 (Kế hoạch giáo dục chủ đề) cho mọi lớp của nhóm tuổi.
 * Hồ sơ chủ đề (Kế hoạch giáo dục ngày) không tạo sẵn: tạo khi gói học kỳ ban hành (Tiền 09/12/2026).
 * BE:EDU-14 (Tiền 10/12/2026): đồng thời chép chủ đề nhánh của tổ cho từng lớp.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EduClassRootSeeder {
    private static final String LOG_PREFIX = "[EduClassRootSeeder]";

    private final EduClassDocRepository classDocRepository;
    private final EduClassBranchRepository classBranchRepository;
    private final EduPlanBranchTemplateRepository templateRepository;
    private final EduPlanRepository planRepository;
    private final ClassroomService classroomService;
    private final SchoolYearService schoolYearService;
    private final StaffAssignmentService staffAssignmentService;
    private final Clock clock;

    /** Gọi trong giao dịch ban hành; kế hoạch không phải tổ hoặc chưa ban hành thì bỏ qua. */
    public int seed(EduPlan plan) {
        String prefix = LOG_PREFIX + "|seed|planId=" + plan.getId();
        log.info("{}|START", prefix);
        try {
            if (plan.getPlanLevel() != EduPlanLevel.TEAM || plan.getStatus() != EduPlanStatus.APPROVED) {
                log.info("{}|END|skipped", prefix);
                return 0;
            }
            SchoolYearDetailResponse year = schoolYearService
                    .findSchoolYearDetail(plan.getSchoolYearId())
                    .orElse(null);
            List<Long> classIds = classroomService.findYearClassrooms(plan.getSchoolYearId()).stream()
                    .filter(c -> Objects.equals(c.ageGroupId(), plan.getAgeGroupId()))
                    .map(c -> c.id())
                    .toList();
            // Người tạo tính là tác giả (luật không tự duyệt) ⇒ ghi GV phụ trách chính hiện hành như khi GV phụ trách
            // chính tự lưu lần đầu;
            // lớp chưa có GV phụ trách chính thì để lần lưu đầu tạo như trước
            Map<Long, Long> homerooms = classIds.isEmpty()
                    ? Map.of()
                    : staffAssignmentService.findHomeroomTeacherIds(classIds, LocalDate.now(clock));
            List<EduClassDoc> created = new ArrayList<>();
            for (Long classId : classIds) {
                Long homeroom = homerooms.get(classId);
                if (homeroom == null) continue;
                copyTeamBranches(classId, plan, homeroom);
                created.addAll(missingRoots(classId, plan, year, homeroom));
            }
            if (!created.isEmpty()) classDocRepository.saveAllAndFlush(created);
            log.info("{}|END|created={}", prefix, created.size());
            return created.size();
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", prefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    /** Tạo bù cho kế hoạch tổ đã ban hành trước đây: bản mới nhất của mỗi năm học / nhóm tuổi, năm còn mở. */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void backfill() {
        String prefix = LOG_PREFIX + "|backfill";
        log.info("{}|START", prefix);
        try {
            Map<String, EduPlan> latest = planRepository.findAll().stream()
                    .filter(p -> p.getPlanLevel() == EduPlanLevel.TEAM && p.getStatus() == EduPlanStatus.APPROVED)
                    .collect(Collectors.toMap(
                            p -> p.getSchoolYearId() + ":" + p.getAgeGroupId(),
                            p -> p,
                            (a, b) -> a.getVersionNo() >= b.getVersionNo() ? a : b));
            int created = latest.values().stream()
                    .sorted(Comparator.comparing(EduPlan::getId))
                    .filter(p -> yearOpen(schoolYearService
                            .findSchoolYearDetail(p.getSchoolYearId())
                            .orElse(null)))
                    .mapToInt(this::seed)
                    .sum();
            log.info("{}|END|plans={}|created={}", prefix, latest.size(), created);
        } catch (RuntimeException ex) {
            // Không chặn khởi động: lần ban hành sau hoặc lần lưu tài liệu lớp vẫn tạo hồ sơ còn thiếu
            log.warn("{}|ERROR|type={}", prefix, ex.getClass().getSimpleName(), ex);
        }
    }

    /** Chỉ chép cho lớp chưa có gì trên kế hoạch này, để không lấy lại nhánh giáo viên đã xóa. */
    void copyTeamBranches(Long classId, EduPlan plan, Long userId) {
        if (!classDocRepository
                .findAllByClassroomIdAndYearPlanId(classId, plan.getId())
                .isEmpty()) return;
        int order = 0;
        List<EduClassBranch> copies = new ArrayList<>();
        for (var t : templateRepository.findAllByYearPlanIdOrderBySortOrderAsc(plan.getId())) {
            if (t.getStartDate() == null || t.getEndDate() == null) continue;
            EduClassBranch copy = EduClassBranch.create(
                    plan,
                    classId,
                    UUID.randomUUID(),
                    t.getThemeId(),
                    t.getId(),
                    t.getName(),
                    t.getStartDate(),
                    t.getEndDate(),
                    order++);
            copy.stamp(userId, 1);
            copies.add(copy);
        }
        if (!copies.isEmpty()) classBranchRepository.saveAllAndFlush(copies);
    }

    /** EDU-98 (Tiền 09/12/2026): chỉ tạo sẵn gói học kỳ; hồ sơ chủ đề tạo khi gói học kỳ ban hành. */
    List<EduClassDoc> missingRoots(Long classId, EduPlan plan, SchoolYearDetailResponse year, Long userId) {
        Set<String> keys = classDocRepository.findAllByClassroomIdAndYearPlanId(classId, plan.getId()).stream()
                .map(EduClassDoc::getDocKey)
                .collect(Collectors.toSet());
        List<EduClassDoc> created = new ArrayList<>();
        // Cùng khóa với EduClassDocServiceImpl.ensureRoots để lần lưu sau không tạo trùng
        if (EduSemesters.configured(year))
            for (int no = 1; no <= 2; no++) {
                EduClassDoc semester = EduClassDoc.createSemester(classId, plan.getId(), no, userId);
                if (!keys.contains(semester.getDocKey())) created.add(semester);
            }
        return created;
    }

    private static boolean yearOpen(SchoolYearDetailResponse year) {
        return year != null && (year.status() == SchoolYearStatus.ACTIVE || year.preparing());
    }
}
