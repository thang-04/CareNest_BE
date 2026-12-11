package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduResourceAttachment;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EduResourceAttachmentRepository
        extends JpaRepository<EduResourceAttachment, Long>, EduResourceAttachmentStoring {
    @Override
    <S extends EduResourceAttachment> S save(S attachment);

    @Override
    <S extends EduResourceAttachment> S saveAndFlush(S attachment);

    @Override
    <S extends EduResourceAttachment> List<S> saveAll(Iterable<S> attachments);

    @Override
    <S extends EduResourceAttachment> List<S> saveAllAndFlush(Iterable<S> attachments);

    List<EduResourceAttachment> findAllByDayPlanIdOrderBySortOrderAscIdAsc(Long dayPlanId);

    Optional<EduResourceAttachment> findByIdAndDayPlanId(Long id, Long dayPlanId);

    boolean existsByDayPlanIdAndActivityKeyAndItemId(Long dayPlanId, String activityKey, Long itemId);

    long countByDayPlanIdAndActivityKey(Long dayPlanId, String activityKey);

    List<EduResourceAttachment> findAllByItemIdOrderByIdAsc(Long itemId);

    void deleteAllByItemId(Long itemId);

    List<EduResourceAttachment> findAllByDayPlanIdAndActivityKey(Long dayPlanId, String activityKey);

    @Query("select a.itemId, count(a) from EduResourceAttachment a where a.itemId in :itemIds group by a.itemId")
    List<Object[]> countByItemIds(@Param("itemIds") Collection<Long> itemIds);
}
