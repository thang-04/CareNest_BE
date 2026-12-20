package com.carenest.service.account;

import com.carenest.dto.account.MyAccountResponse;
import com.carenest.dto.account.UpdateMyProfileRequest;
import com.carenest.security.CurrentUser;
import com.carenest.utils.enums.CareNestRole;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

public interface AccountService {

    MyAccountResponse getMyAccount(CurrentUser currentUser);

    /** Người dùng tự sửa ngày sinh, giới tính, địa chỉ của chính mình (AUTH-29); trả hồ sơ sau khi lưu. */
    MyAccountResponse updateMyProfile(CurrentUser currentUser, UpdateMyProfileRequest request);

    /** Họ tên theo userId, cho màn hình hiển thị người soạn, người gửi, người duyệt. */
    Map<Long, String> findFullNames(Collection<Long> userIds);

    Set<Long> findActiveUserIds(Collection<Long> userIds);

    /** EDU-110: chỉ gọi cho người đã có phân công PHT. */
    boolean hasAcademicDuty(Long userId, LocalDate date);

    /** Họ tên các tài khoản đang hoạt động có vai trò chính role (in tên người ký trên bản in kế hoạch). */
    List<String> findActiveFullNamesByRole(CareNestRole role);
}
