package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduPlanEvent;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EduPlanEventRepository extends JpaRepository<EduPlanEvent, Long> {

    List<EduPlanEvent> findAllByYearPlanIdOrderByOccurredAtAscIdAsc(Long yearPlanId);

    // EDU-05: simulated dates may go backwards. Use insertion order for the review history.
    List<EduPlanEvent> findAllByYearPlanIdOrderByIdAsc(Long yearPlanId);

    @Query("""
            select e.yearPlanId, e.type from EduPlanEvent e
            where e.yearPlanId in :planIds and e.type in (com.carenest.utils.enums.EduPlanEventAction.SUBMIT, com.carenest.utils.enums.EduPlanEventAction.APPROVE,
                com.carenest.utils.enums.EduPlanEventAction.ISSUE, com.carenest.utils.enums.EduPlanEventAction.RETURN)
            order by e.id desc
            """)
    List<Object[]> findReviewTransitions(@Param("planIds") Collection<Long> planIds);

    // EDU-21 (Tiền 08/12/2026): người gửi, ngày gửi lấy từ lượt gửi gần nhất
    @Query("""
            select e from EduPlanEvent e
            where e.yearPlanId in :planIds and e.type = com.carenest.utils.enums.EduPlanEventAction.SUBMIT
            order by e.id desc
            """)
    List<EduPlanEvent> findSubmitsNewestFirst(@Param("planIds") Collection<Long> planIds);
}
