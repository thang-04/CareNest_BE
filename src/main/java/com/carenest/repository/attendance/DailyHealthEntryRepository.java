package com.carenest.repository.attendance;

import com.carenest.entity.attendance.DailyHealthEntry;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface DailyHealthEntryRepository extends JpaRepository<DailyHealthEntry, Long> {

    @Query(
            value =
                    "SELECT 1 FROM pg_advisory_xact_lock(hashtextextended(concat('carenest:health:', CAST(:recordedBy AS text), ':', CAST(:requestId AS text)), 0))",
            nativeQuery = true)
    Integer lockRequest(Long recordedBy, String requestId);

    Optional<DailyHealthEntry> findByRecordedByAndRequestId(Long recordedBy, String requestId);

    // Khóa dòng: hai cô cùng đánh dấu thì người sau thấy dòng đã được đánh dấu
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM DailyHealthEntry e WHERE e.id = :id")
    Optional<DailyHealthEntry> findForUpdate(Long id);

    List<DailyHealthEntry> findByChildIdAndDateOrderByRecordedAtDescIdDesc(Long childId, LocalDate date);

    List<DailyHealthEntry> findByChildIdInAndDateBetweenOrderByRecordedAtDescIdDesc(
            Collection<Long> childIds, LocalDate from, LocalDate to);

    List<DailyHealthEntry> findByClassroomIdInAndDateOrderByRecordedAtDescIdDesc(
            Collection<Long> classroomIds, LocalDate date);
}
