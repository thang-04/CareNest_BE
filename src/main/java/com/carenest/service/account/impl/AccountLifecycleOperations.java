package com.carenest.service.account.impl;

import com.carenest.entity.account.UserAccount;
import com.carenest.exception.GlobalException;
import com.carenest.integration.keycloak.IdentityProviderClient;
import com.carenest.integration.keycloak.IdentityProviderException;
import com.carenest.integration.keycloak.NewIdentityUser;
import com.carenest.repository.account.UserAccountRepository;
import com.carenest.service.account.AuthStateStore;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.IdentityProviderErrorReason;
import com.carenest.utils.enums.UserStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Thao tác vòng đời tài khoản dùng chung cho nhân sự và phụ huynh: ghi cả Keycloak lẫn PostgreSQL nhưng không có
 * transaction chung ⇒ bù trừ (ADR-0011). Đổi số đăng nhập giữ khóa duyệt trong lúc cập nhật danh tính để tuần tự hóa các quyết định.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class AccountLifecycleOperations {

    private final UserAccountRepository userAccountRepository;
    private final IdentityProviderClient identityProviderClient;
    private final AuthStateStore authState;
    private final TransactionTemplate transactionTemplate;

    /**
     * Tạo user Keycloak + realm role, rồi chạy {@code persist(keycloakUserId)} trong một transaction DB. Mọi lỗi sau
     * khi đã tạo user Keycloak (kể cả DB mất kết nối) đều xóa user đó, không để user mồ côi.
     */
    <T> T createIdentity(String logPrefix, NewIdentityUser user, CareNestRole role, Function<String, T> persist) {
        String keycloakUserId;
        try {
            keycloakUserId = identityProviderClient.createUser(user);
        } catch (IdentityProviderException ex) {
            throw toGlobalException(ex);
        }
        try {
            identityProviderClient.assignRealmRole(keycloakUserId, role.name());
            return transactionTemplate.execute(status -> persist.apply(keycloakUserId));
        } catch (RuntimeException ex) {
            deleteIdentityQuietly(logPrefix, keycloakUserId);
            if (ex instanceof IdentityProviderException idpEx) {
                throw toGlobalException(idpEx);
            }
            if (ex instanceof DataIntegrityViolationException) {
                throw GlobalException.withCause(ApiCode.ACCOUNT_EXISTS, ex);
            }
            throw ex;
        }
    }

    /**
     * Như {@link #createIdentity} cho nhiều user một lần (lưu form tiếp nhận tạo tài khoản cho cả nhà, AUTH-20): tạo lần
     * lượt user Keycloak + realm role, rồi chạy {@code persist(keycloakUserIds)} (cùng thứ tự {@code users}) trong một
     * transaction DB. Lỗi ở bất kỳ bước nào ⇒ xóa mọi user Keycloak đã tạo. {@code users} rỗng ⇒ chỉ chạy persist.
     */
    <T> T createIdentities(
            String logPrefix, List<NewIdentityUser> users, CareNestRole role, Function<List<String>, T> persist) {
        List<String> created = new ArrayList<>();
        try {
            for (NewIdentityUser user : users) {
                String keycloakUserId = identityProviderClient.createUser(user);
                created.add(keycloakUserId);
                identityProviderClient.assignRealmRole(keycloakUserId, role.name());
            }
            List<String> keycloakUserIds = List.copyOf(created);
            return transactionTemplate.execute(status -> persist.apply(keycloakUserIds));
        } catch (RuntimeException ex) {
            created.forEach(keycloakUserId -> deleteIdentityQuietly(logPrefix, keycloakUserId));
            if (ex instanceof IdentityProviderException idpEx) {
                throw toGlobalException(idpEx);
            }
            if (ex instanceof DataIntegrityViolationException) {
                throw GlobalException.withCause(ApiCode.ACCOUNT_EXISTS, ex);
            }
            throw ex;
        }
    }

    /**
     * Thêm realm role (nếu chưa có) rồi ghi DB trong một transaction. DB lỗi ⇒ gỡ role vừa thêm, không để tài khoản
     * mang role nhân sự/phụ huynh mà DB không biết (API thu hồi dựa trên DB nên không gỡ được role mồ côi).
     */
    <T> T addRealmRole(String logPrefix, UserAccount account, CareNestRole role, Supplier<T> persist) {
        boolean granted;
        try {
            granted = !identityProviderClient
                    .getRealmRoleNames(account.getKeycloakUserId())
                    .contains(role.name());
            if (granted) identityProviderClient.assignRealmRole(account.getKeycloakUserId(), role.name());
        } catch (IdentityProviderException ex) {
            throw toGlobalException(ex);
        }
        try {
            return transactionTemplate.execute(status -> persist.get());
        } catch (RuntimeException ex) {
            if (granted) removeRealmRoleQuietly(logPrefix, account, role);
            throw ex;
        }
    }

    /**
     * Gỡ realm role trước rồi mới ghi DB: DB lỗi thì gọi lại vẫn chạy (gỡ role là idempotent), còn token mới không
     * mang role đã gỡ. Sau cùng hủy mọi phiên để token cũ còn role không dùng tiếp được.
     */
    void revokeRealmRole(String logPrefix, UserAccount account, CareNestRole role, Runnable persist) {
        try {
            identityProviderClient.removeRealmRole(account.getKeycloakUserId(), role.name());
        } catch (IdentityProviderException ex) {
            throw toGlobalException(ex);
        }
        transactionTemplate.executeWithoutResult(status -> persist.run());
        authState.revokeAccountAuth(account.getId());
        try {
            identityProviderClient.logoutUser(account.getKeycloakUserId());
        } catch (IdentityProviderException ex) {
            // DB đã ghi, role đã gỡ: refresh token Keycloak cấp lại token không còn role đó nên chỉ log, không báo lỗi
            log.error("{}|identityProviderLogoutFailed", logPrefix, ex);
        }
    }

    /**
     * Đổi role nhân sự (AUTH-25): thêm role mới → gỡ role cũ → ghi DB. Bước nào lỗi thì trả Keycloak về như trước
     * (không gọi HTTP trong transaction). Xong thì hủy mọi phiên để token cũ mang role cũ không dùng tiếp được.
     */
    <T> T replaceRealmRole(
            String logPrefix, UserAccount account, CareNestRole oldRole, CareNestRole newRole, Supplier<T> persist) {
        String keycloakUserId = account.getKeycloakUserId();
        boolean granted;
        try {
            granted = !identityProviderClient.getRealmRoleNames(keycloakUserId).contains(newRole.name());
            if (granted) identityProviderClient.assignRealmRole(keycloakUserId, newRole.name());
        } catch (IdentityProviderException ex) {
            throw toGlobalException(ex);
        }
        try {
            identityProviderClient.removeRealmRole(keycloakUserId, oldRole.name());
        } catch (IdentityProviderException ex) {
            if (granted) removeRealmRoleQuietly(logPrefix, account, newRole);
            throw toGlobalException(ex);
        }
        T result;
        try {
            result = transactionTemplate.execute(status -> persist.get());
        } catch (RuntimeException ex) {
            assignRealmRoleQuietly(logPrefix, account, oldRole);
            if (granted) removeRealmRoleQuietly(logPrefix, account, newRole);
            throw ex;
        }
        authState.revokeAccountAuth(account.getId());
        try {
            identityProviderClient.logoutUser(keycloakUserId);
        } catch (IdentityProviderException ex) {
            // Đã đổi xong: refresh token Keycloak cấp lại token theo role mới nên chỉ log
            log.error("{}|identityProviderLogoutFailed", logPrefix, ex);
        }
        return result;
    }

    /** Họ tên/email: Keycloak trước, DB lỗi ⇒ trả Keycloak về giá trị cũ (AUTH-25). */
    void updateProfile(String logPrefix, UserAccount account, String fullName, String email, Runnable persist) {
        String oldFullName = account.getFullName();
        String oldEmail = account.getEmail();
        try {
            identityProviderClient.updateUserProfile(account.getKeycloakUserId(), fullName, email);
        } catch (IdentityProviderException ex) {
            throw toGlobalException(ex);
        }
        try {
            transactionTemplate.executeWithoutResult(status -> persist.run());
        } catch (RuntimeException ex) {
            try {
                identityProviderClient.updateUserProfile(account.getKeycloakUserId(), oldFullName, oldEmail);
                log.warn("{}|userId={}|profileCompensated", logPrefix, account.getId());
            } catch (IdentityProviderException compensationEx) {
                log.error(
                        "{}|userId={}|profileCompensationFailed|manualCleanupRequired",
                        logPrefix,
                        account.getId(),
                        compensationEx);
            }
            throw ex;
        }
    }

    /**
     * Khóa tài khoản do hệ thống tự làm (không có người chờ kết quả): DB INACTIVE + hủy phiên web trong một
     * transaction riêng, rồi mới gọi Keycloak ngoài transaction; Keycloak lỗi chỉ log vì CurrentUserService đã chặn
     * tài khoản INACTIVE ở mọi request.
     */
    void deactivateQuietly(String logPrefix, UserAccount account) {
        transactionTemplate.executeWithoutResult(status -> {
            account.lockBySystem();
            userAccountRepository.saveAndFlush(account);
            authState.revokeAccountAuth(account.getId());
        });
        try {
            identityProviderClient.setUserEnabled(account.getKeycloakUserId(), false);
            identityProviderClient.logoutUser(account.getKeycloakUserId());
        } catch (IdentityProviderException ex) {
            log.error("{}|identityProviderSyncFailed", logPrefix, ex);
        }
    }

    /**
     * Mở lại tài khoản hệ thống đã khóa (mở lại hồ sơ một con, CHD-03): DB ACTIVE trong transaction riêng rồi bật
     * Keycloak ngoài transaction. Giữ mật khẩu cũ. Keycloak lỗi chỉ log: HT/PHT mở tay ở màn Tài khoản phụ huynh để
     * đồng bộ lại.
     */
    void reactivateQuietly(String logPrefix, UserAccount account) {
        transactionTemplate.executeWithoutResult(status -> {
            account.unlockBySystem();
            userAccountRepository.saveAndFlush(account);
        });
        try {
            identityProviderClient.setUserEnabled(account.getKeycloakUserId(), true);
        } catch (IdentityProviderException ex) {
            log.error("{}|identityProviderSyncFailed", logPrefix, ex);
        }
    }

    /** Ghi DB trước: CurrentUserService chặn ngay từ request kế tiếp kể cả khi bước Keycloak lỗi. */
    void applyStatus(String logPrefix, UserAccount account, UserStatus status) {
        account.changeStatus(status);
        userAccountRepository.saveAndFlush(account);
        if (status == UserStatus.INACTIVE) authState.revokeAccountAuth(account.getId());
        try {
            identityProviderClient.setUserEnabled(account.getKeycloakUserId(), status == UserStatus.ACTIVE);
            if (status == UserStatus.INACTIVE) {
                identityProviderClient.logoutUser(account.getKeycloakUserId());
            }
        } catch (IdentityProviderException ex) {
            log.error("{}|identityProviderSyncFailed", logPrefix, ex);
            throw GlobalException.withCause(ApiCode.IDENTITY_SYNC_FAILED, ex);
        }
    }

    /** Đặt mật khẩu tạm rồi hủy mọi phiên web gateway và session Keycloak (mật khẩu cũ có thể đã lộ). */
    void resetTemporaryPassword(String logPrefix, UserAccount account, String temporaryPassword) {
        try {
            identityProviderClient.resetTemporaryPassword(account.getKeycloakUserId(), temporaryPassword);
        } catch (IdentityProviderException ex) {
            throw toGlobalException(ex);
        }
        authState.revokeAccountAuth(account.getId());
        authState.markPasswordChanged(account.getId());
        try {
            identityProviderClient.logoutUser(account.getKeycloakUserId());
        } catch (IdentityProviderException ex) {
            log.error("{}|identityProviderLogoutFailed", logPrefix, ex);
            throw GlobalException.withCause(ApiCode.PASSWORD_RESET_SESSION_REVOKE_FAILED, ex);
        }
    }

    /**
     * Đổi tên đăng nhập + mật khẩu tạm (G94-180/AUTH-21, yêu cầu đổi SĐT được duyệt): đổi username Keycloak, đặt mật khẩu
     * tạm, rồi chạy {@code persist} trong một transaction DB. Lỗi sau khi đã đổi username ⇒ trả lại username cũ (mật khẩu
     * tạm vừa đặt không hoàn được: duyệt lại sẽ cấp mật khẩu khác). Cuối cùng hủy mọi phiên của tên đăng nhập cũ.
     */
    <T> T changeUsername(
            String logPrefix,
            UserAccount account,
            String newUsername,
            String temporaryPassword,
            Runnable lockAndCheck,
            Supplier<T> persist) {
        String keycloakUserId = account.getKeycloakUserId();
        var renamed = new java.util.concurrent.atomic.AtomicBoolean();
        T result;
        try {
            result = transactionTemplate.execute(status -> {
                // Serialize competing approvals before altering credentials in Keycloak.
                lockAndCheck.run();
                try {
                    identityProviderClient.updateUsername(keycloakUserId, newUsername);
                } catch (IdentityProviderException ex) {
                    if (ex.getReason() == IdentityProviderErrorReason.REJECTED) {
                        throw GlobalException.withCause(ApiCode.USERNAME_CHANGE_NOT_ALLOWED, ex);
                    }
                    throw ex;
                }
                renamed.set(true);
                identityProviderClient.resetTemporaryPassword(keycloakUserId, temporaryPassword);
                return persist.get();
            });
        } catch (RuntimeException ex) {
            if (renamed.get()) restoreUsernameQuietly(logPrefix, account);
            if (ex instanceof IdentityProviderException idpEx) throw toGlobalException(idpEx);
            throw ex;
        }
        authState.revokeAccountAuth(account.getId());
        authState.markPasswordChanged(account.getId());
        try {
            identityProviderClient.logoutUser(keycloakUserId);
        } catch (IdentityProviderException ex) {
            // Mật khẩu cũ đã hết hiệu lực nên refresh token cũ chỉ còn tới hạn; không báo lỗi khi username, DB đã đổi
            log.error("{}|identityProviderLogoutFailed", logPrefix, ex);
        }
        return result;
    }

    /** Họ tên, email theo DB (đã commit); Keycloak lỗi chỉ log: BE đọc họ tên, email từ DB. */
    void syncProfileQuietly(String logPrefix, UserAccount account) {
        try {
            identityProviderClient.replaceProfile(
                    account.getKeycloakUserId(), account.getFullName(), account.getEmail());
        } catch (IdentityProviderException ex) {
            log.error("{}|userId={}|identityProviderSyncFailed", logPrefix, account.getId(), ex);
        }
    }

    private void restoreUsernameQuietly(String logPrefix, UserAccount account) {
        try {
            identityProviderClient.updateUsername(account.getKeycloakUserId(), account.getUsername());
            log.warn("{}|userId={}|usernameRestored", logPrefix, account.getId());
        } catch (IdentityProviderException ex) {
            log.error("{}|userId={}|usernameRestoreFailed|manualCleanupRequired", logPrefix, account.getId(), ex);
        }
    }

    private void assignRealmRoleQuietly(String logPrefix, UserAccount account, CareNestRole role) {
        try {
            identityProviderClient.assignRealmRole(account.getKeycloakUserId(), role.name());
            log.warn("{}|userId={}|role={}|restored", logPrefix, account.getId(), role);
        } catch (IdentityProviderException ex) {
            log.error("{}|userId={}|role={}|restoreFailed|manualCleanupRequired", logPrefix, account.getId(), role, ex);
        }
    }

    private void removeRealmRoleQuietly(String logPrefix, UserAccount account, CareNestRole role) {
        try {
            identityProviderClient.removeRealmRole(account.getKeycloakUserId(), role.name());
            log.warn("{}|userId={}|role={}|compensated", logPrefix, account.getId(), role);
        } catch (IdentityProviderException ex) {
            log.error(
                    "{}|userId={}|role={}|compensationFailed|manualCleanupRequired",
                    logPrefix,
                    account.getId(),
                    role,
                    ex);
        }
    }

    private void deleteIdentityQuietly(String logPrefix, String keycloakUserId) {
        try {
            identityProviderClient.deleteUser(keycloakUserId);
            log.warn("{}|keycloakUserId={}|compensated", logPrefix, keycloakUserId);
        } catch (IdentityProviderException ex) {
            // User Keycloak mồ côi chỉ dẫn tới 403 "not provisioned" khi đăng nhập, nhưng cần dọn tay
            log.error("{}|keycloakUserId={}|compensationFailed|manualCleanupRequired", logPrefix, keycloakUserId, ex);
        }
    }

    // Nói rõ họ tên hay mật khẩu bị từ chối thay vì câu chung (form tạo tài khoản không có ô mật khẩu)
    private static ApiCode rejectedCode(IdentityProviderException ex) {
        if (ex.getRejectedField() == IdentityProviderException.RejectedField.NAME) {
            return ApiCode.IDENTITY_NAME_REJECTED;
        }
        if (ex.getRejectedField() == IdentityProviderException.RejectedField.PASSWORD) {
            return ApiCode.IDENTITY_PASSWORD_REJECTED;
        }
        return ApiCode.IDENTITY_DATA_REJECTED;
    }

    static GlobalException toGlobalException(IdentityProviderException ex) {
        return switch (ex.getReason()) {
            case CONFLICT -> GlobalException.withCause(ApiCode.USERNAME_OR_EMAIL_EXISTS, ex);
            case REJECTED -> GlobalException.withCause(rejectedCode(ex), ex);
            case UNAVAILABLE -> GlobalException.withCause(ApiCode.IDENTITY_PROVIDER_UNAVAILABLE, ex);
        };
    }
}
