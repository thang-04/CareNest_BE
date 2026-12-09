package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduClassDocRelease;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EduClassDocReleaseRepository extends JpaRepository<EduClassDocRelease, Long> {

    @org.springframework.data.jpa.repository.Query(
            "select r from EduClassDocRelease r where r.semesterPackageId in :ids or r.dayDossierId in :ids"
                    + " order by r.releasedAt asc, r.id asc")
    List<EduClassDocRelease> findAllByClassDocIdInOrderByReleasedAtAscIdAsc(
            @org.springframework.data.repository.query.Param("ids") Collection<Long> classDocIds);
}
