package com.carenest.dto.child;

/** Phụ huynh trên hồ sơ của các trẻ mà một tài khoản đang liên kết, cho feature account xử lý đổi SĐT (AUTH-21). */
public record GuardianFamilyRow(Long id, Long childId, Long userId, String fullName, String phone, String citizenId) {

    @Override
    public String toString() {
        return "GuardianFamilyRow[id=" + id + ", childId=" + childId + "]";
    }
}
