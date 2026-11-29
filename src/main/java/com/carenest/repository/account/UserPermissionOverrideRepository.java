package com.carenest.repository.account;

import com.carenest.entity.account.UserPermissionOverride;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserPermissionOverrideRepository extends JpaRepository<UserPermissionOverride, Long> {

    /** Mọi dòng của người, kể cả dòng đã hết hạn chờ dọn: chỉ dùng để ghi/dọn, không để tính quyền. */
    List<UserPermissionOverride> findByUserId(Long userId);

    /**
     * AUTH-30: dòng còn hiệu lực = thuộc năm đang hoạt động, hoặc năm sắp diễn ra đã tới ngày chuẩn bị (mặc định ngày
     * bắt đầu trừ 1 tháng, như {@code SchoolYear}), hoặc chưa gắn năm (hệ thống chưa có năm học nào).
     */
    @Query(
            nativeQuery = true,
            value =
                    """
            select g.* from permission_grants g
            where g.user_id = :userId
              and (g.school_year_id is null
                   or g.school_year_id in (
                       select y.id from school_years y
                       where y.status = 'ACTIVE'
                          or (y.status = 'PLANNED'
                              and coalesce(y.prep_date, y.start_date - interval '1 month') <= :today)))
            """)
    List<UserPermissionOverride> findEffectiveByUserId(@Param("userId") Long userId, @Param("today") LocalDate today);

    /** AUTH-30: dòng thuộc năm đã đóng, chờ ghi lịch sử và xoá. */
    @Query("""
            select o from UserPermissionOverride o
            where o.schoolYearId in (select y.id from SchoolYear y where y.status = com.carenest.utils.enums.SchoolYearStatus.CLOSED)
            order by o.schoolYearId, o.userId, o.id
            """)
    List<UserPermissionOverride> findExpired();

    @Query("""
            select o from UserPermissionOverride o
            where o.userId = :userId
              and o.schoolYearId in (select y.id from SchoolYear y where y.status = com.carenest.utils.enums.SchoolYearStatus.CLOSED)
            order by o.id
            """)
    List<UserPermissionOverride> findExpiredByUserId(@Param("userId") Long userId);
}
