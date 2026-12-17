package com.carenest.repository.organization;

import com.carenest.entity.organization.SchoolYear;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SchoolYearRepository extends JpaRepository<SchoolYear, Long> {

    // Khóa năm học khi đổi tổ trưởng: hai yêu cầu đồng thời không cùng tạo 2 tổ trưởng cho một nhóm tuổi
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select y from SchoolYear y where y.id = :id")
    Optional<SchoolYear> findForUpdate(@Param("id") Long id);

    List<SchoolYear> findAllByOrderByStartDateDesc();

    Optional<SchoolYear> findFirstByStatus(SchoolYearStatus status);

    Optional<SchoolYear> findFirstByStatusOrderByStartDateAsc(SchoolYearStatus status);

    @Query("select y from SchoolYear y where y.startDate <= :date and y.endDate >= :date")
    Optional<SchoolYear> findContaining(@Param("date") LocalDate date);

    boolean existsByName(String name);

    boolean existsByNameAndIdNot(String name, Long id);

    // Hai khoảng [start, end] giao nhau khi start1 <= end2 và start2 <= end1; excludeId = null khi tạo mới
    @Query("select y from SchoolYear y where y.startDate <= :endDate and y.endDate >= :startDate"
            + " and (:excludeId is null or y.id <> :excludeId) order by y.startDate")
    List<SchoolYear> findOverlapping(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("excludeId") Long excludeId);

    // Xóa năm chưa bắt đầu: phân công (theo lớp của năm hoặc gắn năm), xếp lớp, lớp
    @Modifying
    @Query(
            value = "delete from staff_assignments where school_year_id = :yearId"
                    + " or classroom_id in (select id from classrooms where school_year_id = :yearId)",
            nativeQuery = true)
    void deletePlannedYearAssignments(@Param("yearId") Long yearId);

    @Modifying
    @Query(value = "delete from class_placements where school_year_id = :yearId", nativeQuery = true)
    void deletePlannedYearPlacements(@Param("yearId") Long yearId);

    @Modifying
    @Query(value = "delete from classrooms where school_year_id = :yearId", nativeQuery = true)
    void deletePlannedYearClasses(@Param("yearId") Long yearId);

    // CFG-YR-02: năm kết thúc chốt mã và thứ tự nhóm tuổi của năm (năm còn mở đọc từ age_groups)
    @Modifying
    @Query(
            value = "update school_year_age_group_members m set code = g.code, sort_order = g.sort_order"
                    + " from age_groups g where g.id = m.age_group_id and m.school_year_id = :yearId",
            nativeQuery = true)
    void freezeAgeGroupOrder(@Param("yearId") Long yearId);

    @Query(
            value = "select room_id as roomId, campus_id as campusId, code, name, room_type as roomType, capacity,"
                    + " manager_user_id as managerUserId, status, note from school_year_room_members"
                    + " where school_year_id = :yearId order by campus_id, code",
            nativeQuery = true)
    List<RoomSnapshot> findRoomSnapshot(@Param("yearId") Long yearId);

    @Query(
            value = "select campus_id as campusId, code, name, short_name as shortName, address, phone,"
                    + " is_main as main, status from school_year_campus_members"
                    + " where school_year_id = :yearId order by campus_id",
            nativeQuery = true)
    List<CampusSnapshot> findCampusSnapshot(@Param("yearId") Long yearId);

    @Query(
            value = "select m.age_group_id as ageGroupId, coalesce(m.code, g.code) as code, m.name,"
                    + " m.short_name as shortName, coalesce(m.sort_order, g.sort_order) as sortOrder,"
                    + " m.age_from_months as ageFromMonths, m.age_to_months as ageToMonths, m.meal_sessions as mealSessions,"
                    + " m.max_class_size as maxClassSize, m.nutrition_note as nutritionNote"
                    + " from school_year_age_group_members m join age_groups g on g.id = m.age_group_id"
                    + " where m.school_year_id = :yearId order by sortOrder",
            nativeQuery = true)
    List<AgeGroupSnapshot> findAgeGroupSnapshot(@Param("yearId") Long yearId);

    interface RoomSnapshot {
        Long getRoomId();

        Long getCampusId();

        String getCode();

        String getName();

        String getRoomType();

        Short getCapacity();

        Long getManagerUserId();

        String getStatus();

        String getNote();
    }

    interface CampusSnapshot {
        Long getCampusId();

        String getCode();

        String getName();

        String getShortName();

        String getAddress();

        String getPhone();

        Boolean getMain();

        String getStatus();
    }

    interface AgeGroupSnapshot {
        Long getAgeGroupId();

        String getCode();

        String getName();

        String getShortName();

        Short getSortOrder();

        Short getAgeFromMonths();

        Short getAgeToMonths();

        String getMealSessions();

        Short getMaxClassSize();

        String getNutritionNote();
    }
}
