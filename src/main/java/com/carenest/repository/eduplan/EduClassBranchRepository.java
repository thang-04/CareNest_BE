package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduClassBranch;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EduClassBranchRepository extends JpaRepository<EduClassBranch, Long> {
    List<EduClassBranch> findAllByCalendarIdOrderBySortOrderAscIdAsc(Long calendarId);

    List<EduClassBranch> findAllByTeamPlanIdOrderBySortOrderAscIdAsc(Long teamPlanId);

    List<EduClassBranch> findAllByCalendarIdInOrderBySortOrderAscIdAsc(Collection<Long> calendarIds);
}
