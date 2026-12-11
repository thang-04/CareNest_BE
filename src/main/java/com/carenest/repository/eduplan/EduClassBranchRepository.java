package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduClassBranch;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EduClassBranchRepository extends JpaRepository<EduClassBranch, Long> {
    List<EduClassBranch> findAllByClassroomIdAndTeamPlanIdOrderBySortOrderAscIdAsc(Long classroomId, Long teamPlanId);

    List<EduClassBranch> findAllByTeamPlanIdOrderBySortOrderAscIdAsc(Long teamPlanId);
}
