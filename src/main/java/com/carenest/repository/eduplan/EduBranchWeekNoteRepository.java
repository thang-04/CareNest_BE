package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduBranchWeekNote;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EduBranchWeekNoteRepository extends JpaRepository<EduBranchWeekNote, EduBranchWeekNote.Key> {
    List<EduBranchWeekNote> findAllByBranchIdIn(Collection<Long> branchIds);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("delete from EduBranchWeekNote n where n.branchId in :ids")
    void deleteAllByBranchIds(@Param("ids") Collection<Long> ids);
}
