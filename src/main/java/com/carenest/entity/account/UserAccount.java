package com.carenest.entity.account;

import com.carenest.utils.PhoneNumbers;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.Gender;
import com.carenest.utils.enums.UserStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Getter
@Entity
@Table(name = "user_accounts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "keycloak_user_id", nullable = false, updatable = false, length = 36)
    private String keycloakUserId;

    @Column(nullable = false, updatable = false, length = 100)
    private String username;

    @Column
    private String email;

    // SĐT liên hệ ở Hồ sơ cá nhân (V290): lấy từ tên đăng nhập là SĐT. Không updatable như username: chỉ đổi cùng
    // tên đăng nhập qua UserAccountRepository.updateUsername
    @Column(length = 10, updatable = false)
    private String phone;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    // CCCD phụ huynh, khóa nhận diện (AUTH-18, V10): UNIQUE; tài khoản cũ chưa có được bổ sung khi hồ sơ trẻ ghi CCCD
    @Column(name = "citizen_id", length = 12)
    private String citizenId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    // Hệ thống khóa vì không còn con đang học (CHD-04, V90): mở lại hồ sơ một con thì tự mở; khóa/mở tay ⇒ false
    @Column(name = "locked_by_system", nullable = false)
    private boolean lockedBySystem;

    // Bản sao role Keycloak để lọc/kiểm phạm vi quản lý (V8); token vẫn là nguồn quyền
    @Enumerated(EnumType.STRING)
    // Không updatable: merge entity đọc trước đó không ghi đè role mới; đổi qua UserAccountRepository.updatePrimaryRole
    @Column(name = "primary_role", updatable = false, length = 20)
    private CareNestRole primaryRole;

    /** Ảnh chân dung (phụ huynh tải khi đăng nhập App lần đầu, GV đối chiếu khi trả trẻ — PCK-02); tệp ở S3. */
    // Thông tin cá nhân người dùng tự cập nhật ở Hồ sơ cá nhân (AUTH-29, V213); null = chưa cập nhật
    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Gender gender;

    @Column(length = 255)
    private String address;

    @Column(name = "photo_key", length = 255)
    private String photoKey;

    @Column(name = "photo_content_type", length = 30)
    private String photoContentType;

    @Column(name = "photo_size_bytes")
    private Integer photoSizeBytes;

    @Column(name = "photo_updated_at")
    private Instant photoUpdatedAt;

    // Lần đổi/đặt lại mật khẩu gần nhất; token cấp trước mốc này bị từ chối (AUTH_CONTRACT). Không updatable: merge
    // entity
    // đọc trước đó không xóa mốc mới; ghi qua UserAccountRepository.markPasswordChanged
    @Column(name = "password_changed_at", updatable = false)
    private Instant passwordChangedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static UserAccount create(String keycloakUserId, String username, String email, String fullName) {
        return create(keycloakUserId, username, email, fullName, null);
    }

    public static UserAccount create(
            String keycloakUserId, String username, String email, String fullName, CareNestRole primaryRole) {
        UserAccount account = new UserAccount();
        account.keycloakUserId = keycloakUserId;
        account.username = username;
        account.phone = PhoneNumbers.normalize(username).orElse(null);
        account.email = email;
        account.fullName = fullName;
        account.status = UserStatus.ACTIVE;
        account.primaryRole = primaryRole;
        return account;
    }

    /** Tài khoản phụ huynh tạo khi tiếp nhận / kích hoạt (AUTH-18, AUTH-20): tên đăng nhập = SĐT, kèm CCCD. */
    public static UserAccount createParent(
            String keycloakUserId, String username, String email, String fullName, String citizenId) {
        UserAccount account = create(keycloakUserId, username, email, fullName, CareNestRole.PARENT);
        account.citizenId = citizenId;
        return account;
    }

    /** Tài khoản phụ huynh cũ chưa có CCCD: ghi CCCD từ hồ sơ trẻ (AUTH-18); đã có thì giữ. */
    public void assignCitizenIdIfMissing(String citizenId) {
        if (this.citizenId == null) {
            this.citizenId = citizenId;
        }
    }

    /**
     * Họ tên, email theo hồ sơ trẻ (G94-180/AUTH-21): email trống trên hồ sơ ⇒ xóa email. Tên đăng nhập đổi qua yêu cầu
     * đổi SĐT được duyệt. Khác {@link #updateProfile} (hồ sơ nhân sự, email null ⇒ giữ).
     */
    public void applyGuardianContact(String fullName, String email) {
        this.fullName = fullName;
        this.email = email;
    }

    /** Đổi CCCD của phụ huynh ở Sửa hồ sơ (AUTH-21); service đã kiểm không trùng người khác (UNIQUE). */
    public void changeCitizenId(String citizenId) {
        this.citizenId = citizenId;
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    /** HT/PHT khóa hoặc mở tay: bỏ dấu "hệ thống khóa" để mở lại hồ sơ trẻ không tự mở tài khoản khóa tay. */
    public void changeStatus(UserStatus newStatus) {
        this.status = newStatus;
        this.lockedBySystem = false;
    }

    /** Hệ thống khóa vì không còn con đang học (CHD-04); mở lại hồ sơ một con thì tự mở ({@link #unlockBySystem}). */
    public void lockBySystem() {
        this.status = UserStatus.INACTIVE;
        this.lockedBySystem = true;
    }

    /** Mở lại tài khoản hệ thống đã khóa khi một con được mở lại hồ sơ (CHD-03). */
    public void unlockBySystem() {
        this.status = UserStatus.ACTIVE;
        this.lockedBySystem = false;
    }

    /** email null ⇒ giữ email cũ (AUTH-25). */
    public void updateProfile(String newFullName, String newEmail) {
        this.fullName = newFullName;
        if (newEmail != null) this.email = newEmail;
    }

    /** Người dùng tự sửa thông tin cá nhân của mình (AUTH-29); null ⇒ xóa giá trị đã lưu. */
    public void updatePersonalInfo(LocalDate newDateOfBirth, Gender newGender, String newAddress) {
        this.dateOfBirth = newDateOfBirth;
        this.gender = newGender;
        this.address = newAddress;
    }

    /** Phụ huynh được nhận làm nhân sự (chỉ bản trong bộ nhớ, DB ghi bằng updatePrimaryRole). */
    public void becomeStaff(CareNestRole staffRole) {
        this.primaryRole = staffRole;
    }

    /** Thu hồi vai trò nhân sự của người vẫn là phụ huynh (chỉ bản trong bộ nhớ, DB ghi bằng updatePrimaryRole). */
    public void becomeParentOnly() {
        this.primaryRole = CareNestRole.PARENT;
    }

    /** Token cấp trước giây đổi mật khẩu gần nhất không còn dùng được (iat của JWT tính theo giây). */
    public boolean issuedBeforePasswordChange(Instant issuedAt) {
        return passwordChangedAt != null
                && issuedAt != null
                && issuedAt.isBefore(passwordChangedAt.truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    public boolean hasPhoto() {
        return photoKey != null;
    }

    /** Thay ảnh chân dung; trả mã tệp cũ để dọn sau khi lưu (null khi chưa có). */
    public String replacePhoto(String key, String contentType, int sizeBytes, Instant at) {
        String old = this.photoKey;
        this.photoKey = key;
        this.photoContentType = contentType;
        this.photoSizeBytes = sizeBytes;
        this.photoUpdatedAt = at;
        return old;
    }

    /** Bỏ ảnh chân dung; trả mã tệp cũ để dọn sau khi lưu (null khi chưa có). */
    public String clearPhoto() {
        String old = this.photoKey;
        this.photoKey = null;
        this.photoContentType = null;
        this.photoSizeBytes = null;
        this.photoUpdatedAt = null;
        return old;
    }
}
