package com.carenest.repository.meals;

import com.carenest.entity.meals.AgeGroupMealConfig;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgeGroupMealConfigRepository extends JpaRepository<AgeGroupMealConfig, Long> {

    @org.springframework.data.jpa.repository.Query(
            value = "select id from age_groups where nutrition_enabled = false",
            nativeQuery = true)
    java.util.Set<Long> findDisabledNutritionGroupIds();

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(
            value = "update age_groups set nutrition_enabled = :enabled where id = :id",
            nativeQuery = true)
    void setNutritionGroupEnabled(
            @org.springframework.data.repository.query.Param("id") Long id,
            @org.springframework.data.repository.query.Param("enabled") boolean enabled);

    List<AgeGroupMealConfig> findByEffectiveFromLessThanEqualOrderByEffectiveFromDesc(LocalDate date);

    List<AgeGroupMealConfig> findByAgeGroupIdOrderByEffectiveFromDesc(Long ageGroupId);

    boolean existsByAgeGroupId(Long ageGroupId);

    Optional<AgeGroupMealConfig> findByAgeGroupIdAndEffectiveFrom(Long ageGroupId, LocalDate effectiveFrom);

    boolean existsByAgeGroupIdAndEffectiveFrom(Long ageGroupId, LocalDate effectiveFrom);

    boolean existsByAgeGroupIdAndEffectiveFromAndIdNot(Long ageGroupId, LocalDate effectiveFrom, Long id);
}
