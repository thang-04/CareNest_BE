package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduSettings;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface EduSettingsRepository extends JpaRepository<EduSettings, Short> {

    @Query(
            value = "SELECT CAST(jsonb_strip_nulls(jsonb_build_object('config_reset', config_reset,"
                    + " 'day_template', day_template)) AS text) FROM edu_settings WHERE id = 1",
            nativeQuery = true)
    String readPlanDefaults();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from EduSettings s where s.id = 1")
    Optional<EduSettings> findForUpdate();

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select s from EduSettings s where s.id = 1")
    Optional<EduSettings> findForShare();
}
