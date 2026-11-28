package com.carenest.dto.account;

import com.carenest.utils.enums.Gender;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Người dùng tự sửa thông tin cá nhân (AUTH-29). Gửi đủ 3 ô: ô null/trống ⇒ xóa giá trị đã lưu. Họ tên, email, SĐT không
 * sửa ở đây (AUTH-25, AUTH-15).
 */
public record UpdateMyProfileRequest(
        LocalDate dateOfBirth,
        Gender gender,
        @Size(max = 255) String address) {}
