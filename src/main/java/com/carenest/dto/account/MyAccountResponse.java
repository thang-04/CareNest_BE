package com.carenest.dto.account;

import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.Gender;
import com.carenest.utils.enums.Permission;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Thông tin để client ẩn/hiện menu theo quyền; quyền thật vẫn kiểm ở từng API. {@code
 * passwordChangedAt}: lần đổi/đặt lại mật khẩu gần nhất, null khi chưa ghi nhận lần nào. {@code dateOfBirth}, {@code
 * gender}, {@code address}: thông tin cá nhân người dùng tự cập nhật (AUTH-29), null khi chưa cập nhật. {@code
 * workCampusId}, {@code workCampusName}: cơ sở công tác của GV (AUTH-15) để hồ sơ hiện điểm trường khi chưa được phân
 * công lớp; null với vai trò khác hoặc GV chưa chọn cơ sở. {@code phone}: SĐT liên hệ (V290), null khi chưa có.
 */
public record MyAccountResponse(
        Long userId,
        String username,
        String fullName,
        String email,
        List<CareNestRole> roles,
        List<Permission> permissions,
        List<Permission> schoolWidePermissions,
        List<MyAssignmentResponse> assignments,
        List<Long> childIds,
        boolean photoUploaded,
        Map<Permission, Long> pinnedCampusPermissions,
        Instant passwordChangedAt,
        LocalDate dateOfBirth,
        Gender gender,
        String address,
        Long workCampusId,
        String workCampusName,
        String phone) {
    /** Bản không có SĐT liên hệ: giữ chữ ký trước khi thêm phone. */
    public MyAccountResponse(
            Long userId,
            String username,
            String fullName,
            String email,
            List<CareNestRole> roles,
            List<Permission> permissions,
            List<Permission> schoolWidePermissions,
            List<MyAssignmentResponse> assignments,
            List<Long> childIds,
            boolean photoUploaded,
            Map<Permission, Long> pinnedCampusPermissions,
            Instant passwordChangedAt,
            LocalDate dateOfBirth,
            Gender gender,
            String address,
            Long workCampusId,
            String workCampusName) {
        this(
                userId,
                username,
                fullName,
                email,
                roles,
                permissions,
                schoolWidePermissions,
                assignments,
                childIds,
                photoUploaded,
                pinnedCampusPermissions,
                passwordChangedAt,
                dateOfBirth,
                gender,
                address,
                workCampusId,
                workCampusName,
                null);
    }

    /** Bản không có cơ sở công tác (vai trò khác GV, hoặc client cũ): giữ chữ ký trước khi thêm workCampus. */
    public MyAccountResponse(
            Long userId,
            String username,
            String fullName,
            String email,
            List<CareNestRole> roles,
            List<Permission> permissions,
            List<Permission> schoolWidePermissions,
            List<MyAssignmentResponse> assignments,
            List<Long> childIds,
            boolean photoUploaded,
            Map<Permission, Long> pinnedCampusPermissions,
            Instant passwordChangedAt,
            LocalDate dateOfBirth,
            Gender gender,
            String address) {
        this(
                userId,
                username,
                fullName,
                email,
                roles,
                permissions,
                schoolWidePermissions,
                assignments,
                childIds,
                photoUploaded,
                pinnedCampusPermissions,
                passwordChangedAt,
                dateOfBirth,
                gender,
                address,
                null,
                null);
    }

    /** pinnedCampusPermissions: mã sửa theo mảng HT giao tại một điểm trường cụ thể → điểm trường (AUTH-20). */
    public MyAccountResponse(
            Long userId,
            String username,
            String fullName,
            String email,
            List<CareNestRole> roles,
            List<Permission> permissions,
            List<Permission> schoolWidePermissions,
            List<MyAssignmentResponse> assignments,
            List<Long> childIds,
            boolean photoUploaded) {
        this(
                userId,
                username,
                fullName,
                email,
                roles,
                permissions,
                schoolWidePermissions,
                assignments,
                childIds,
                photoUploaded,
                Map.of(),
                null,
                null,
                null,
                null,
                null,
                null);
    }
}
