package com.carenest.repository.child;

import com.carenest.entity.child.ChildGuardian;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChildGuardianRepository extends JpaRepository<ChildGuardian, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from ChildGuardian g where g.childId = :childId order by g.position")
    List<ChildGuardian> lockByChildId(@Param("childId") Long childId);

    List<ChildGuardian> findAllByChildIdOrderByPositionAsc(Long childId);

    // Liên kết tài khoản phụ huynh–trẻ = dòng có user_id (nguồn scope phụ huynh, AUTH-04)
    boolean existsByUserIdAndChildId(Long userId, Long childId);

    Optional<ChildGuardian> findByUserIdAndChildId(Long userId, Long childId);

    @Query("select g.childId from ChildGuardian g where g.userId = :userId order by g.childId")
    List<Long> findLinkedChildIds(@Param("userId") Long userId);

    @Query("select g from ChildGuardian g where g.childId = :childId and g.userId is not null"
            + " order by g.linkedAt, g.id")
    List<ChildGuardian> findLinkedOfChild(@Param("childId") Long childId);

    @Query("select g.childId, count(g) from ChildGuardian g where g.childId in :childIds and g.userId is not null"
            + " group by g.childId")
    List<Object[]> countLinkedByChildIds(@Param("childIds") Collection<Long> childIds);

    @Query("select g from ChildGuardian g where g.childId in :childIds and g.userId is not null"
            + " order by g.childId, g.linkedAt, g.id")
    List<ChildGuardian> findLinkedOfChildren(@Param("childIds") Collection<Long> childIds);

    @Query("select g from ChildGuardian g where exists (select owner.id from ChildGuardian owner"
            + " where owner.childId = g.childId and owner.userId = :userId) order by g.childId, g.position")
    List<ChildGuardian> findFamilyRows(@Param("userId") Long userId);

    /** Mọi dòng phụ huynh đã liên kết tài khoản (đồng bộ thông tin tài khoản, đổi SĐT được duyệt — AUTH-21). */
    List<ChildGuardian> findAllByUserId(Long userId);

    /** Phụ huynh trên mọi hồ sơ trẻ có SĐT hoặc CCCD trong danh sách (kiểm một người một tài khoản, AUTH-18). */
    @Query("select g from ChildGuardian g where g.phone in :phones or g.citizenId in :citizenIds order by g.id")
    List<ChildGuardian> findAllByPhoneOrCitizenId(
            @Param("phones") Collection<String> phones, @Param("citizenIds") Collection<String> citizenIds);

    /** Bản ghi phụ huynh của tài khoản (đã kích hoạt) hoặc cùng SĐT với tên đăng nhập (liên kết cũ), cũ nhất trước. */
    @Query("select g from ChildGuardian g where g.userId = :userId or g.phone = :phone order by g.id")
    List<ChildGuardian> findAllOfAccount(@Param("userId") Long userId, @Param("phone") String phone);

    /**
     * Trạng thái, tên đăng nhập của tài khoản và lần gửi SMS gần nhất của từng phụ huynh trên hồ sơ trẻ: chưa có liên kết
     * với trẻ ⇒ {@code accountStatus}, {@code username} null (Chưa kích hoạt). Chỉ đọc bảng tài khoản, không qua feature
     * account.
     */
    @Query(
            value =
                    "SELECT g.id AS guardianId, u.status AS accountStatus, u.username AS username, s.status AS smsStatus,"
                            + " CAST(EXTRACT(EPOCH FROM s.sent_at) * 1000 AS BIGINT) AS smsAtMillis"
                            + " FROM child_guardians g"
                            + " LEFT JOIN user_accounts u ON u.id = g.user_id"
                            + " LEFT JOIN LATERAL (SELECT p.status, p.sent_at FROM parent_sms_logs p WHERE p.user_id = g.user_id"
                            + " ORDER BY p.sent_at DESC, p.id DESC LIMIT 1) s ON TRUE"
                            + " WHERE g.child_id IN (:childIds)",
            nativeQuery = true)
    List<GuardianAccountRow> findAccountRows(@Param("childIds") Collection<Long> childIds);

    /** Phụ huynh trên hồ sơ của nhiều trẻ (danh sách trẻ), theo trẻ rồi vị trí. */
    List<ChildGuardian> findAllByChildIdInOrderByChildIdAscPositionAsc(Collection<Long> childIds);

    interface GuardianAccountRow {
        Long getGuardianId();

        String getAccountStatus();

        String getUsername();

        String getSmsStatus();

        Long getSmsAtMillis();
    }
}
