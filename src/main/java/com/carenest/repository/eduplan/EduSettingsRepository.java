package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduSettings;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface EduSettingsRepository extends JpaRepository<EduSettings, Short> {

    @Query(value = "SELECT CAST(jsonb_object_agg(key, value) AS text) FROM edu_plan_defaults", nativeQuery = true)
    String readPlanDefaults();

    // EDU-11: ngay trước khi đổi tên lĩnh vực, ghi tên đang dùng vào bản chụp của hồ sơ đã ban hành chưa có
    @Modifying
    @Query(
            value = "UPDATE edu_plan_documents SET print_snapshot ="
                    + " jsonb_set(print_snapshot, '{domainLabels}', CAST(:labels AS jsonb))"
                    + " WHERE jsonb_typeof(print_snapshot) = 'object'"
                    + " AND NOT jsonb_exists(print_snapshot, 'domainLabels')",
            nativeQuery = true)
    void freezeDomainLabels(String labels);

    // Bản ban hành còn giữ bản chụp của từng tài liệu con (dùng khi hủy phiên bản điều chỉnh)
    @Modifying
    @Query(
            value = "UPDATE edu_plan_documents SET print_snapshot = jsonb_set(print_snapshot, '{members}',"
                    + " (SELECT jsonb_agg(CASE WHEN jsonb_typeof(m -> 'printSnapshot') = 'object'"
                    + " AND NOT jsonb_exists(m -> 'printSnapshot', 'domainLabels')"
                    + " THEN jsonb_set(m, '{printSnapshot,domainLabels}', CAST(:labels AS jsonb)) ELSE m END)"
                    + " FROM jsonb_array_elements(print_snapshot -> 'members') m))"
                    + " WHERE doc_type = 'RELEASE' AND jsonb_typeof(print_snapshot -> 'members') = 'array'"
                    + " AND print_snapshot -> 'members' <> CAST('[]' AS jsonb)",
            nativeQuery = true)
    void freezeReleaseMemberDomainLabels(String labels);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from EduSettings s where s.id = 1")
    Optional<EduSettings> findForUpdate();

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select s from EduSettings s where s.id = 1")
    Optional<EduSettings> findForShare();
}
