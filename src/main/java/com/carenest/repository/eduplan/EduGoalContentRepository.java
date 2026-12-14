package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduGoalContent;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface EduGoalContentRepository extends JpaRepository<EduGoalContent, Long> {

    @Query("""
            select c.id from EduGoalContent c, EduPlanGoal g, EduTeamPlan t
            where c.goalRowId = g.id and g.teamPlanId = t.id
              and t.schoolYearId = :schoolYearId and t.ageGroupId = :ageGroupId
              and c.id in :ids and c.lineageId is null
            """)
    List<Long> findTeamRoots(Long schoolYearId, Long ageGroupId, Collection<Long> ids);

    List<EduGoalContent> findAllByGoalRowIdInOrderBySortOrderAsc(Collection<Long> goalRowIds);
}
