package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.*;
import com.carenest.utils.enums.EduPlanLevel;
import com.carenest.utils.enums.EduPlanStatus;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class EduPlanRepository {
    private final EduYearPlanRepository years;
    private final EduTeamPlanRepository teams;
    private final EduAnyPlanRepository all;

    private EduHeaderRepository<? extends EduPlan> forLevel(EduPlanLevel level) {
        return level == EduPlanLevel.SCHOOL_YEAR ? years : teams;
    }

    private static List<EduPlan> active(Collection<EduPlan> plans) {
        return plans.stream()
                .filter(p -> !p.isDisabled())
                .sorted(Comparator.comparing(EduPlan::getId))
                .toList();
    }

    public Optional<EduPlan> findById(Long id) {
        return all.findById(id).filter(p -> !p.isDisabled());
    }

    public boolean existsById(Long id) {
        return findById(id).isPresent();
    }

    public List<EduPlan> findAll() {
        return active(all.findAll());
    }

    public List<EduPlan> findAllById(Iterable<Long> ids) {
        return active(all.findAllById(ids));
    }

    public List<EduPlan> findAllBySchoolYearIdIn(Collection<Long> ids) {
        return active(all.findAllBySchoolYearIdIn(ids));
    }

    public boolean existsByPlanLevelAndSchoolYearIdAndAgeGroupId(EduPlanLevel level, Long year, Long age) {
        return forLevel(level).existsBySchoolYearIdAndAgeGroupIdAndDisabledFalse(year, age);
    }

    public boolean existsBySchoolYearIdAndAgeGroupId(Long year, Long age) {
        return teams.existsBySchoolYearIdAndAgeGroupId(year, age);
    }

    public List<EduPlan> findAllByPlanLevelAndSchoolYearIdAndAgeGroupIdOrderByVersionNoAsc(
            EduPlanLevel level, Long year, Long age) {
        return forLevel(level).findAllBySchoolYearIdAndAgeGroupIdOrderByVersionNoAsc(year, age).stream()
                .filter(p -> !p.isDisabled())
                .map(p -> (EduPlan) p)
                .toList();
    }

    public List<EduPlan> findAllBySchoolYearIdAndAgeGroupIdOrderByVersionNoAsc(Long year, Long age) {
        return findAllByPlanLevelAndSchoolYearIdAndAgeGroupIdOrderByVersionNoAsc(EduPlanLevel.TEAM, year, age);
    }

    public Optional<EduPlan> findByOwnerIdAndCreatedRequestId(Long owner, UUID request) {
        return all.findByOwnerIdAndCreatedRequestId(owner, request)
                .filter(p -> p.getPlanLevel() == EduPlanLevel.SCHOOL_YEAR || !p.isDisabled());
    }

    public boolean existsByCode(String code) {
        return all.existsByCode(code);
    }

    public Optional<EduPlan> findForUpdateById(Long id) {
        return all.findForUpdateById(id).filter(p -> !p.isDisabled());
    }

    public List<EduPlan> findAllByIdInForUpdateOrderByIdAsc(Collection<Long> ids) {
        return active(all.findAllByIdInForUpdateOrderByIdAsc(ids));
    }

    public List<EduPlan> findAllByStatusInForUpdateOrderByIdAsc(Collection<EduPlanStatus> statuses) {
        return active(all.findAllByStatusInForUpdateOrderByIdAsc(statuses));
    }

    public EduPlan save(EduPlan p) {
        return all.save(p);
    }

    public EduPlan saveAndFlush(EduPlan p) {
        return all.saveAndFlush(p);
    }

    public void flush() {
        all.flush();
    }

    public void delete(EduPlan p) {
        all.delete(p);
    }

    public Page<EduPlan> search(
            Long year,
            Long age,
            Collection<EduPlanStatus> statuses,
            Collection<Long> full,
            Collection<Long> approved,
            String keyword,
            Pageable pageable) {
        return search(EduPlanLevel.TEAM, year, age, statuses, full, approved, keyword, pageable);
    }

    public Page<EduPlan> search(
            EduPlanLevel level,
            Long year,
            Long age,
            Collection<EduPlanStatus> statuses,
            Collection<Long> full,
            Collection<Long> approved,
            String keyword,
            Pageable pageable) {
        return search(level, year, age, statuses, full, approved, keyword, false, pageable);
    }

    /** currentOnly: ẩn bản đã ban hành bị bản ban hành mới hơn thay thế (edu-list-paging, Tiền 25/11/2026). */
    public Page<EduPlan> search(
            EduPlanLevel level,
            Long year,
            Long age,
            Collection<EduPlanStatus> statuses,
            Collection<Long> full,
            Collection<Long> approved,
            String keyword,
            boolean currentOnly,
            Pageable pageable) {
        return forLevel(level)
                .search(year, age, statuses, full, approved, keyword, currentOnly, pageable)
                .map(p -> (EduPlan) p);
    }
}
