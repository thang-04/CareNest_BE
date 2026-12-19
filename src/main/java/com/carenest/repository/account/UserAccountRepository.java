package com.carenest.repository.account;

import com.carenest.entity.account.UserAccount;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.UserStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long>, JpaSpecificationExecutor<UserAccount> {

    @Modifying
    @Query(
            "update UserAccount u set u.citizenId = :citizenId where u.id = :userId and (u.citizenId is null or u.citizenId = :citizenId)")
    int claimCitizenId(@Param("userId") Long userId, @Param("citizenId") String citizenId);

    Optional<UserAccount> findByKeycloakUserId(String keycloakUserId);

    boolean existsByUsername(String username);

    Optional<UserAccount> findByUsername(String username);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            value = "UPDATE user_accounts SET primary_role = :role, updated_at = now() WHERE id = :id",
            nativeQuery = true)
    int updatePrimaryRole(@Param("id") Long id, @Param("role") String role);

    /**
     * Đổi tên đăng nhập (cột không updatable trên entity); chỉ khi tên cũ còn đúng — trả 0 nếu đã đổi theo đường khác.
     * Tên mới là SĐT ⇒ SĐT liên hệ đổi theo.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            value = "UPDATE user_accounts SET username = :newUsername,"
                    + " phone = CASE WHEN CAST(:newUsername AS varchar) ~ '^0[0-9]{9}$' THEN :newUsername ELSE phone END,"
                    + " updated_at = now()"
                    + " WHERE id = :id AND username = :oldUsername",
            nativeQuery = true)
    int updateUsername(
            @Param("id") Long id, @Param("oldUsername") String oldUsername, @Param("newUsername") String newUsername);

    /** Mốc đổi mật khẩu (cột không updatable trên entity); không clear context để entity caller đang giữ vẫn dùng được. */
    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE user_accounts SET password_changed_at = :at WHERE id = :id", nativeQuery = true)
    int markPasswordChanged(@Param("id") Long id, @Param("at") java.time.Instant at);

    java.util.List<UserAccount> findByEmailIgnoreCase(String email);

    // CCCD phụ huynh là khóa nhận diện (AUTH-18, UNIQUE ở V63)
    Optional<UserAccount> findByCitizenId(String citizenId);

    List<UserAccount> findAllByCitizenIdIn(Collection<String> citizenIds);

    List<UserAccount> findAllByUsernameIn(Collection<String> usernames);

    List<UserAccount> findAllByPrimaryRoleAndStatusOrderByFullNameAsc(CareNestRole primaryRole, UserStatus status);

    long countByPrimaryRoleAndStatus(CareNestRole primaryRole, UserStatus status);

    /** L-15: ghi lần gửi SMS tài khoản gần nhất; gọi sau khi giao dịch tạo/sửa tài khoản đã commit nên tự mở giao dịch. */
    @Transactional
    @Modifying
    @Query(
            value = "UPDATE user_accounts SET last_sms_status = :status, last_sms_at = :sentAt WHERE id = :userId",
            nativeQuery = true)
    int recordLastSms(@Param("userId") Long userId, @Param("status") String status, @Param("sentAt") Instant sentAt);
}
