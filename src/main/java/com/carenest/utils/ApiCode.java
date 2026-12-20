package com.carenest.utils;

import java.text.MessageFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Mã kết quả dùng trong {@link ResponseJson}. {@code code} luôn trùng HTTP status của response; {@code errorCode} là
 * mã lỗi nghiệp vụ 4 số theo phân hệ (docs/contracts/ERROR_CONTRACT.md), {@code null} với mã chung và mã thành công.
 * Lỗi mới: thêm một dòng vào đúng dải phân hệ; service không tự viết câu lỗi.
 */
@Getter
public enum ApiCode {
    // ========== Mã chung (không có mã lỗi nghiệp vụ) ==========
    SUCCESSFUL(HttpStatus.OK, "Success"),
    CREATED(HttpStatus.CREATED, "Created"),
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "Bad request"),
    /** Alias của BAD_REQUEST, giữ tương thích tài liệu kiến trúc. */
    UNSUCCESSFUL(HttpStatus.BAD_REQUEST, "Unsuccessful"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Unauthorized"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Not found"),
    /** Trùng dữ liệu hoặc sai trạng thái nghiệp vụ (vd. số suất ăn đã được xác nhận). */
    CONFLICT(HttpStatus.CONFLICT, "Conflict"),
    PRECONDITION_REQUIRED(HttpStatus.PRECONDITION_REQUIRED, "Password change required"),
    PAYLOAD_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "File too large"),
    /** Dịch vụ ngoài (AI, storage) không khả dụng. */
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Service unavailable"),
    /** Dịch vụ ngoài (AI) quá thời gian chờ. */
    GATEWAY_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "Upstream timeout"),

    // ========== 10xx XÁC THỰC ==========
    INVALID_CREDENTIALS(1001, HttpStatus.UNAUTHORIZED, "Tên đăng nhập hoặc mật khẩu không đúng"),
    UNAUTHENTICATED(1002, HttpStatus.UNAUTHORIZED, "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"),
    WEB_SESSION_INVALID(1003, HttpStatus.UNAUTHORIZED, "Phiên đăng nhập không hợp lệ hoặc đã hết hạn"),
    AUTH_REQUEST_NOT_FOUND(1004, HttpStatus.NOT_FOUND, "Yêu cầu đăng nhập không tồn tại hoặc đã hết hạn"),
    INVALID_AUTH_REQUEST(1005, HttpStatus.BAD_REQUEST, "Yêu cầu đăng nhập không hợp lệ"),
    OTP_INVALID_OR_EXPIRED(1006, HttpStatus.BAD_REQUEST, "Mã xác nhận không đúng hoặc đã hết hạn"),
    OTP_RESEND_TOO_SOON(1007, HttpStatus.TOO_MANY_REQUESTS, "Vui lòng chờ trước khi yêu cầu mã mới"),
    RECOVERY_REQUEST_UNAVAILABLE(1008, HttpStatus.CONFLICT, "Yêu cầu khôi phục mật khẩu không còn hiệu lực"),
    PASSWORD_POLICY_VIOLATION(1009, HttpStatus.BAD_REQUEST, "Mật khẩu mới chưa đáp ứng chính sách mật khẩu"),
    PASSWORD_CHANGE_REQUIRED(1010, HttpStatus.PRECONDITION_REQUIRED, "Cần đổi mật khẩu tạm trước khi tiếp tục"),
    CSRF_TOKEN_UNAVAILABLE(1011, HttpStatus.INTERNAL_SERVER_ERROR, "Không tạo được phiên bảo mật, vui lòng thử lại"),
    WEB_AUTH_GATEWAY_DISABLED(1012, HttpStatus.SERVICE_UNAVAILABLE, "Đăng nhập web đang tạm tắt"),
    AUTH_SERVICE_UNAVAILABLE(
            1013, HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ đăng nhập đang gián đoạn, vui lòng thử lại sau"),
    ACCOUNT_NOT_PROVISIONED(1014, HttpStatus.FORBIDDEN, "Tài khoản chưa được cấp quyền truy cập hệ thống"),
    ACCOUNT_INACTIVE(
            1015,
            HttpStatus.FORBIDDEN,
            "Tài khoản của bạn đã bị vô hiệu hóa. Vui lòng liên hệ Ban Giám hiệu để được hỗ trợ mở lại."),
    WEB_SESSION_REPLACED(
            1016, HttpStatus.UNAUTHORIZED, "Tài khoản vừa đăng nhập ở trình duyệt khác, phiên này đã kết thúc"),
    WEB_SESSION_CONFLICT(1017, HttpStatus.CONFLICT, "Tài khoản đang được dùng ở trình duyệt khác, hãy chọn dùng ở đâu"),
    WEB_SESSION_TAKEOVER_REJECTED(
            1018, HttpStatus.CONFLICT, "Trình duyệt đang dùng tài khoản đã chọn tiếp tục, lần đăng nhập này bị hủy"),
    WEB_SESSION_TAKEOVER_EXPIRED(
            1019, HttpStatus.CONFLICT, "Lượt đăng nhập đã hết hạn chờ xác nhận, vui lòng đăng nhập lại"),
    LOGIN_TEMPORARILY_LOCKED(
            1020,
            HttpStatus.TOO_MANY_REQUESTS,
            "Tài khoản tạm bị khóa do nhập sai mật khẩu nhiều lần. Vui lòng thử lại sau {0}"),
    PASSWORD_SAME_AS_USERNAME(
            1021, HttpStatus.BAD_REQUEST, "Mật khẩu mới không được trùng tên đăng nhập (số điện thoại)"),

    // ========== 11xx TÀI KHOẢN & PHÂN QUYỀN ==========
    FORBIDDEN(1101, HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này"),
    PRINCIPAL_ONLY(1102, HttpStatus.FORBIDDEN, "Chỉ Hiệu trưởng được {0}"),
    ACCOUNT_NOT_FOUND(1103, HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"),
    ROLE_NOT_CREATABLE(1104, HttpStatus.BAD_REQUEST, "Không tạo được tài khoản với vai trò này"),
    TEMP_PASSWORD_REQUIRED(1105, HttpStatus.BAD_REQUEST, "Cần nhập mật khẩu tạm khi không gửi được email thiết lập"),
    USERNAME_OR_EMAIL_EXISTS(1106, HttpStatus.CONFLICT, "Số điện thoại hoặc email đã tồn tại"),
    ACCOUNT_EXISTS(1107, HttpStatus.CONFLICT, "Tài khoản đã tồn tại"),
    CANNOT_CHANGE_OWN_STATUS(1108, HttpStatus.BAD_REQUEST, "Không tự khóa/mở tài khoản của chính mình"),
    IDENTITY_DATA_REJECTED(1109, HttpStatus.BAD_REQUEST, "Thông tin tài khoản bị từ chối, kiểm tra mật khẩu và họ tên"),
    IDENTITY_NAME_REJECTED(
            1150,
            HttpStatus.BAD_REQUEST,
            "Họ tên có ký tự không được phép, bỏ các ký tự như [ ] ( ) < > & / \\ | ! ? # $ % * ; = ^ ~"),
    IDENTITY_PASSWORD_REJECTED(
            1151, HttpStatus.BAD_REQUEST, "Mật khẩu chưa đạt yêu cầu: tối thiểu 8 ký tự và không trùng tên đăng nhập"),
    IDENTITY_SYNC_FAILED(
            1110,
            HttpStatus.SERVICE_UNAVAILABLE,
            "Đã lưu trạng thái tài khoản nhưng chưa đồng bộ được, vui lòng thử lại"),
    IDENTITY_PROVIDER_UNAVAILABLE(
            1111, HttpStatus.SERVICE_UNAVAILABLE, "Hệ thống tài khoản đang gián đoạn, vui lòng thử lại sau"),
    ACCOUNT_MANAGE_DENIED(1112, HttpStatus.FORBIDDEN, "Bạn không có quyền quản lý tài khoản này"),
    ACCOUNT_ROLE_CREATE_DENIED(1113, HttpStatus.FORBIDDEN, "Bạn không có quyền tạo tài khoản với vai trò này"),
    CANNOT_MANAGE_OWN_ACCOUNT(1114, HttpStatus.BAD_REQUEST, "Không tự quản lý tài khoản của chính mình tại đây"),
    USE_CHANGE_PASSWORD_FOR_SELF(
            1115, HttpStatus.BAD_REQUEST, "Dùng chức năng đổi mật khẩu cho tài khoản của chính mình"),
    PASSWORD_RESET_SESSION_REVOKE_FAILED(
            1116,
            HttpStatus.SERVICE_UNAVAILABLE,
            "Đã đặt mật khẩu tạm nhưng chưa đăng xuất được các phiên cũ, vui lòng thử lại"),
    ROLE_PERMISSIONS_FIXED(1117, HttpStatus.FORBIDDEN, "Quyền của vai trò này cố định, không chỉnh được"),
    PERMISSION_NOT_CONFIGURABLE_FOR_ROLE(1118, HttpStatus.BAD_REQUEST, "Quyền {0} không cấu hình được cho vai trò {1}"),
    CANNOT_CHANGE_OWN_PERMISSIONS(1119, HttpStatus.BAD_REQUEST, "Không tự đổi quyền của chính mình"),
    PERMISSIONS_NOT_OVERRIDABLE(1120, HttpStatus.FORBIDDEN, "Không cấp ngoại lệ quyền cho tài khoản này"),
    PERMISSION_LOG_FILTER_INVALID(
            1121, HttpStatus.BAD_REQUEST, "Chỉ lọc theo vai trò hoặc theo tài khoản, không chọn cả hai"),
    PERMISSION_DUPLICATED(1122, HttpStatus.BAD_REQUEST, "Quyền {0} bị chọn trùng"),
    PERMISSION_NOT_CONFIGURABLE_FOR_ACCOUNT(
            1123, HttpStatus.BAD_REQUEST, "Quyền {0} không cấu hình được cho tài khoản này"),
    PERMISSION_SCOPE_NOT_ALLOWED(
            1125,
            HttpStatus.BAD_REQUEST,
            "Việc được giao có nơi áp dụng không phù hợp. Vui lòng tải lại trang rồi giao lại việc"),
    PERMISSION_CAMPUS_INVALID(
            1146,
            HttpStatus.BAD_REQUEST,
            "Điểm trường được giao không tồn tại hoặc đã ngừng hoạt động. Vui lòng tải lại trang rồi chọn lại"),
    WORK_CAMPUS_TEACHER_ONLY(1147, HttpStatus.BAD_REQUEST, "Chỉ giáo viên mới chọn cơ sở công tác riêng"),
    TEACHER_WORK_CAMPUS_HAS_CLASS(
            1148,
            HttpStatus.CONFLICT,
            "Giáo viên đang dạy lớp ở cơ sở khác. Đổi phân công lớp trước rồi mới đổi cơ sở công tác"),
    PHONE_NUMBER_INVALID(
            1124, HttpStatus.BAD_REQUEST, "Số điện thoại di động gồm 10 số, bắt đầu bằng 03, 05, 07, 08 hoặc 09"),
    NOT_PARENT_ACCOUNT(1126, HttpStatus.BAD_REQUEST, "Tài khoản này không phải tài khoản phụ huynh"),
    STAFF_ROLE_NOT_REVOCABLE(1127, HttpStatus.BAD_REQUEST, "Tài khoản này không có vai trò nhân sự thu hồi được"),
    STAFF_ROLE_REVOKE_REQUIRES_CHILD(
            1128,
            HttpStatus.BAD_REQUEST,
            "Tài khoản không còn con đang học, hãy khóa tài khoản thay vì thu hồi vai trò nhân sự"),
    ACCOUNT_CONFIRMATION_REQUIRED(
            1129,
            HttpStatus.CONFLICT,
            "Số điện thoại đã là tài khoản phụ huynh, hãy tra số và xác nhận đúng người trước khi thêm vai trò nhân sự"),
    // Form tiếp nhận trẻ (ChildEnrollmentService) chưa có bước xác nhận đúng người như thêm phụ huynh ⇒ tạm chặn SĐT
    // nhân sự
    PHONE_OF_STAFF_ACCOUNT(1130, HttpStatus.CONFLICT, "Số điện thoại này là tên đăng nhập của tài khoản nhân sự"),
    ACCOUNT_PHOTO_INVALID(1131, HttpStatus.BAD_REQUEST, "Chọn ảnh chân dung JPG, PNG hoặc WEBP"),
    ACCOUNT_PHOTO_NOT_FOUND(1132, HttpStatus.NOT_FOUND, "Chưa có ảnh hoặc bạn không có quyền xem ảnh này"),
    STAFF_ROLE_NOT_CHANGEABLE(
            1133, HttpStatus.BAD_REQUEST, "Chỉ đổi vai trò giữa Phó hiệu trưởng, giáo viên và nhân viên bếp"),
    STAFF_ROLE_UNCHANGED(1134, HttpStatus.BAD_REQUEST, "Tài khoản đang có vai trò này"),
    ACCOUNT_PROFILE_NOT_EDITABLE(1135, HttpStatus.BAD_REQUEST, "Chỉ sửa hồ sơ tài khoản nhân sự tại đây"),
    // G94-180/AUTH-21 (user chốt 2026-11-10): đổi SĐT phụ huynh có tài khoản phải qua duyệt. Trước khi gộp dev
    // 10/11/2026 là 1133–1137 (dev đã dùng 1133–1135 cho tài khoản nhân sự)
    PHONE_CHANGE_REQUEST_NOT_FOUND(1136, HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu đổi số điện thoại"),
    PHONE_CHANGE_REQUEST_NOT_PENDING(1137, HttpStatus.CONFLICT, "Yêu cầu đổi số điện thoại đã được xử lý"),
    // 1138 (không tự duyệt) bỏ 2026-11-11: người gửi có quyền duyệt thì tự duyệt được (AUTH-21); không dùng lại số
    // Lúc duyệt: số mới đã thuộc người khác hoặc tài khoản đã đổi theo đường khác từ khi gửi yêu cầu
    PHONE_CHANGE_REQUEST_STALE(1139, HttpStatus.CONFLICT, "{0}"),
    // Trước khi gộp dev 11/11/2026 là 1140 (dev dùng 1140–1142 cho chữ ký).
    // Realm Keycloak chưa bật sửa username cho admin (docs/system/KEYCLOAK.md mục 7) ⇒ không đổi gì
    USERNAME_CHANGE_NOT_ALLOWED(
            1143,
            HttpStatus.SERVICE_UNAVAILABLE,
            "Hệ thống đăng nhập chưa cho đổi tên đăng nhập. Báo quản trị viên, chưa đổi số điện thoại."),
    ACTIVATION_NOT_PENDING(
            1144,
            HttpStatus.CONFLICT,
            "Tài khoản không chờ kích hoạt bằng mã; dùng cấp lại mật khẩu tạm nếu phụ huynh quên mật khẩu"),
    // AUTH-27: ảnh phụ huynh bắt buộc (App chặn khi thiếu) ⇒ tài khoản có role phụ huynh chỉ thay, không xóa
    ACCOUNT_PHOTO_REQUIRED(
            1145, HttpStatus.FORBIDDEN, "Tài khoản phụ huynh bắt buộc có ảnh chân dung, chỉ đổi được sang ảnh khác"),
    // AUTH-02 (user chốt 29/11/2026): mỗi điểm trường một PHT ⇒ số PHT đang hoạt động không vượt số điểm trường
    VICE_PRINCIPAL_LIMIT_REACHED(
            1149,
            HttpStatus.CONFLICT,
            "Mỗi điểm trường chỉ có một Phó hiệu trưởng; trường đã đủ {0} Phó hiệu trưởng đang hoạt động. Khóa tài khoản Phó hiệu trưởng cũ trước"),

    // ========== 12xx THÔNG BÁO ==========
    NOTIFICATION_NOT_FOUND(1201, HttpStatus.NOT_FOUND, "Không tìm thấy thông báo"),
    ANNOUNCEMENT_NOT_FOUND(1202, HttpStatus.NOT_FOUND, "Không tìm thấy thông báo của trường"),
    ANNOUNCEMENT_SCOPE_DENIED(
            1203, HttpStatus.FORBIDDEN, "Chỉ gửi được cho người nhận thuộc điểm trường bạn phụ trách"),
    ANNOUNCEMENT_NOT_EDITABLE(1204, HttpStatus.CONFLICT, "Thông báo đã hoặc đang được gửi, không sửa hay hủy được nữa"),
    ANNOUNCEMENT_NO_RECIPIENTS(1205, HttpStatus.BAD_REQUEST, "Không có người nhận nào trong phạm vi đã chọn"),
    ANNOUNCEMENT_TOO_MANY_FILES(1206, HttpStatus.BAD_REQUEST, "Chỉ đính kèm tối đa {0} tệp"),
    ANNOUNCEMENT_INVALID_SEND_AT(
            1207, HttpStatus.BAD_REQUEST, "Giờ hẹn gửi phải sau thời điểm hiện tại và trong vòng {0} ngày tới"),
    ANNOUNCEMENT_TEMPLATE_NOT_FOUND(1208, HttpStatus.NOT_FOUND, "Không tìm thấy mẫu thông báo"),
    ANNOUNCEMENT_TEMPLATE_IN_USE(1209, HttpStatus.CONFLICT, "Mẫu đang được dùng cho lịch gửi lặp, xóa lịch trước"),
    NOTIFICATION_RULE_MANDATORY(1210, HttpStatus.BAD_REQUEST, "Loại thông báo này bắt buộc, không tắt được"),
    NOTIFICATION_RULE_READ_ONLY(1211, HttpStatus.BAD_REQUEST, "Loại thông báo này chỉ xem, không sửa câu chữ được"),
    NOTIFICATION_RULE_UNKNOWN_VARIABLE(
            1212, HttpStatus.BAD_REQUEST, "Câu chữ chỉ được dùng các biến cho phép của loại thông báo"),
    ANNOUNCEMENT_SCHEDULE_NOT_FOUND(1213, HttpStatus.NOT_FOUND, "Không tìm thấy lịch gửi lặp"),
    ANNOUNCEMENT_NOT_DELETABLE(1214, HttpStatus.CONFLICT, "Chỉ được xóa thông báo đã hủy"),
    ANNOUNCEMENT_SCHEDULE_ACTIVE(1215, HttpStatus.CONFLICT, "Chỉ được xóa lịch gửi đã tắt, hãy tắt lịch trước"),

    // ========== 20xx NĂM HỌC ==========
    SCHOOL_YEAR_NOT_FOUND(2001, HttpStatus.NOT_FOUND, "Không tìm thấy năm học"),
    NO_ACTIVE_SCHOOL_YEAR(2002, HttpStatus.NOT_FOUND, "Chưa có năm học đang hoạt động"),
    SCHOOL_YEAR_CLOSED(2003, HttpStatus.CONFLICT, "Năm học {0} đã kết thúc, chỉ xem được"),
    SCHOOL_YEAR_NAME_INVALID(
            2004, HttpStatus.BAD_REQUEST, "Tên năm học có dạng NNNN-NNNN, năm sau lớn hơn năm trước 1 năm"),
    END_DATE_BEFORE_START(2005, HttpStatus.BAD_REQUEST, "Ngày kết thúc phải sau ngày bắt đầu"),
    SCHOOL_YEAR_EXISTS(2006, HttpStatus.CONFLICT, "Năm học {0} đã tồn tại"),
    SCHOOL_YEAR_DATES_OVERLAP(2007, HttpStatus.CONFLICT, "Khoảng thời gian trùng với năm học {0}"),
    SCHOOL_YEAR_NAME_LOCKED(2008, HttpStatus.CONFLICT, "Chỉ đổi được tên năm học khi năm học chưa bắt đầu"),
    SCHOOL_YEAR_HAS_CLASSES(2009, HttpStatus.CONFLICT, "Năm học đã có lớp, không đổi được tên"),
    SCHOOL_YEAR_NOT_DELETABLE(2010, HttpStatus.CONFLICT, "Chỉ xóa được năm học chưa bắt đầu"),
    SCHOOL_YEAR_IN_USE(2011, HttpStatus.CONFLICT, "Năm học đã có dữ liệu liên quan, không xóa được"),
    SCHOOL_YEAR_NOT_ACTIVATABLE(2012, HttpStatus.CONFLICT, "Chỉ kích hoạt được năm học chưa bắt đầu"),
    ACTIVATE_EARLIER_YEAR_FIRST(2013, HttpStatus.CONFLICT, "Kích hoạt năm học {0} trước"),
    ACTIVATION_CONFIRM_MISMATCH(2014, HttpStatus.BAD_REQUEST, "Gõ đúng tên năm học để xác nhận"),
    ACTIVATION_TOO_EARLY(2015, HttpStatus.CONFLICT, "Chỉ kích hoạt được từ ngày {0}"),
    SCHOOL_YEAR_NOT_READY(2016, HttpStatus.CONFLICT, "Năm học chưa đủ điều kiện kích hoạt: {0}"),
    SCHOOL_YEAR_NOT_CLOSABLE(2017, HttpStatus.CONFLICT, "Chỉ kết thúc được năm học đang hoạt động"),
    SCHOOL_YEAR_CLOSE_TOO_EARLY(2018, HttpStatus.CONFLICT, "Chỉ kết thúc được năm học sau ngày kết thúc {0}"),
    SCHOOL_YEAR_OUT_OF_SEQUENCE(2019, HttpStatus.BAD_REQUEST, "Năm học tiếp theo phải là {0} (sau năm {1})"),
    SCHOOL_YEAR_START_BEFORE_LATEST_END(
            2020, HttpStatus.BAD_REQUEST, "Ngày bắt đầu phải sau ngày kết thúc năm học {0} ({1})"),
    SEMESTER_OUT_OF_YEAR(2021, HttpStatus.BAD_REQUEST, "{0} phải nằm trong năm học ({1} – {2})"),
    YEAR_COPY_TARGET_NOT_PLANNED(2022, HttpStatus.CONFLICT, "Chỉ sao chép vào năm học chưa bắt đầu ({0} đang {1})"),
    YEAR_COPY_PARTS_REQUIRED(2023, HttpStatus.BAD_REQUEST, "Chọn ít nhất một phần để sao chép"),
    SEMESTER_START_AFTER_END(2024, HttpStatus.BAD_REQUEST, "{0}: ngày bắt đầu không được sau ngày kết thúc"),
    SEMESTER_OVERLAP(2025, HttpStatus.BAD_REQUEST, "Học kỳ II phải bắt đầu sau ngày kết thúc học kỳ I ({0})"),
    SEMESTER_DATE_REQUIRED(2026, HttpStatus.BAD_REQUEST, "Chọn {0}"),
    SCHOOL_YEAR_START_LOCKED(2028, HttpStatus.CONFLICT, "Năm học đang hoạt động, không đổi được ngày bắt đầu"),
    SCHOOL_YEAR_END_BEFORE_TODAY(
            2029, HttpStatus.BAD_REQUEST, "Ngày kết thúc năm học đang hoạt động không được trước hôm nay"),
    SCHOOL_YEAR_END_HAS_DATA(2041, HttpStatus.CONFLICT, "Sau ngày {0} còn {1}. Xử lý trước khi rút ngắn năm học"),
    HOLIDAY_OUT_OF_YEAR(2030, HttpStatus.BAD_REQUEST, "Đợt nghỉ \"{0}\" phải nằm trong năm học ({1} – {2})"),
    HOLIDAY_OVERLAP(2031, HttpStatus.BAD_REQUEST, "Đợt nghỉ \"{0}\" trùng ngày với đợt \"{1}\""),
    HOLIDAY_RANGE_INVALID(2032, HttpStatus.BAD_REQUEST, "Đợt nghỉ \"{0}\": ngày bắt đầu không được sau ngày kết thúc"),
    HOLIDAY_TOO_LONG(2033, HttpStatus.BAD_REQUEST, "Đợt nghỉ \"{0}\" dài tối đa {1} ngày"),
    HOLIDAY_HAS_ATTENDANCE(2034, HttpStatus.CONFLICT, "Ngày {0} đã có điểm danh, không đặt thành ngày nghỉ được"),
    SCHOOL_YEAR_PREP_AFTER_START(2035, HttpStatus.BAD_REQUEST, "Ngày mở chuẩn bị phải trước ngày bắt đầu năm học"),
    SCHOOL_YEAR_PREP_BEFORE_PREVIOUS_END(
            2036, HttpStatus.BAD_REQUEST, "Ngày mở chuẩn bị phải sau ngày kết thúc năm học {0} ({1})"),
    SCHOOL_YEAR_PREP_IN_PAST(2037, HttpStatus.BAD_REQUEST, "Ngày mở chuẩn bị không được trước hôm nay"),
    // {0}: học kỳ, {1}: phần bị khóa
    SEMESTER_STARTED(2042, HttpStatus.CONFLICT, "{0} {1}"),
    SEMESTER_DATE_IN_PAST(2043, HttpStatus.BAD_REQUEST, "{0}: ngày mới không được trước hôm nay"),
    // {0}: lý do do module đang dùng học kỳ nêu
    SEMESTER_PLAN_CONFLICT(2044, HttpStatus.CONFLICT, "{0}"),
    SCHOOL_YEAR_PREP_LOCKED(
            2038, HttpStatus.CONFLICT, "Năm học đã bắt đầu hoặc đã kết thúc, không đổi được ngày mở chuẩn bị"),
    ACTIVATION_BEFORE_PREP(
            2039, HttpStatus.CONFLICT, "Năm học chưa tới ngày mở chuẩn bị, chỉ kích hoạt được từ ngày {0}"),
    SCHOOL_YEAR_NOT_PREPARING(
            2040, HttpStatus.CONFLICT, "Năm học {0} chưa tới ngày mở chuẩn bị, lập và sửa kế hoạch từ ngày {1}"),
    SEMESTER_DATES_LOCKED(2027, HttpStatus.CONFLICT, "{0} đã có đánh giá học kỳ, không đổi được ngày của học kỳ này"),

    // ========== 21xx ĐIỂM TRƯỜNG & PHÒNG ==========
    SCHOOL_CONFIG_ACCESS_DENIED(2101, HttpStatus.FORBIDDEN, "Bạn không có quyền xem cấu hình trường"),
    CAMPUS_ACCESS_DENIED(2102, HttpStatus.FORBIDDEN, "Bạn không có quyền với điểm trường này"),
    CAMPUS_NOT_FOUND(2103, HttpStatus.NOT_FOUND, "Không tìm thấy điểm trường"),
    ROOM_NOT_FOUND(2104, HttpStatus.NOT_FOUND, "Không tìm thấy phòng"),
    CAMPUS_CODE_EXISTS(2105, HttpStatus.CONFLICT, "Mã điểm trường đã tồn tại"),
    CAMPUS_NAME_EXISTS(2106, HttpStatus.CONFLICT, "Tên điểm trường đã tồn tại"),
    CAMPUS_SHORT_NAME_EXISTS(2126, HttpStatus.CONFLICT, "Tên ngắn điểm trường đã tồn tại"),
    MAIN_CAMPUS_REQUIRED(
            2107, HttpStatus.CONFLICT, "Trường cần một điểm trường chính, chọn điểm trường chính khác trước"),
    MAIN_CAMPUS_NOT_DELETABLE(2108, HttpStatus.CONFLICT, "Không xóa được điểm trường chính"),
    CAMPUS_HAS_DEPENDENTS(2109, HttpStatus.CONFLICT, "Điểm trường đã có {0}, không xóa được"),
    // Cần chốt 19/11/2026: chỉ xóa điểm trường chưa có dữ liệu, báo rõ còn gì và gợi ý ngừng hoạt động
    CAMPUS_NOT_IN_YEAR(
            2125, HttpStatus.BAD_REQUEST, "Điểm trường không có trong năm học này, thêm điểm trường vào năm trước"),
    CAMPUS_NOT_EMPTY(
            2124, HttpStatus.CONFLICT, "{0} còn {1}, không xóa được. Nếu không dùng nữa, chọn Ngừng hoạt động"),
    MAIN_CAMPUS_NOT_DEACTIVATABLE(2110, HttpStatus.CONFLICT, "Không ngừng hoạt động được điểm trường chính"),
    CAMPUS_HAS_ACTIVE_CLASSES(
            2111,
            HttpStatus.CONFLICT,
            "Điểm trường còn lớp ở năm học đang hoạt động hoặc sắp diễn ra. Chuyển hoặc xóa lớp trước"),
    CAMPUS_HAS_VICE_PRINCIPALS(
            2112,
            HttpStatus.CONFLICT,
            "Điểm trường còn PHT phụ trách: {0}. Gỡ phân công PHT trước khi ngừng hoạt động"),
    CAMPUS_HAS_PEOPLE(2127, HttpStatus.CONFLICT, "Điểm trường còn {0}. Chuyển hoặc kết thúc trước khi ngừng hoạt động"),
    CAMPUS_INACTIVE(2113, HttpStatus.CONFLICT, "Điểm trường đã ngừng hoạt động, chọn điểm trường khác"),
    ROOM_CODE_EXISTS(2114, HttpStatus.CONFLICT, "Điểm trường đã có phòng cùng mã"),
    ROOM_NAME_EXISTS(2115, HttpStatus.CONFLICT, "Điểm trường đã có phòng cùng tên"),
    ROOM_CAPACITY_REQUIRED(2116, HttpStatus.BAD_REQUEST, "Nhập sức chứa của phòng học"),
    ROOM_CAPACITY_BELOW_CLASS_SIZE(
            2117, HttpStatus.CONFLICT, "Lớp đang dùng phòng có sĩ số tối đa {0}, sức chứa không được nhỏ hơn"),
    ROOM_IN_USE_BY_CLASS(2118, HttpStatus.CONFLICT, "Phòng đang là phòng học của {0}, không thể {1}"),
    ROOM_MANAGER_INVALID(2119, HttpStatus.BAD_REQUEST, "Người phụ trách phải là nhân sự của điểm trường này"),
    ROOM_NOT_IN_CAMPUS(2120, HttpStatus.BAD_REQUEST, "Phòng không thuộc điểm trường đã chọn"),
    ROOM_INACTIVE(2121, HttpStatus.CONFLICT, "Phòng đã ngừng sử dụng"),
    ROOM_TAKEN(2122, HttpStatus.CONFLICT, "Phòng đã được lớp khác dùng trong năm học này"),
    ROOM_KITCHEN_MANAGER_INVALID(
            2123, HttpStatus.BAD_REQUEST, "Phụ trách bếp phải là nhân viên bếp, PHT của điểm trường hoặc Hiệu trưởng"),

    // ========== 22xx NHÓM TUỔI & LỚP ==========
    CLASS_ACCESS_DENIED(2201, HttpStatus.FORBIDDEN, "Bạn không có quyền với lớp này"),
    AGE_GROUP_NOT_FOUND(2202, HttpStatus.NOT_FOUND, "Không tìm thấy nhóm tuổi"),
    CLASS_NOT_FOUND(2203, HttpStatus.NOT_FOUND, "Không tìm thấy lớp"),
    AGE_GROUP_NAME_EXISTS(2204, HttpStatus.CONFLICT, "Tên nhóm tuổi đã tồn tại"),
    AGE_RANGE_INVALID(2205, HttpStatus.BAD_REQUEST, "Độ tuổi đến phải lớn hơn độ tuổi từ"),
    AGE_RANGE_OVERLAP(2206, HttpStatus.CONFLICT, "Độ tuổi trùng với nhóm {0}"),
    AGE_GROUP_HAS_DEPENDENTS(2207, HttpStatus.CONFLICT, "Nhóm tuổi đã có {0}, không xóa được"),
    AGE_GROUP_MAX_SIZE_CONFLICT(2208, HttpStatus.CONFLICT, "Không hạ được sĩ số tối đa: {0} đang vượt {1} trẻ"),
    CLASS_NAME_EXISTS(2209, HttpStatus.CONFLICT, "Điểm trường đã có lớp cùng tên trong năm học này"),
    CLASS_YEAR_IMMUTABLE(2210, HttpStatus.BAD_REQUEST, "Không chuyển lớp sang năm học khác được"),
    CLASS_AGE_GROUP_LOCKED(2211, HttpStatus.CONFLICT, "Lớp đã có trẻ, không đổi được nhóm tuổi"),
    CLASS_CAMPUS_LOCKED(2212, HttpStatus.CONFLICT, "Lớp đã có trẻ hoặc giáo viên, không đổi được điểm trường"),
    CLASS_HAS_DEPENDENTS(2213, HttpStatus.CONFLICT, "Lớp đã có {0}, không xóa được"),
    CLASS_MAX_SIZE_OUT_OF_RANGE(2214, HttpStatus.BAD_REQUEST, "Sĩ số tối đa từ {0} đến {1}"),
    COPY_SOURCE_YEAR_INVALID(2215, HttpStatus.BAD_REQUEST, "Chọn năm học khác với năm đang cấu hình để sao chép"),
    CLASS_PLACED_AGE_GROUP_LOCKED(2216, HttpStatus.CONFLICT, "Lớp đã có trẻ được xếp vào, không đổi được nhóm tuổi"),
    CLASS_PLACED_CAMPUS_LOCKED(2217, HttpStatus.CONFLICT, "Lớp đã có trẻ được xếp vào, không đổi được điểm trường"),
    CLASS_HAS_PLACED_CHILDREN(2218, HttpStatus.CONFLICT, "Lớp đã có trẻ được xếp vào năm mới, không xóa được"),
    AGE_GROUP_CREATE_YEAR_NOT_PLANNED(
            2219, HttpStatus.CONFLICT, "Chỉ thêm nhóm tuổi khi năm học ở trạng thái Sắp diễn ra ({0} đang {1})"),
    AGE_GROUP_STANDARD_REQUIRED(2220, HttpStatus.BAD_REQUEST, "Chọn nhóm tuổi chuẩn của Bộ Giáo dục"),
    AGE_GROUP_STANDARD_INVALID(2221, HttpStatus.BAD_REQUEST, "Nhóm tuổi chuẩn không hợp lệ"),
    AGE_GROUP_MAX_EXCEEDS_STANDARD(
            2222, HttpStatus.BAD_REQUEST, "Sĩ số tối đa của {0} không được vượt quá {1} trẻ/lớp"),
    AGE_GROUP_RANGE_LOCKED(
            2225, HttpStatus.CONFLICT, "Nhóm tuổi đã có trẻ ở năm đang hoạt động, không đổi được độ tuổi"),
    AGE_GROUP_MEMBERSHIP_YEAR_NOT_PLANNED(
            2223,
            HttpStatus.CONFLICT,
            "Chỉ thêm hoặc bỏ nhóm tuổi khi năm học ở trạng thái Sắp diễn ra ({0} đang {1})"),
    AGE_GROUP_MEAL_SESSIONS_INVALID(2226, HttpStatus.BAD_REQUEST, "{0} thuộc khối {1}, bữa tại trường gồm: {2}"),
    ASSIGNMENT_YEAR_ENDED(
            2224,
            HttpStatus.CONFLICT,
            "Năm học {0} đã qua ngày kết thúc {1}, không phân công thêm được. Kết thúc năm học rồi phân công ở năm mới"),

    // ========== 23xx PHÂN CÔNG GIÁO VIÊN / TỔ TRƯỞNG ==========
    REPLACEMENT_TEACHER_REQUIRED(2301, HttpStatus.BAD_REQUEST, "Năm học đang hoạt động: chọn giáo viên thay thế"),
    TEACHERS_MUST_DIFFER(2302, HttpStatus.BAD_REQUEST, "Chọn 2 giáo viên khác nhau cho lớp"),
    HOMEROOM_NOT_IN_CLASS(2303, HttpStatus.BAD_REQUEST, "GV phụ trách chính phải là một trong các giáo viên của lớp"),
    TEACHER_WRONG_CAMPUS(2304, HttpStatus.BAD_REQUEST, "Chỉ phân công giáo viên thuộc điểm trường của lớp"),
    TEACHER_ACCOUNT_LOCKED(2305, HttpStatus.CONFLICT, "Tài khoản giáo viên đã bị khóa"),
    TEACHER_ALREADY_ASSIGNED(2306, HttpStatus.CONFLICT, "Giáo viên {0} đang dạy lớp {1}, gỡ ở lớp đó trước"),
    TEAM_LEADER_INVALID(2307, HttpStatus.BAD_REQUEST, "Tổ trưởng phải là giáo viên đang làm việc"),
    STAFF_ASSIGNMENT_NOT_FOUND(2308, HttpStatus.NOT_FOUND, "Không tìm thấy phân công"),
    STAFF_ASSIGNMENT_MANAGE_DENIED(2309, HttpStatus.FORBIDDEN, "Bạn không có quyền quản lý phân công này"),
    CANNOT_CHANGE_OWN_ASSIGNMENTS(2310, HttpStatus.BAD_REQUEST, "Không tự thay đổi phân công của chính mình"),
    ACCOUNT_NOT_ASSIGNABLE(2311, HttpStatus.BAD_REQUEST, "Tài khoản này không phân công được"),
    ROLE_HAS_NO_ASSIGNMENT(2312, HttpStatus.BAD_REQUEST, "Vai trò này không có phân công nhân sự"),
    PRINCIPAL_ASSIGNMENT_SCHOOL_WIDE(
            2313, HttpStatus.BAD_REQUEST, "Phân công Hiệu trưởng áp dụng toàn trường, không chọn điểm trường hay lớp"),
    ASSIGNMENT_CAMPUS_REQUIRED(2314, HttpStatus.BAD_REQUEST, "Vai trò này phải phân công theo điểm trường"),
    ASSIGNMENT_CLASS_REQUIRED(2315, HttpStatus.BAD_REQUEST, "Giáo viên phải được phân công vào một lớp"),
    ASSIGNMENT_END_BEFORE_START(2316, HttpStatus.BAD_REQUEST, "Ngày kết thúc phân công không được trước ngày bắt đầu"),
    ASSIGNMENT_OVERLAP(2317, HttpStatus.CONFLICT, "Nhân sự đã có phân công còn hiệu lực cho phạm vi này"),
    ASSIGNMENT_ALREADY_ENDED(2318, HttpStatus.CONFLICT, "Phân công đã kết thúc"),
    TEAM_LEADER_ASSIGNMENT_NOT_HERE(
            2319, HttpStatus.BAD_REQUEST, "Phân công Tổ trưởng thực hiện ở màn phân công giáo viên theo năm học"),
    VICE_PRINCIPAL_INVALID(2322, HttpStatus.BAD_REQUEST, "Chỉ phân công tài khoản Phó hiệu trưởng"),
    VICE_PRINCIPAL_ACCOUNT_LOCKED(2323, HttpStatus.CONFLICT, "Tài khoản Phó hiệu trưởng đã bị khóa"),
    SUBSTITUTE_TEACHER_ONLY(2320, HttpStatus.BAD_REQUEST, "Chỉ phân công giáo viên mới chọn được dạy thay"),
    SUBSTITUTE_END_DATE_REQUIRED(2321, HttpStatus.BAD_REQUEST, "Phân công dạy thay phải có ngày kết thúc"),
    TEACHER_END_VIA_CLASS(
            2324,
            HttpStatus.BAD_REQUEST,
            "Thay hoặc gỡ giáo viên của lớp tại màn Phân công giáo viên (năm đang học lớp phải còn giáo viên)"),
    ASSIGNMENT_END_IN_PAST(2325, HttpStatus.BAD_REQUEST, "Không kết thúc phân công lùi về trước hôm qua"),
    STAFF_ACCOUNT_LOCKED(2326, HttpStatus.CONFLICT, "Tài khoản nhân sự đã bị khóa"),
    CLASS_NEEDS_TWO_TEACHERS(2328, HttpStatus.BAD_REQUEST, "Mỗi lớp phải có ít nhất 2 giáo viên đứng lớp"),
    HOMEROOM_REQUIRED(2329, HttpStatus.BAD_REQUEST, "Chọn GV phụ trách chính trong các giáo viên của lớp"),
    CLASS_TOO_MANY_TEACHERS(2335, HttpStatus.BAD_REQUEST, "Mỗi lớp tối đa 3 giáo viên đứng lớp"),
    SUBSTITUTE_REPLACED_REQUIRED(2330, HttpStatus.BAD_REQUEST, "Chọn giáo viên được dạy thay"),
    SUBSTITUTE_REPLACED_NOT_IN_CLASS(
            2331, HttpStatus.BAD_REQUEST, "Giáo viên được dạy thay phải đang đứng lớp này vào ngày bắt đầu"),
    SUBSTITUTE_IS_CLASS_TEACHER(2332, HttpStatus.BAD_REQUEST, "Giáo viên đứng lớp này không dạy thay cho lớp mình"),
    SUBSTITUTE_ALREADY_COVERED(
            2333, HttpStatus.CONFLICT, "Giáo viên này đã có người dạy thay trong khoảng ngày đã chọn"),
    SUBSTITUTE_TEACHER_BUSY(2334, HttpStatus.CONFLICT, "GV đang dạy thay lớp khác trong khoảng ngày này"),
    // {0}: tên lớp gốc, {1}: số GV còn lại, {2}: ngày
    SUBSTITUTE_HOME_CLASS_SHORT(
            2336, HttpStatus.CONFLICT, "{0} sẽ chỉ còn {1} giáo viên ngày {2}. Cử người dạy thay cho lớp đó trước"),
    SUBSTITUTE_COVER_STILL_NEEDED(
            2337, HttpStatus.CONFLICT, "{0} còn giáo viên đang đi dạy thay ngày {1}, chưa kết thúc được đợt này"),
    VICE_PRINCIPAL_CAMPUS_TAKEN(
            2327,
            HttpStatus.CONFLICT,
            "Điểm trường này đã có Phó hiệu trưởng phụ trách. Đổi người đó sang điểm trường khác trước"),

    // ========== 24xx XẾP LỚP & CHUYỂN NĂM ==========
    PLACEMENT_ACCESS_DENIED(2401, HttpStatus.FORBIDDEN, "Bạn không có quyền xếp lớp"),
    CHILD_NOT_IN_ACTIVE_YEAR(2402, HttpStatus.BAD_REQUEST, "Trẻ {0} không thuộc lớp nào của năm học đang hoạt động"),
    CLASS_WITHOUT_AGE_GROUP(2403, HttpStatus.BAD_REQUEST, "{0} chưa có nhóm tuổi, cập nhật lớp trước khi xếp"),
    GRADUATION_NOT_ALLOWED(2404, HttpStatus.BAD_REQUEST, "Chỉ trẻ thuộc nhóm tuổi lớn nhất được ra trường"),
    OLDEST_GROUP_GRADUATE_OR_STAY(2405, HttpStatus.BAD_REQUEST, "Trẻ nhóm tuổi lớn nhất chỉ chọn Ra trường hoặc Ở lại"),
    TARGET_CLASS_REQUIRED(2406, HttpStatus.BAD_REQUEST, "Chọn lớp của năm học mới"),
    PLACEMENT_WRONG_AGE_GROUP(2407, HttpStatus.BAD_REQUEST, "{0} không đúng nhóm tuổi cho lựa chọn {1}"),
    PLACEMENT_CLASS_FULL(2408, HttpStatus.CONFLICT, "Vượt sĩ số tối đa: {0}"),
    PLACEMENT_YEAR_NOT_UPCOMING(2409, HttpStatus.CONFLICT, "Chỉ xếp lớp cho năm học chưa bắt đầu"),
    PREP_YEAR_NOT_OPEN(2412, HttpStatus.CONFLICT, "Năm học {0} chưa tới ngày mở chuẩn bị ({1})"),
    NO_ACTIVE_YEAR_TO_MOVE_FROM(2410, HttpStatus.CONFLICT, "Không có năm học đang hoạt động để chuyển trẻ"),
    PLACEMENT_NOT_NEXT_YEAR(2411, HttpStatus.CONFLICT, "Chỉ xếp lớp cho năm học kế tiếp {0}"),
    PLACEMENT_CHILD_LEAVING(
            2418, HttpStatus.CONFLICT, "{0} nghỉ học từ {1}, không học năm học mới nên chỉ chọn Nghỉ học"),
    PLACEMENT_NOT_OPEN(2417, HttpStatus.CONFLICT, "Xếp lớp năm học mới mở từ {0} (kết thúc học kỳ II năm học {1})"),
    PLACEMENT_CHILD_ALREADY_ENROLLED(
            2413, HttpStatus.CONFLICT, "{0} đang có lớp, không vào lớp năm học mới theo đăng ký tiếp nhận được"),
    PLACEMENT_ADMISSION_WRONG_CAMPUS(2415, HttpStatus.BAD_REQUEST, "Lớp {0} không thuộc điểm trường đăng ký của {1}"),
    PLACEMENT_ADMISSION_WRONG_AGE_GROUP(2416, HttpStatus.BAD_REQUEST, "{0} ({1} tháng) không thuộc nhóm tuổi của {2}"),
    CHILD_PLANNED_FOR_NEXT_YEAR(
            2414, HttpStatus.CONFLICT, "{0} đã đăng ký cho năm học sắp tới, xếp lớp tại màn Xếp lớp năm học mới"),

    // ========== 30xx HỒ SƠ TRẺ ==========
    CHILD_ACCESS_DENIED(3001, HttpStatus.FORBIDDEN, "Bạn không có quyền xem thông tin trẻ này"),
    CHILD_NOT_FOUND(3002, HttpStatus.NOT_FOUND, "Không tìm thấy trẻ"),
    CHILD_NOT_IN_CLASS(3003, HttpStatus.NOT_FOUND, "Trẻ không thuộc danh sách lớp hiện tại"),
    GUARDIAN_ALREADY_LINKED(3004, HttpStatus.CONFLICT, "Phụ huynh đã được liên kết với trẻ"),
    GUARDIAN_LINK_NOT_FOUND(3005, HttpStatus.NOT_FOUND, "Không tìm thấy liên kết phụ huynh"),
    CHILD_GUARDIAN_MANAGE_DENIED(3006, HttpStatus.FORBIDDEN, "Bạn không có quyền quản lý phụ huynh của trẻ này"),
    GUARDIAN_ACCOUNT_CONFIRMATION_REQUIRED(
            3007,
            HttpStatus.CONFLICT,
            "Số điện thoại đã có tài khoản, hãy tra số và xác nhận đúng người trước khi liên kết"),
    // CHD-04: trùng họ tên, ngày sinh và CCCD của một phụ huynh với trẻ đang học / chờ xếp lớp
    CHILD_DUPLICATE(
            3008,
            HttpStatus.CONFLICT,
            "Hồ sơ trẻ này đã tồn tại (trùng họ tên, ngày sinh và phụ huynh). Xem lại hồ sơ đã có."),
    CHILD_DUPLICATE_LEFT(
            3020,
            HttpStatus.CONFLICT,
            "Trẻ đã có hồ sơ ở trạng thái Đã nghỉ học. Mở lại hồ sơ cũ thay vì tạo hồ sơ mới."),
    // AUTH-18: một người một tài khoản; data = các ô CCCD/SĐT lệch (guardians.{i}.idNumber|phone)
    GUARDIAN_IDENTITY_CONFLICT(
            3009,
            HttpStatus.CONFLICT,
            "Số CCCD hoặc số điện thoại đã thuộc phụ huynh khác. Kiểm tra các ô được đánh dấu."),
    CHILD_NOT_LEFT(3010, HttpStatus.CONFLICT, "Trẻ chưa nghỉ học, không cần mở lại hồ sơ"),
    // G94-180/CHD-03: trẻ đã nghỉ học chỉ mở lại hồ sơ, không sửa, không cho nghỉ lần nữa
    CHILD_ALREADY_LEFT(3011, HttpStatus.CONFLICT, "Trẻ đã nghỉ học. Mở lại hồ sơ trước khi thay đổi."),
    // G94-180/AUTH-21 (2026-11-11): yêu cầu đổi SĐT cho phụ huynh không có trên hồ sơ trẻ này
    CHILD_GUARDIAN_NOT_FOUND(3012, HttpStatus.NOT_FOUND, "Không tìm thấy phụ huynh trên hồ sơ trẻ. Tải lại hồ sơ."),
    // CHD-11 (2026-11-15): GV sửa hồ sơ, khai báo sức khỏe ⇒ gửi yêu cầu, HT/PHT điểm trường duyệt mới ghi
    CHILD_PROFILE_CHANGE_NEEDS_APPROVAL(
            3013, HttpStatus.CONFLICT, "Giáo viên gửi yêu cầu sửa hồ sơ để Hiệu trưởng hoặc Phó hiệu trưởng duyệt"),
    CHILD_PROFILE_CHANGE_NOT_FOUND(3014, HttpStatus.NOT_FOUND, "Không tìm thấy yêu cầu sửa hồ sơ trẻ"),
    CHILD_PROFILE_CHANGE_NOT_PENDING(3015, HttpStatus.CONFLICT, "Yêu cầu sửa hồ sơ trẻ đã được xử lý"),
    CHILD_PROFILE_CHANGE_DECIDE_DENIED(
            3016, HttpStatus.FORBIDDEN, "Bạn không có quyền duyệt yêu cầu sửa hồ sơ của trẻ này"),
    // G94-180/CHD-03 (user chốt 2026-11-25): hủy lịch nghỉ khi trẻ không có lịch (lịch đã tới ngày: 3019)
    CHILD_NO_SCHEDULED_LEAVE(3017, HttpStatus.CONFLICT, "Trẻ không có lịch nghỉ học chưa tới ngày"),
    // G94-180/CHD-04: năm mới kích hoạt trước ngày nghỉ đã coi trẻ là nghỉ (không lớp năm mới, khóa phụ huynh)
    CHILD_LEAVE_LOCKED_BY_NEW_YEAR(
            3018,
            HttpStatus.CONFLICT,
            "Năm học mới đã kích hoạt khi trẻ có lịch nghỉ nên trẻ không có lớp năm mới. Không hủy được lịch nghỉ; sau"
                    + " ngày nghỉ dùng \"Mở lại hồ sơ\" để nhận lại trẻ"),
    // G94-180/CHD-03: hủy lịch khi lịch đã tới ngày mà job chưa áp ⇒ áp lịch ngay rồi báo
    CHILD_LEAVE_ALREADY_DUE(3019, HttpStatus.CONFLICT, "Đã tới ngày nghỉ: trẻ đã nghỉ học từ {0}"),

    // ========== 40xx ĐIỂM DANH ==========
    CUTOFF_DATE_OUT_OF_YEAR(4001, HttpStatus.BAD_REQUEST, "Ngày áp dụng phải nằm trong năm học {0}"),
    CUTOFF_UNCHANGED(4002, HttpStatus.BAD_REQUEST, "Giờ chốt và ngày áp dụng chưa thay đổi"),
    CUTOFF_DATE_PAST(4029, HttpStatus.BAD_REQUEST, "Giờ chốt mới chỉ áp dụng từ hôm nay trở đi"),
    ATTENDANCE_SUMMARY_ACCESS_DENIED(4003, HttpStatus.FORBIDDEN, "Bạn không có quyền xem tổng hợp điểm danh"),
    ATTENDANCE_YEAR_NOT_ACTIVE(
            4004, HttpStatus.CONFLICT, "Lớp thuộc năm học đã kết thúc hoặc chưa bắt đầu, chỉ xem được"),
    NOT_SCHOOL_DAY(4005, HttpStatus.BAD_REQUEST, "Ngày đã chọn không phải ngày học"),
    ATTENDANCE_TODAY_ONLY(4006, HttpStatus.BAD_REQUEST, "Chỉ điểm danh được cho ngày hôm nay"),
    ATTENDANCE_LOCKED(4007, HttpStatus.CONFLICT, "Điểm danh và báo ăn đã khóa sau {0}"),
    CHILD_LIST_MISMATCH(4008, HttpStatus.BAD_REQUEST, "Danh sách trẻ đã thay đổi, tải lại trang rồi điểm danh lại"),
    ATTENDANCE_NOT_OPEN_YET(4044, HttpStatus.CONFLICT, "Chưa tới giờ đón trẻ, điểm danh được từ {0}"),
    UNLOCK_ACCESS_DENIED(4009, HttpStatus.FORBIDDEN, "Bạn không có quyền mở lại điểm danh"),
    UNLOCK_NO_TEACHER(4045, HttpStatus.CONFLICT, "Lớp không có giáo viên ngày này, chưa mở lại được điểm danh"),
    ATTENDANCE_UNLOCK_NOT_FOUND(4010, HttpStatus.NOT_FOUND, "Không tìm thấy lần mở lại điểm danh"),
    UNLOCK_YEAR_NOT_ACTIVE(4011, HttpStatus.CONFLICT, "Chỉ mở lại lớp thuộc năm học đang hoạt động"),
    UNLOCK_DATE_OUT_OF_RANGE(4012, HttpStatus.BAD_REQUEST, "Chọn một ngày học từ đầu năm học đến hôm nay"),
    DAY_NOT_LOCKED_YET(4013, HttpStatus.CONFLICT, "Chưa đến giờ khóa, giáo viên vẫn điểm danh được"),
    UNLOCK_DEADLINE_INVALID(
            4014, HttpStatus.BAD_REQUEST, "Chọn hạn mở lại sau thời điểm hiện tại và không quá ngày kết thúc năm học"),
    UNLOCK_ALREADY_ACTIVE(4015, HttpStatus.CONFLICT, "Lớp/ngày này đang có lần mở lại còn hiệu lực"),
    UNLOCK_ALREADY_ENDED(4016, HttpStatus.CONFLICT, "Lần mở lại này đã hết hiệu lực"),
    LEAVE_AFTER_CUTOFF(4017, HttpStatus.CONFLICT, "Đã qua giờ chốt, hôm nay chỉ báo nghỉ được buổi chiều"),
    LEAVE_TOO_LONG(4028, HttpStatus.BAD_REQUEST, "Một đơn nghỉ tối đa {0} ngày, hãy chia thành nhiều đơn"),
    LEAVE_ATTENDANCE_LOCKED(4027, HttpStatus.CONFLICT, "Phụ huynh cần hủy đơn nghỉ trước giờ chốt để điểm danh lại"),
    LEAVE_NOT_GUARDIAN(4026, HttpStatus.FORBIDDEN, "Bạn chỉ báo nghỉ được cho con mình"),
    LEAVE_DATE_RANGE_INVALID(4019, HttpStatus.BAD_REQUEST, "Ngày kết thúc không được trước ngày bắt đầu"),
    LEAVE_DATE_IN_PAST(4020, HttpStatus.BAD_REQUEST, "Không báo nghỉ cho ngày đã qua"),
    LEAVE_NO_SCHOOL_DAY(4021, HttpStatus.BAD_REQUEST, "Khoảng đã chọn không có ngày học nào"),
    LEAVE_OVERLAP(4022, HttpStatus.CONFLICT, "Đã có đơn nghỉ trùng ngày {0}"),
    LEAVE_NOT_FOUND(4023, HttpStatus.NOT_FOUND, "Không tìm thấy đơn nghỉ"),
    LEAVE_CANNOT_CANCEL(4024, HttpStatus.CONFLICT, "Các ngày của đơn đã qua giờ chốt, không hủy được"),
    LEAVE_CHILD_NO_CLASS(4025, HttpStatus.BAD_REQUEST, "Trẻ chưa có lớp trong năm học đang hoạt động vào ngày {0}"),
    // ATT-12, ATT-13 (Cần chốt 18/11/2026): nghỉ nửa buổi
    LEAVE_AFTERNOON_NOTICE_CLOSED(
            4032,
            HttpStatus.CONFLICT,
            "Đã tới giờ bắt đầu buổi chiều ({0}), không gửi hoặc hủy báo nghỉ chiều hôm nay"),
    LEAVE_OUTSIDE_SCHOOL_YEAR(4034, HttpStatus.BAD_REQUEST, "Đơn nghỉ phải nằm trong năm học ({0} – {1})"),
    LEAVE_CHILD_ABSENT_TODAY(4033, HttpStatus.CONFLICT, "Trẻ đã được điểm danh vắng hôm nay, không cần báo nghỉ chiều"),
    // ATT-04 (Cần chốt 21/12/2026): trẻ đã được điểm danh có mặt hôm nay thì không báo nghỉ cả ngày hoặc buổi sáng
    LEAVE_CHILD_PRESENT_TODAY(
            4046,
            HttpStatus.CONFLICT,
            "Trẻ đã được điểm danh có mặt hôm nay, không báo nghỉ cả ngày hoặc buổi sáng được. Hãy báo nghỉ buổi chiều hoặc gửi đơn từ ngày mai"),
    ATTENDANCE_DATE_OUT_OF_YEAR(4043, HttpStatus.BAD_REQUEST, "Ngày điểm danh phải nằm trong năm học của lớp"),
    LEAVE_CHILD_LEAVING(4035, HttpStatus.CONFLICT, "Trẻ nghỉ học từ {0}, không gửi đơn nghỉ cho các ngày từ ngày này"),
    CUTOFF_FIRST_FROM_YEAR_START(
            4040, HttpStatus.BAD_REQUEST, "Giờ chốt đầu tiên của năm học phải áp dụng từ ngày bắt đầu năm học {0}"),
    CUTOFF_NOT_SCHEDULED(4041, HttpStatus.CONFLICT, "Chỉ hủy được lịch giờ chốt chưa tới ngày áp dụng"),
    CUTOFF_FIRST_NOT_CANCELLABLE(
            4042,
            HttpStatus.CONFLICT,
            "Không hủy được giờ chốt đầu tiên của năm học; muốn đổi thì lưu giờ khác cho ngày đó"),
    CUTOFF_CHANGE_TOO_LATE(
            4039,
            HttpStatus.CONFLICT,
            "Hôm nay đã qua giờ chốt, giờ chốt mới chỉ áp dụng từ ngày mai (không đổi giờ chốt giữa ngày)"),
    CUTOFF_LATEST_ARRIVAL_INVALID(4030, HttpStatus.BAD_REQUEST, "Giờ đến muộn nhất buổi chiều phải sau giờ chốt {0}"),
    ATTENDANCE_ARRIVAL_NOT_ALLOWED(
            4036, HttpStatus.CONFLICT, "Chỉ ghi Đã đến cho trẻ vắng buổi sáng chưa đến, từ {0} đến trước {1}"),
    ATTENDANCE_FULL_DAY_FIX_NOT_ALLOWED(
            4037,
            HttpStatus.CONFLICT,
            "Chỉ sửa có mặt cả ngày cho trẻ bị ghi vắng sáng không phép rồi đến chiều, khi ngày đã được mở lại"),
    ATTENDANCE_PART_REQUIRES_UNLOCK(
            4038,
            HttpStatus.BAD_REQUEST,
            "Chọn Cả ngày / Chỉ sáng / Chỉ chiều chỉ khi ngày đã được mở lại và trẻ Có mặt"),
    ATTENDANCE_EXCUSED_NOT_ALLOWED(
            4018,
            HttpStatus.BAD_REQUEST,
            "Vắng có phép chỉ được ghi khi phụ huynh gửi đơn nghỉ, chọn Có mặt hoặc Vắng không phép"),

    // ========== 41xx ĐÓN TRẺ ==========
    PICKUP_CHILD_NOT_FOUND(4101, HttpStatus.NOT_FOUND, "Không tìm thấy trẻ hoặc bạn không có quyền trả trẻ này"),
    PICKUP_ACCESS_DENIED(4102, HttpStatus.FORBIDDEN, "Chỉ giáo viên phụ trách lớp được xem và trả trẻ của lớp"),
    PICKUP_YEAR_NOT_ACTIVE(4103, HttpStatus.BAD_REQUEST, "Đón trẻ chỉ theo lớp của năm học đang hoạt động"),
    PICKUP_DATE_INVALID(
            4104,
            HttpStatus.BAD_REQUEST,
            "Chọn ngày từ đầu năm học đang hoạt động tới hôm nay, không chọn ngày tương lai"),
    PICKUP_CHILD_NOT_PRESENT(4105, HttpStatus.CONFLICT, "Trẻ chưa được điểm danh có mặt hôm nay"),
    PICKUP_CHILD_ABSENT(4106, HttpStatus.CONFLICT, "Trẻ được điểm danh vắng hôm nay"),
    PICKUP_ALREADY_HANDED_OVER(4107, HttpStatus.CONFLICT, "Trẻ đã được trả cho người đón hôm nay"),
    // AUTH-04 (Cần chốt 24/11/2026): API phụ huynh xem điểm danh, sức khỏe đầu ngày của con
    PARENT_CHILD_FORBIDDEN(4108, HttpStatus.FORBIDDEN, "Bạn chỉ xem được thông tin của con mình"),
    PARENT_RANGE_INVALID(4109, HttpStatus.BAD_REQUEST, "Chọn khoảng ngày trong một năm học, tối đa {0} ngày"),

    // ========== 50xx SỨC KHỎE ==========
    HEALTH_OVERVIEW_ACCESS_DENIED(5001, HttpStatus.FORBIDDEN, "Bạn không có quyền xem tổng hợp sức khỏe"),
    HEALTH_YEAR_NOT_ACTIVE(5002, HttpStatus.CONFLICT, "Lớp không thuộc năm học đang hoạt động"),
    HEALTH_TODAY_ONLY(5003, HttpStatus.BAD_REQUEST, "Chỉ ghi nhận sức khỏe cho ngày hôm nay"),
    HEALTH_CHILD_NOT_PRESENT(5004, HttpStatus.CONFLICT, "Chỉ ghi nhận cho trẻ đã lưu Có mặt trong ngày hôm nay"),
    HEALTH_NOTE_REQUIRED(5005, HttpStatus.BAD_REQUEST, "Ghi biểu hiện hoặc ghi chú cần lưu ý"),
    HEALTH_ACTIONS_NOT_ALLOWED(5006, HttpStatus.BAD_REQUEST, "Chỉ ghi xử trí khi có dấu hiệu cần lưu ý"),
    HEALTH_REFERRAL_INCOMPLETE(5007, HttpStatus.BAD_REQUEST, "Nhập nơi chuyển trẻ đến và giờ chuyển"),
    HEALTH_CHILD_PICKED_UP(5008, HttpStatus.CONFLICT, "Trẻ đã được trả cho phụ huynh, không ghi thêm được"),
    HEALTH_CHECK_NOT_FOUND(5009, HttpStatus.NOT_FOUND, "Không tìm thấy đợt khám hoặc kỳ cân đo"),
    HEALTH_CHECK_ACCESS_DENIED(
            5010, HttpStatus.FORBIDDEN, "Bạn không có quyền quản lý đợt khám, kỳ cân đo của điểm trường này"),
    HEALTH_CHECK_CAMPUS_BUSY(
            5011,
            HttpStatus.CONFLICT,
            "Điểm trường đang có {0} \"{1}\" chưa đóng. Đóng hoặc hủy trước khi tạo hoặc mở lại"),
    HEALTH_CHECK_ENDED(5012, HttpStatus.CONFLICT, "Đợt khám/kỳ cân đo đã đóng hoặc đã hủy, không thay đổi được"),
    HEALTH_CHECK_HAS_RESULTS(5013, HttpStatus.CONFLICT, "Đã có kết quả nên không hủy được. Đóng thay vì hủy"),
    HEALTH_CHECK_NOT_IN_PROGRESS(5014, HttpStatus.CONFLICT, "Chỉ đóng được đợt khám/kỳ cân đo đang diễn ra"),
    HEALTH_CHECK_NOT_CLOSED(5015, HttpStatus.CONFLICT, "Chỉ mở lại được đợt khám/kỳ cân đo đã đóng"),
    HEALTH_CHECK_RESULT_OUTSIDE_DATES(5016, HttpStatus.BAD_REQUEST, "Đã có kết quả ngày {0} nằm ngoài khoảng ngày mới"),
    HEALTH_ROUND_REQUIRED(
            5017,
            HttpStatus.BAD_REQUEST,
            "Chỉ nhập số đo trong kỳ cân đo của điểm trường; kết quả đợt khám nhập bằng phiếu khám"),
    HEALTH_ROUND_NOT_OPEN(
            5018, HttpStatus.CONFLICT, "Kỳ cân đo chưa bắt đầu, đã đóng hoặc đã hủy; không nhập hay sửa được số đo"),
    HEALTH_MEASUREMENT_EXISTS(5019, HttpStatus.CONFLICT, "Trẻ đã có số đo trong kỳ này. Sửa lần đo đã có"),
    // Ngày đo do hệ thống ghi, GV không chọn được ngày khác (HLT-01, 2026-11-04)
    HEALTH_MEASUREMENT_DATE_TAKEN(
            5020, HttpStatus.CONFLICT, "Ngày đo {0} trẻ đã có kết quả đo khác. Báo Hiệu trưởng hoặc Phó hiệu trưởng"),
    // 5021 (ngày đo ngoài kỳ) đã bỏ 2026-11-04: ngày đo hệ thống ghi luôn trong kỳ; không dùng lại mã
    HEALTH_MEASUREMENT_NOT_FOUND(5022, HttpStatus.NOT_FOUND, "Không tìm thấy lần đo"),
    HEALTH_MEASUREMENT_ACCESS_DENIED(
            5023, HttpStatus.FORBIDDEN, "Chỉ giáo viên phụ trách lớp của trẻ được nhập hoặc sửa số đo"),
    HEALTH_EDIT_REASON_REQUIRED(5024, HttpStatus.BAD_REQUEST, "Nhập lý do sửa số đo đã công bố"),
    HEALTH_RECORD_ACCESS_DENIED(5025, HttpStatus.FORBIDDEN, "Bạn không có quyền xem sổ sức khỏe của trẻ này"),
    HEALTH_CHECK_DATES_INVALID(5026, HttpStatus.BAD_REQUEST, "Ngày kết thúc không được trước ngày bắt đầu"),
    HEALTH_EXAM_NOT_FOUND(5027, HttpStatus.NOT_FOUND, "Không tìm thấy phiếu khám của trẻ trong đợt này"),
    HEALTH_EXAM_ROUND_REQUIRED(
            5028, HttpStatus.BAD_REQUEST, "Kỳ cân đo không dùng phiếu khám. Nhập số đo ở Sổ sức khỏe của trẻ"),
    HEALTH_EXAM_ACCESS_DENIED(
            5029, HttpStatus.FORBIDDEN, "Chỉ giáo viên phụ trách lớp của trẻ được nhập hoặc sửa phiếu khám"),
    HEALTH_EXAM_LOCKED(
            5030,
            HttpStatus.CONFLICT,
            "Đợt khám đã đóng hoặc chưa bắt đầu. Hiệu trưởng mở lại đợt nếu cần nhập hoặc sửa phiếu"),
    HEALTH_EXAM_CONCLUDED(
            5031, HttpStatus.CONFLICT, "Phiếu đã có kết luận. Lưu lại kết luận kèm lý do sửa thay vì lưu nháp"),
    HEALTH_EXAM_MODE_CHANGED(
            5032, HttpStatus.CONFLICT, "Mẫu kết luận của phiếu khám đã thay đổi. Tải lại phiếu khám rồi lưu lại"),
    HEALTH_EXAM_INCOMPLETE(5033, HttpStatus.BAD_REQUEST, "Phiếu chưa đủ thông tin. Kiểm tra các ô được đánh dấu"),
    HEALTH_MEASUREMENT_IS_EXAM(5034, HttpStatus.CONFLICT, "Kết quả này là phiếu khám. Sửa ở trang phiếu khám của đợt"),
    // 5035–5039 của phiếu theo dõi sức khỏe đã bỏ (HLT-16, 2026-11-04); không dùng lại mã
    HEALTH_INTERPRETATION_NOT_FOUND(5040, HttpStatus.NOT_FOUND, "Không tìm thấy bản giải thích xu hướng sức khỏe"),
    HEALTH_INTERPRETATION_APPROVE_DENIED(
            5041, HttpStatus.FORBIDDEN, "Chỉ giáo viên chủ nhiệm lớp của trẻ được duyệt giải thích xu hướng"),
    HEALTH_INTERPRETATION_ANALYZE_DENIED(
            5046, HttpStatus.FORBIDDEN, "Chỉ giáo viên của lớp được phân tích, sửa nháp xu hướng sức khỏe của trẻ"),
    // Ngày đo, ngày khám thứ 2–6 trẻ có điểm danh vắng (HLT-01, user chốt 2026-11-24)
    HEALTH_CHILD_ABSENT(5042, HttpStatus.CONFLICT, "Trẻ vắng ngày {0} (điểm danh). Nhập khi trẻ có mặt."),
    HEALTH_ENTRY_NOT_FOUND(5043, HttpStatus.NOT_FOUND, "Không tìm thấy lần ghi nhận sức khỏe"),
    HEALTH_ENTRY_ALREADY_MISTAKEN(5044, HttpStatus.CONFLICT, "Lần ghi nhận này đã được đánh dấu ghi nhầm"),
    HEALTH_MISTAKE_CLOSED(5045, HttpStatus.CONFLICT, "Chỉ đánh dấu ghi nhầm trong ngày ghi và trước khi trả trẻ"),

    // ========== 60xx DINH DƯỠNG (BÁO ĂN & SỔ BÁO ĂN) ==========
    MEAL_SESSION_NOT_SERVED(6001, HttpStatus.BAD_REQUEST, "Bữa ăn không thuộc nhóm tuổi của lớp, chọn lại bữa ăn"),
    ABSENT_CHILD_NO_MEAL(6002, HttpStatus.BAD_REQUEST, "Trẻ vắng mặt không thể đăng ký suất ăn"),
    MEAL_COUNT_ACCESS_DENIED(6003, HttpStatus.FORBIDDEN, "Bạn không có quyền với sổ báo ăn này"),
    MEAL_COUNT_NOT_FOUND(6004, HttpStatus.NOT_FOUND, "Không tìm thấy sổ báo ăn"),
    MEAL_COUNT_NOT_LOCKED_YET(
            6078, HttpStatus.CONFLICT, "Chưa tới giờ chốt điểm danh, chưa xác nhận được số suất của ngày này"),
    MEAL_COUNT_ALREADY_CONFIRMED(6005, HttpStatus.CONFLICT, "Sổ báo ăn bữa này đã được xác nhận"),
    MEAL_COUNT_UNCHANGED(6006, HttpStatus.BAD_REQUEST, "Số suất chưa thay đổi"),
    MEAL_COUNT_YEAR_READ_ONLY(6007, HttpStatus.CONFLICT, "Năm học không hoạt động, sổ báo ăn chỉ xem"),
    HALF_DAY_LEAVE_MEAL(6044, HttpStatus.BAD_REQUEST, "Trẻ nghỉ buổi {0}, không báo bữa {1}"),
    MEAL_COUNT_NORMAL_NOT_EDITABLE(
            6008,
            HttpStatus.CONFLICT,
            "Không sửa tay suất thường; số sai thì mở lại điểm danh để giáo viên sửa. Chỉ điều chỉnh được suất thay thế"),
    MEAL_COUNT_ATTENDANCE_INCOMPLETE(
            6009,
            HttpStatus.CONFLICT,
            "Còn lớp chưa điểm danh đủ trẻ: {0}. Mở lại điểm danh để giáo viên hoàn tất rồi xác nhận"),
    MEAL_COUNT_PAST_DAY(6073, HttpStatus.CONFLICT, "Sổ báo ăn ngày đã qua chỉ xem, không xác nhận lại"),
    MEAL_COUNT_CHANGED_SINCE_VIEW(
            6074,
            HttpStatus.CONFLICT,
            "Số suất vừa thay đổi (giáo viên sửa điểm danh hoặc có điều chỉnh). Tải lại để xem số mới rồi xác nhận"),
    MEAL_SUBSTITUTE_EXCEEDS_EATING(
            6075, HttpStatus.BAD_REQUEST, "Suất thay thế không được nhiều hơn số trẻ ăn bữa đó của lớp"),
    MEAL_PLAN_WEEK_PAST(6076, HttpStatus.CONFLICT, "Tuần {0} đã qua, không lưu hoặc công bố được thực đơn"),
    MEAL_PHOTO_NOT_SCHOOL_DAY(6077, HttpStatus.CONFLICT, "Hôm nay không phải ngày học, không đăng ảnh bữa ăn"),
    FOOD_NOT_FOUND(6010, HttpStatus.NOT_FOUND, "Không tìm thấy thực phẩm"),
    FOOD_CODE_DUPLICATED(6011, HttpStatus.CONFLICT, "Mã thực phẩm {0} đã tồn tại"),
    NUTRIENT_SOURCE_REQUIRED(6012, HttpStatus.BAD_REQUEST, "Cần ghi nguồn số liệu dinh dưỡng của thực phẩm"),
    ALLERGEN_INVALID(6013, HttpStatus.BAD_REQUEST, "Chất gây dị ứng không hợp lệ"),
    FOOD_IMPORT_INVALID(6014, HttpStatus.BAD_REQUEST, "Dữ liệu nhập chưa lưu vì có lỗi: {0}"),
    FOOD_NAME_DUPLICATED(6108, HttpStatus.CONFLICT, "Đã có thực phẩm cùng tên: {0}"),
    DISH_NAME_DUPLICATED(6109, HttpStatus.CONFLICT, "Đã có món cùng tên: {0}"),
    DISH_NOT_FOUND(6015, HttpStatus.NOT_FOUND, "Không tìm thấy món ăn"),
    DISH_CODE_DUPLICATED(6016, HttpStatus.CONFLICT, "Mã món {0} đã tồn tại"),
    DISH_REFERENCE_READ_ONLY(
            6017, HttpStatus.CONFLICT, "Món tham khảo chỉ xem, hãy sao chép thành món của trường để sửa"),
    DISH_INGREDIENT_INVALID(6018, HttpStatus.BAD_REQUEST, "Định lượng món không hợp lệ: {0}"),
    MEAL_CONFIG_NOT_FOUND(6019, HttpStatus.NOT_FOUND, "Không tìm thấy cấu hình nhóm tuổi"),
    MEAL_CONFIG_LOCKED(6020, HttpStatus.CONFLICT, "Cấu hình đã có hiệu lực, chỉ xem; hãy tạo bản mới từ ngày sau"),
    MEAL_CONFIG_DUPLICATED(6021, HttpStatus.CONFLICT, "Nhóm tuổi đã có cấu hình áp dụng từ ngày này"),
    MEAL_CONFIG_DATE_INVALID(6022, HttpStatus.BAD_REQUEST, "Ngày hiệu lực phải sau hôm nay"),
    NUTRITION_NORM_RANGE_INVALID(6023, HttpStatus.BAD_REQUEST, "Chuẩn {0}: giá trị tối thiểu lớn hơn tối đa"),
    MEAL_SESSION_KCAL_PCT_INVALID(
            6049, HttpStatus.BAD_REQUEST, "Tổng tỷ lệ năng lượng tối thiểu của các bữa là {0}%, vượt 100%"),
    MEAL_CONFIG_GRAMS_EXCEED_ENERGY(
            6110,
            HttpStatus.BAD_REQUEST,
            "Định mức {0} tối thiểu {1} g vượt mức năng lượng cho phép theo cơ cấu (khoảng {2} g). Kiểm lại đơn vị g/trẻ/ngày"),
    MEAL_SERVICE_FEE_INVALID(6107, HttpStatus.BAD_REQUEST, "Phí dịch vụ không được lớn hơn giá suất"),
    APPLIED_STRUCTURE_INVALID(6115, HttpStatus.BAD_REQUEST, "Cơ cấu áp dụng không hợp lệ: {0}"),
    AGE_GROUP_INVALID(6024, HttpStatus.BAD_REQUEST, "Nhóm tuổi không hợp lệ"),
    SUPPLIER_NOT_FOUND(6025, HttpStatus.NOT_FOUND, "Không tìm thấy nhà cung cấp"),
    FOOD_ORIGIN_REQUIRED(6026, HttpStatus.BAD_REQUEST, "Cần chọn nguồn gốc động vật hoặc thực vật của thực phẩm"),
    STOCK_RECEIPT_NOT_FOUND(6027, HttpStatus.NOT_FOUND, "Không tìm thấy phiếu nhập kho"),
    STOCK_RECEIPT_STATUS_INVALID(6028, HttpStatus.CONFLICT, "Phiếu nhập đang ở trạng thái không cho phép thao tác này"),
    STOCK_FOOD_NOT_DRY(
            6029, HttpStatus.BAD_REQUEST, "Thực phẩm {0} không nhập kho khô được (hàng tươi hoặc đã ngừng dùng)"),
    STOCK_EXPIRY_BEFORE_RECEIPT(6030, HttpStatus.BAD_REQUEST, "Hạn dùng của lô {0} trước ngày nhận hàng"),
    STOCK_RECEIPT_EMPTY(6031, HttpStatus.BAD_REQUEST, "Phiếu nhập cần ít nhất một dòng thực phẩm"),
    STOCK_RECEIPT_LOT_USED(6032, HttpStatus.CONFLICT, "Không hủy được phiếu: lô {0} đã bị trừ kho"),
    STOCK_ACCESS_DENIED(6033, HttpStatus.FORBIDDEN, "Bạn không có quyền quản lý kho khô của điểm trường này"),
    MEAL_PLAN_WEEK_INVALID(6034, HttpStatus.BAD_REQUEST, "Kế hoạch tuần phải bắt đầu từ thứ Hai"),
    MEAL_PLAN_PUBLISHED(6035, HttpStatus.CONFLICT, "Thực đơn tuần đã công bố, không sửa được"),
    MEAL_PLAN_DATE_INVALID(6036, HttpStatus.BAD_REQUEST, "Ngày {0} không thuộc tuần này (thứ Hai – thứ Sáu)"),
    MEAL_PLAN_SESSION_INVALID(6037, HttpStatus.BAD_REQUEST, "Khối {0} không có bữa {1}"),
    MEAL_PLAN_DISH_INACTIVE(6038, HttpStatus.BAD_REQUEST, "Món {0} đã ngừng dùng"),
    MEAL_PLAN_NOT_PUBLISHABLE(
            6039, HttpStatus.CONFLICT, "Chưa công bố được: còn {0} lỗi chặn, ví dụ {1}. Xem mục Kiểm tra của tuần"),
    FRESH_FORECAST_NOT_FOUND(6040, HttpStatus.NOT_FOUND, "Không tìm thấy bản dự trù hàng tươi"),
    FRESH_FORECAST_PERIOD_INVALID(
            6041,
            HttpStatus.BAD_REQUEST,
            "Kỳ dự trù không hợp lệ: ngày bắt đầu không sau ngày kết thúc, tối đa 31 ngày"),
    FRESH_CHECK_NOT_AVAILABLE(6042, HttpStatus.CONFLICT, "Chưa kiểm nhận lần {0} được: {1}"),
    FRESH_CHECK_LINES_MISMATCH(6043, HttpStatus.BAD_REQUEST, "Dòng kiểm nhận không khớp danh sách cần nhận: {0}"),
    FRESH_CHECK_DATE_LOCKED(6104, HttpStatus.CONFLICT, "Chỉ ghi hoặc sửa kiểm nhận hàng tươi trong ngày {0}"),
    FRESH_CHECK_SIGNED(6105, HttpStatus.CONFLICT, "Biên bản M1 hàng tươi đã ký, bấm Sửa lại biên bản để sửa kiểm nhận"),
    MEAL_COUNT_INSPECTION_SIGNED(
            6106,
            HttpStatus.CONFLICT,
            "Biên bản M2/M3 ngày {0} đã ký, bấm Sửa lại biên bản rồi xác nhận hoặc điều chỉnh suất"),
    FOOD_SAMPLE_INSPECTION_SIGNED(
            6047,
            HttpStatus.CONFLICT,
            "Biên bản M5 lưu mẫu ngày {0} đã ký, bấm Sửa lại biên bản để sửa hoặc ghi hủy mẫu"),
    STOCK_DAY_INSPECTION_SIGNED(
            6048, HttpStatus.CONFLICT, "Biên bản M1 kho khô ngày {0} đã ký, bấm Sửa lại biên bản rồi đồng bộ kho"),
    FRESH_FORECAST_IN_USE(6051, HttpStatus.CONFLICT, "Bản dự trù đã dùng để kiểm nhận hàng tươi, không xóa được"),
    FRESH_FORECAST_PERIOD_PAST(6052, HttpStatus.BAD_REQUEST, "Kỳ dự trù phải bắt đầu từ hôm nay trở đi"),
    FOOD_SAMPLE_DATE_NOT_TODAY(
            6053, HttpStatus.BAD_REQUEST, "Chỉ ghi lưu mẫu cho hôm nay ({0}), giờ lấy mẫu phải trong ngày đó"),
    FOOD_SAMPLE_DATE_CHANGED(6054, HttpStatus.BAD_REQUEST, "Không đổi được ngày của bản lưu mẫu"),
    STOCK_RECEIPT_DATE_NOT_TODAY(6055, HttpStatus.BAD_REQUEST, "Ngày nhập kho phải là hôm nay ({0})"),
    STOCK_RECEIPT_STALE_DRAFT(6056, HttpStatus.CONFLICT, "Phiếu nháp ngày {0}: sửa ngày nhập về hôm nay rồi xác nhận"),
    DRY_INTAKE_NOT_TODAY(6103, HttpStatus.CONFLICT, "Chỉ ghi kiểm nhận hàng khô trong ngày nhận hàng"),
    DRY_INTAKE_NOTE_REQUIRED(
            6045, HttpStatus.UNPROCESSABLE_ENTITY, "Dòng {0} không đạt: ghi biện pháp xử lý (trả lại, tiêu hủy...)"),
    DRY_ORDER_INVALID(6046, HttpStatus.BAD_REQUEST, "Lượng hàng khô đặt không hợp lệ: {0}"),
    MENU_TEMPLATE_NOT_FOUND(6050, HttpStatus.NOT_FOUND, "Không tìm thấy bộ thực đơn mẫu"),
    // 6050 từng thuộc bộ thực đơn mẫu (đã gỡ); không cấp lại

    FOOD_SAMPLE_NOT_FOUND(6060, HttpStatus.NOT_FOUND, "Không tìm thấy bản lưu mẫu"),
    FOOD_SAMPLE_LOCKED(6061, HttpStatus.CONFLICT, "Bản lưu mẫu đã duyệt hoặc đã ghi hủy, không sửa được"),
    FOOD_SAMPLE_DISPOSAL_TOO_EARLY(
            6062, HttpStatus.CONFLICT, "Chưa đủ 24 giờ kể từ lúc lấy mẫu, chưa ghi hủy mẫu được"),
    KITCHEN_CAMPUS_DENIED(6063, HttpStatus.FORBIDDEN, "Bạn không có quyền bếp ở điểm trường này"),
    MEAL_PHOTO_WINDOW_INVALID(
            6064, HttpStatus.BAD_REQUEST, "Khung giờ đăng ảnh không hợp lệ: giờ bắt đầu phải trước giờ kết thúc"),
    MEAL_PHOTO_OUT_OF_WINDOW(6065, HttpStatus.CONFLICT, "Ngoài khung giờ đăng ảnh bữa {0}"),
    MEAL_PHOTO_WINDOW_NOT_CONFIGURED(6066, HttpStatus.CONFLICT, "Chưa cấu hình khung giờ đăng ảnh bữa {0}"),
    MEAL_PHOTO_INVALID(6067, HttpStatus.BAD_REQUEST, "Ảnh không hợp lệ: chỉ nhận JPEG, PNG, WebP"),
    MEAL_PHOTO_NOT_FOUND(6068, HttpStatus.NOT_FOUND, "Không tìm thấy ảnh bữa ăn"),
    FOOD_SAFETY_ACCESS_DENIED(
            6069, HttpStatus.FORBIDDEN, "Bạn không có quyền duyệt lưu mẫu, hủy mẫu ở điểm trường này"),
    FOOD_SAMPLE_STATE_INVALID(6070, HttpStatus.CONFLICT, "Bản lưu mẫu đang ở trạng thái không cho phép thao tác này"),
    FOOD_SAMPLE_DISH_INVALID(6071, HttpStatus.BAD_REQUEST, "Cần chọn ít nhất một món, các món phải còn trong danh mục"),
    MEAL_PHOTO_WINDOW_FORBIDDEN(6072, HttpStatus.FORBIDDEN, "Chỉ Hiệu trưởng được cấu hình khung giờ đăng ảnh bữa ăn"),
    FOOD_SAMPLE_COUNT_UNCONFIRMED(6197, HttpStatus.CONFLICT, "Chờ hiệu phó chốt suất ăn của bữa này"),
    FOOD_SAMPLE_INCOMPLETE(
            6198, HttpStatus.BAD_REQUEST, "Cần ghi đủ khối lượng, dụng cụ chứa và nhiệt độ cho tất cả món trong bữa"),
    MEAL_PHOTO_LIMIT(6199, HttpStatus.CONFLICT, "Mỗi bữa chỉ được đăng tối đa 5 ảnh."),
    // INS-01..04: biên bản kiểm thực
    INSPECTION_ACCESS_DENIED(6080, HttpStatus.FORBIDDEN, "Bạn không có quyền ghi biên bản kiểm thực ở điểm trường này"),
    INSPECTION_SIGNED(6081, HttpStatus.CONFLICT, "Biên bản đã ký, hãy bấm Sửa lại trước khi chỉnh sửa"),
    INSPECTION_STALE(6082, HttpStatus.CONFLICT, "Biên bản vừa được người khác lưu, hãy tải lại rồi sửa tiếp"),
    INSPECTION_NOT_SAVED(6083, HttpStatus.UNPROCESSABLE_ENTITY, "Hãy lưu biên bản trước khi ký"),
    INSPECTION_SENSORY_MISSING(
            6084, HttpStatus.UNPROCESSABLE_ENTITY, "Còn {0} dòng chưa chọn Đạt hoặc Không đạt, hãy chọn đủ rồi ký"),
    INSPECTION_SIGNER_NAME_INVALID(6085, HttpStatus.BAD_REQUEST, "Tên người ký tối đa {0} ký tự"),
    INSPECTION_REASON_REQUIRED(6086, HttpStatus.UNPROCESSABLE_ENTITY, "Nhập lý do sửa lại, ít nhất 3 ký tự"),
    INSPECTION_NOT_SIGNED(6087, HttpStatus.CONFLICT, "Biên bản chưa ký nên không cần sửa lại"),
    INSPECTION_DATE_FUTURE(6088, HttpStatus.BAD_REQUEST, "Không ghi biên bản cho ngày chưa tới"),
    INSPECTION_ROW_INVALID(6089, HttpStatus.BAD_REQUEST, "Dòng biên bản không hợp lệ: {0}"),
    INSPECTION_ACTION_MISSING(
            6090,
            HttpStatus.UNPROCESSABLE_ENTITY,
            "Còn {0} dòng Không đạt chưa ghi biện pháp xử lý (loại bỏ, trả lại, tiêu hủy...)"),
    INSPECTION_SAMPLE_PENDING(
            6140, HttpStatus.CONFLICT, "Còn {0} bản lưu mẫu của ngày chưa duyệt, hãy duyệt trước khi ký sổ lưu mẫu"),
    MEAL_PLAN_NOT_PUBLISHED(6091, HttpStatus.CONFLICT, "Thực đơn tuần chưa công bố, sửa ở bản nháp"),
    MEAL_PLAN_DAY_LOCKED(6092, HttpStatus.CONFLICT, "Ngày {0} đã qua giờ chốt hoặc là ngày nghỉ, không sửa được"),
    MEAL_PLAN_REASON_REQUIRED(6093, HttpStatus.BAD_REQUEST, "Cần nhập lý do sửa thực đơn (10–500 ký tự)"),
    MEAL_PLAN_AMEND_NO_CHANGE(6094, HttpStatus.BAD_REQUEST, "Thực đơn ngày {0} không có thay đổi"),
    DAY_BALANCE_LOCKED(6141, HttpStatus.CONFLICT, "Ngày {0} không sửa được bản cân đối: {1}"),
    DAY_BALANCE_CONFLICT(6142, HttpStatus.CONFLICT, "Bản cân đối ngày {0} vừa được sửa, tải lại rồi lưu"),
    DAY_BALANCE_NO_MENU(6143, HttpStatus.CONFLICT, "Ngày {0} chưa có thực đơn để cân đối"),
    DAY_BALANCE_INPUT_INVALID(6144, HttpStatus.BAD_REQUEST, "Số liệu cân đối không hợp lệ: {0}"),
    FRESH_CHECK_HANDLING_INVALID(6145, HttpStatus.BAD_REQUEST, "Xử lý chênh lệch {0} chưa hợp lệ: {1}"),
    FRESH_FORECAST_BALANCE_MISSING(
            6146, HttpStatus.CONFLICT, "Chưa cân đối khẩu phần lần 1 ngày {0}, cân đối xong mới lập được bản dự trù"),
    FRESH_FORECAST_MENU_MISSING(
            6200,
            HttpStatus.CONFLICT,
            "Ngày {0} chưa có thực đơn, lập thực đơn và cân đối lần 1 xong mới lập được bản dự trù"),
    FRESH_FORECAST_NO_MEAL_DAY(6201, HttpStatus.CONFLICT, "Kỳ dự trù không có ngày nào có bữa ăn"),
    INSPECTION_MEAL_COUNT_UNCONFIRMED(
            6202, HttpStatus.CONFLICT, "Sổ báo ăn ngày {0} chưa xác nhận, xác nhận suất ăn xong mới ký được biên bản"),
    FRESH_FORECAST_PERIOD_OVERLAP(
            6203, HttpStatus.CONFLICT, "Kỳ dự trù trùng với bản dự trù {0} – {1} của điểm trường"),
    FRESH_FORECAST_NOT_DRAFT(6204, HttpStatus.CONFLICT, "Bản dự trù đã chốt, không sửa hoặc xóa được"),
    FRESH_FORECAST_NOT_CONFIRMED(
            6205, HttpStatus.CONFLICT, "Bản dự trù chưa chốt, chốt bản dự trù trước khi kiểm nhận"),
    SUPPLIER_NAME_DUPLICATED(6206, HttpStatus.CONFLICT, "Đã có nhà cung cấp cùng tên: {0}"),
    FOOD_PRICE_DATE_PAST(6096, HttpStatus.BAD_REQUEST, "Ngày bắt đầu hợp đồng phải từ hôm nay trở đi"),
    FOOD_PRICE_REASON_REQUIRED(
            6099, HttpStatus.BAD_REQUEST, "Nhà cung cấp đang trong hạn hợp đồng: cần ghi lý do đổi giá (số phụ lục)"),
    SUPPLIER_INACTIVE(6101, HttpStatus.CONFLICT, "Nhà cung cấp đã ngừng hoạt động"),
    SUPPLIER_CONTRACT_RANGE_INVALID(
            6102, HttpStatus.BAD_REQUEST, "Ngày kết thúc hợp đồng không được trước ngày bắt đầu"),
    // NUT-28: cơ cấu áp dụng định mức (6115)
    // 6111–6114 từng thuộc nháp AI gợi ý thực đơn (đã gỡ); không cấp lại để client cũ không hiểu nhầm mã
    // 6116–6124 từng thuộc luồng HT duyệt mở ghi biên bản ngày cũ (đã gỡ, INS-05); không cấp lại
    STOCK_DISPOSAL_LOT_NOT_FOUND(6129, HttpStatus.NOT_FOUND, "Không tìm thấy lô cần xuất kho ở điểm trường này"),
    STOCK_DISPOSAL_LOT_DUPLICATE(6130, HttpStatus.BAD_REQUEST, "Mỗi lô chỉ được chọn một lần trong phiếu xuất kho"),
    STOCK_DISPOSAL_LOT_EXPIRED(
            6131,
            HttpStatus.BAD_REQUEST,
            "Lô {0} đã hết hạn, không trả nhà cung cấp được: dùng Xuất kho (hết hạn, hư hỏng)"),
    STOCK_DISPOSAL_SUPPLIER_MISMATCH(6133, HttpStatus.BAD_REQUEST, "Lô {0} không do nhà cung cấp đã chọn giao"),
    STOCK_DISPOSAL_QUANTITY_EXCEEDED(6134, HttpStatus.BAD_REQUEST, "Số lượng xuất của lô {0} vượt tồn của lô ({1})"),
    STOCK_DISPOSAL_SUPPLIER_REQUIRED(6135, HttpStatus.BAD_REQUEST, "Chọn nhà cung cấp nhận hàng trả"),
    STOCK_DISPOSAL_REASON_TOO_SHORT(6136, HttpStatus.BAD_REQUEST, "Lý do xuất kho cần từ 3 ký tự"),
    STOCK_FOOD_NOT_OF_SUPPLIER(6137, HttpStatus.BAD_REQUEST, "Thực phẩm {0} không thuộc nhà cung cấp của phiếu nhập"),
    STOCK_LOT_NO_DUPLICATED_IN_RECEIPT(
            6138,
            HttpStatus.BAD_REQUEST,
            "Số lô {0} bị trùng trong phiếu nhập (thực phẩm {1}), mỗi dòng phải có số lô riêng"),
    STOCK_LOT_NO_EXISTS(
            6139,
            HttpStatus.CONFLICT,
            "Số lô {0} đã có trong kho của điểm trường (thực phẩm {1}), hãy dùng số lô khác"),

    // ========== 70xx KẾ HOẠCH NĂM HỌC (module Tiền) ==========
    YEAR_PLAN_NOT_FOUND(7001, HttpStatus.NOT_FOUND, "Không tìm thấy kế hoạch năm học"),
    YEAR_PLAN_EXISTS(7002, HttpStatus.CONFLICT, "Nhóm tuổi này đã có kế hoạch năm học"),
    YEAR_PLAN_CREATE_FORBIDDEN(7003, HttpStatus.FORBIDDEN, "Bạn không tạo được kế hoạch cho nhóm tuổi này"),
    YEAR_PLAN_ACCESS_DENIED(7004, HttpStatus.FORBIDDEN, "Bạn không có quyền xem kế hoạch giáo dục này"),
    YEAR_PLAN_EDIT_FORBIDDEN(7005, HttpStatus.FORBIDDEN, "Bạn không sửa được kế hoạch này"),
    YEAR_PLAN_LOCKED_BY_OTHER(7006, HttpStatus.CONFLICT, "Đang được {0} sửa"),
    YEAR_PLAN_SUBMIT_FORBIDDEN(7007, HttpStatus.FORBIDDEN, "Chỉ tổ trưởng của nhóm tuổi được gửi duyệt"),
    VICE_PRINCIPAL_ONLY(7008, HttpStatus.FORBIDDEN, "Chỉ Phó Hiệu trưởng được {0} kế hoạch"),
    YEAR_PLAN_INVALID_STATUS(7009, HttpStatus.CONFLICT, "Không thể {0} kế hoạch ở trạng thái hiện tại"),
    RETURN_REASON_REQUIRED(7010, HttpStatus.BAD_REQUEST, "Cần ghi lý do trả lại"),
    THEME_NAME_REQUIRED(7011, HttpStatus.BAD_REQUEST, "Mỗi chủ đề cần tên và tên viết tắt"),
    THEME_ABBR_DUPLICATE(7012, HttpStatus.BAD_REQUEST, "Tên viết tắt của chủ đề không được trùng"),
    THEME_END_BEFORE_START(7013, HttpStatus.BAD_REQUEST, "Ngày kết thúc chủ đề không được trước ngày bắt đầu"),
    PLAN_GOAL_REQUIRED(7014, HttpStatus.BAD_REQUEST, "Kế hoạch cần ít nhất một mục tiêu"),
    THEME_DATE_OUT_OF_YEAR(7015, HttpStatus.BAD_REQUEST, "Ngày của chủ đề, đợt nghỉ phải nằm trong năm học {0} – {1}"),
    THEME_KEY_DUPLICATE(7016, HttpStatus.BAD_REQUEST, "Trùng mã chủ đề: {0}"),
    YEAR_PLAN_REQUEST_REUSED(7017, HttpStatus.CONFLICT, "Yêu cầu tạo đã dùng cho kế hoạch khác"),
    YEAR_PLAN_DELETE_DRAFT_ONLY(7018, HttpStatus.CONFLICT, "Chỉ xóa được kế hoạch đang nháp"),
    EDIT_SESSION_REQUIRED(7019, HttpStatus.BAD_REQUEST, "Thiếu thông tin phiên sửa"),
    EDIT_SESSION_LOST(7020, HttpStatus.CONFLICT, "Đã mất quyền sửa: phiên đã hết hạn hoặc kế hoạch đang mở ở tab khác"),
    YEAR_PLAN_REVISION_STALE(7021, HttpStatus.CONFLICT, "Kế hoạch đã được thay đổi ở nơi khác. Tải lại để đối chiếu"),
    YEAR_PLAN_PENDING_VP_ONLY(7022, HttpStatus.FORBIDDEN, "Kế hoạch đang chờ duyệt: chỉ Phó Hiệu trưởng sửa được"),
    YEAR_PLAN_TITLE_REQUIRED(7023, HttpStatus.BAD_REQUEST, "Cần nhập tên kế hoạch trước khi gửi"),
    BREAK_END_BEFORE_START(7024, HttpStatus.BAD_REQUEST, "Ngày kết thúc đợt nghỉ không được trước ngày bắt đầu"),
    GOAL_CONTENT_REQUIRED(7025, HttpStatus.BAD_REQUEST, "Mỗi mục tiêu cần có nội dung trước khi gửi"),
    EDU_DOMAIN_NOT_FOUND(7026, HttpStatus.BAD_REQUEST, "Không có lĩnh vực giáo dục: {0}"),
    YEAR_PLAN_VERSION_SOURCE_INVALID(
            7027, HttpStatus.CONFLICT, "Chỉ tạo phiên bản mới từ phiên bản đã ban hành mới nhất"),
    YEAR_PLAN_OPEN_VERSION_EXISTS(
            7028, HttpStatus.CONFLICT, "Đã có phiên bản {0} đang soạn. Hãy sửa tiếp phiên bản đó"),
    YEAR_PLAN_VERSION_COMPARE_INVALID(7029, HttpStatus.BAD_REQUEST, "Hai kế hoạch không cùng chuỗi phiên bản"),
    CURRICULUM_GOAL_INVALID(
            7030, HttpStatus.BAD_REQUEST, "Dòng lấy từ danh mục của Bộ không thuộc nhóm tuổi của kế hoạch"),
    THEME_WEEK_ALIGNMENT(7031, HttpStatus.BAD_REQUEST, "Chủ đề {0} phải bắt đầu vào Thứ 2 và kết thúc vào Thứ 6"),
    THEME_DATES_OVERLAP(7032, HttpStatus.BAD_REQUEST, "Chủ đề {0} trùng thời gian với chủ đề {1}"),
    GOAL_FILE_UNSUPPORTED(
            7033,
            HttpStatus.BAD_REQUEST,
            "Không đọc được file. Chỉ nhận Word (.doc, .docx), Excel (.xlsx) hoặc CSV; file không được đặt mật khẩu"),
    GOAL_FILE_NO_TABLE(
            7034, HttpStatus.BAD_REQUEST, "Không tìm thấy bảng mục tiêu trong file (cần cột Mục tiêu và Nội dung)"),
    GOAL_FILE_TOO_LARGE(7035, HttpStatus.BAD_REQUEST, "File quá lớn: tối đa 2 MB và 2.000 dòng"),
    GOAL_NAME_DUPLICATE(7036, HttpStatus.BAD_REQUEST, "Trùng tên trong cùng lĩnh vực con: {0}"),
    THEME_DATES_REQUIRED(
            7037, HttpStatus.BAD_REQUEST, "Chủ đề {0} cần chọn ngày bắt đầu và kết thúc trước khi ban hành"),
    GOAL_SUB_DOMAIN_MIXED(
            7038,
            HttpStatus.BAD_REQUEST,
            "Lĩnh vực đã có lĩnh vực con thì mọi mục tiêu phải thuộc một lĩnh vực con: {0}"),
    THEME_DATES_GAP(7039, HttpStatus.BAD_REQUEST, "Bị trống ngày chưa tạo chủ đề ({0})"),

    // ========== 71xx TÀI LIỆU LỚP (KẾ HOẠCH CHỦ ĐỀ, GIÁO ÁN) (module Tiền) ==========
    CLASS_DOC_NOT_FOUND(7101, HttpStatus.NOT_FOUND, "Không tìm thấy tài liệu. Lưu bản nháp trước khi gửi"),
    CLASS_DOC_KEY_MISMATCH(7102, HttpStatus.BAD_REQUEST, "Tài liệu không khớp lớp, chủ đề hoặc tuần"),
    CLASS_DOC_TEACHER_ONLY(
            7103, HttpStatus.FORBIDDEN, "Chỉ giáo viên được phân công vào lớp mới sửa hoặc gửi được tài liệu"),
    THEME_NOT_IN_PLAN(7104, HttpStatus.BAD_REQUEST, "Chủ đề không thuộc kế hoạch năm học"),
    WEEK_NOT_IN_THEME(7105, HttpStatus.BAD_REQUEST, "Tuần không phải tuần học của chủ đề"),
    CLASS_DOC_SUBMITTED(7106, HttpStatus.CONFLICT, "Tài liệu đã gửi duyệt, không sửa được"),
    WEEKLY_LESSON_VIA_THEME(7107, HttpStatus.BAD_REQUEST, "Kế hoạch tuần được gửi và duyệt cùng kế hoạch chủ đề"),
    YEAR_PLAN_CLASS_MISMATCH(7108, HttpStatus.BAD_REQUEST, "Kế hoạch năm học không khớp với lớp"),
    YEAR_PLAN_NOT_ISSUED(7109, HttpStatus.CONFLICT, "Kế hoạch năm học của nhóm tuổi chưa được ban hành"),
    BRANCH_THEMES_NOT_APPROVED(7110, HttpStatus.CONFLICT, "Dự kiến chủ đề nhánh của lớp cần được duyệt trước"),
    THEME_PLAN_NOT_SAVED(7111, HttpStatus.CONFLICT, "Cần lưu kế hoạch giáo dục chủ đề trước"),
    BRANCH_WEEKS_UNNAMED(7112, HttpStatus.CONFLICT, "Còn {0} tuần chưa đặt tên chủ đề nhánh"),
    WEEKLY_LESSONS_MISSING(
            7113,
            HttpStatus.CONFLICT,
            "Còn thiếu kế hoạch giáo dục ngày {0}. Soạn và lưu đủ kế hoạch giáo dục ngày các nhánh rồi mới gửi duyệt"),
    NOT_YOUR_REVIEW_STEP(7114, HttpStatus.FORBIDDEN, "Bạn không {0} được ở bước này"),
    THEME_PLAN_NOT_FOUND(7115, HttpStatus.NOT_FOUND, "Không tìm thấy kế hoạch chủ đề"),
    RESOURCE_DAY_ONLY(7116, HttpStatus.BAD_REQUEST, "Học liệu chỉ thuộc kế hoạch giáo dục ngày"),
    CLASS_DOC_LOCKED(7117, HttpStatus.CONFLICT, "Tài liệu đã khóa chỉnh sửa"),
    LEARNING_RESOURCE_NOT_FOUND(7118, HttpStatus.NOT_FOUND, "Không tìm thấy học liệu"),
    LEARNING_RESOURCE_UNBOUND(7119, HttpStatus.NOT_FOUND, "Học liệu chưa gắn với hoạt động hiện tại"),
    // Spec 900 kho học liệu (EDU-82…88)
    RESOURCE_LINK_INVALID(7127, HttpStatus.BAD_REQUEST, "Chỉ nhận link YouTube hoặc Google Drive/Docs (https)"),
    RESOURCE_ITEM_NOT_FOUND(7128, HttpStatus.NOT_FOUND, "Không tìm thấy học liệu trong kho"),
    RESOURCE_ALREADY_ATTACHED(7130, HttpStatus.CONFLICT, "Học liệu đã gắn vào mục này"),
    RESOURCE_SECTION_FULL(7131, HttpStatus.CONFLICT, "Mỗi mục hoạt động gắn tối đa {0} học liệu"),
    RESOURCE_ITEM_FORBIDDEN(7132, HttpStatus.FORBIDDEN, "Bạn không có quyền thao tác học liệu này"),
    RESOURCE_ORDER_STALE(7136, HttpStatus.CONFLICT, "Học liệu của mục đã thay đổi, tải lại trang rồi sắp xếp lại"),
    // EDU-85/88: đang gắn giáo án Chờ duyệt hoặc đã ban hành chưa qua ngày dạy ⇒ không xóa, không đổi tên
    RESOURCE_ITEM_LOCKED(
            7137, HttpStatus.CONFLICT, "Học liệu đang dùng ở giáo án chờ duyệt hoặc chưa qua ngày dạy: {0}. {1}"),
    ACTIVITY_CHANGED(7120, HttpStatus.CONFLICT, "Hoạt động đã thay đổi. Lưu và chọn lại hoạt động trước khi gắn tệp"),
    CLASS_DOC_VERSION_FIX_REQUIRED(
            7121, HttpStatus.CONFLICT, "Còn {0} mục đổi theo kế hoạch năm mới chưa sửa (ô đỏ). Sửa hết rồi mới gửi"),
    YEAR_PLAN_SUPERSEDED(
            7122, HttpStatus.CONFLICT, "Kế hoạch năm đã có phiên bản mới. Tạo tài liệu trên phiên bản hiện hành"),
    BRANCH_FILE_UNSUPPORTED(
            7124,
            HttpStatus.BAD_REQUEST,
            "Không đọc được file chủ đề nhánh. Chỉ nhận Word (.doc, .docx), Excel (.xlsx) hoặc CSV; file không được đặt mật khẩu"),
    BRANCH_FILE_NO_TABLE(
            7125,
            HttpStatus.BAD_REQUEST,
            "Không tìm thấy bảng chủ đề nhánh trong file (cần cột Chủ đề và Chủ đề nhánh)"),
    BRANCH_FILE_TOO_LARGE(7126, HttpStatus.BAD_REQUEST, "File chủ đề nhánh quá lớn: tối đa 2 MB và 2.000 dòng"),

    // ========== 72xx CẤU HÌNH KẾ HOẠCH GIÁO DỤC (module Tiền) ==========
    CURRICULUM_SOURCE_INVALID(7212, HttpStatus.BAD_REQUEST, "Nguồn kế hoạch năm học không hợp lệ"),
    INHERITED_CURRICULUM_READ_ONLY(7213, HttpStatus.FORBIDDEN, "Nội dung kế thừa không được biên soạn lại"),
    EDUCATION_CALENDAR_INVALID(7214, HttpStatus.BAD_REQUEST, "Lịch chủ đề không hợp lệ: {0}"),
    CLASS_CALENDAR_VERSION_CONFLICT(7215, HttpStatus.CONFLICT, "Tải lại hồ sơ để giữ lịch nhiều tuần"),
    EDU_CONFIG_FORBIDDEN(7201, HttpStatus.FORBIDDEN, "Bạn không có quyền sửa cấu hình phần này"),
    SIGNERS_INVALID(7202, HttpStatus.BAD_REQUEST, "Vai trò người soạn hoặc người duyệt không hợp lệ"),
    WEEK_ROW_KEY_DUPLICATE(7205, HttpStatus.BAD_REQUEST, "Mã dòng của bảng tuần không được trùng"),
    LESSON_ROW_REQUIRED(7206, HttpStatus.BAD_REQUEST, "Không bỏ được dòng giờ học"),
    DOMAIN_NAME_EXISTS(7207, HttpStatus.CONFLICT, "Tên lĩnh vực {0} đã tồn tại"),

    // ========== 73xx ĐÁNH GIÁ TRẺ ==========
    // Cần chốt 24/11/2026: bỏ nhận xét tháng và nhận xét học kỳ cá nhân; chỉ còn cuối năm
    EVALUATION_PERIOD_RETIRED(
            7375,
            HttpStatus.CONFLICT,
            "Nhận xét tháng và nhận xét học kỳ cá nhân đã bỏ, chỉ xem lại được. Nhận xét cuối năm dùng như cũ"),
    ASSESSMENT_FUTURE_DATE(7301, HttpStatus.BAD_REQUEST, "Chỉ đánh giá cho hôm nay hoặc ngày đã qua"),
    ASSESSMENT_NOT_SCHOOL_DAY(7302, HttpStatus.BAD_REQUEST, "Ngày đã chọn không phải ngày học"),
    ASSESSMENT_DATE_OUT_OF_YEAR(7303, HttpStatus.BAD_REQUEST, "Chọn ngày trong năm học của lớp, từ {0} đến hôm nay"),
    ASSESSMENT_YEAR_NOT_ACTIVE(
            7304, HttpStatus.CONFLICT, "Lớp thuộc năm học đã kết thúc hoặc chưa bắt đầu, chỉ xem được"),
    ASSESSMENT_DAY_LOCKED(
            7305,
            HttpStatus.CONFLICT,
            "Ngày này đã khóa. Gửi mail cho Phó hiệu trưởng điểm trường hoặc Hiệu trưởng để mở lại"),
    ASSESSMENT_NO_APPROVED_LESSON(7306, HttpStatus.CONFLICT, "Chưa có giáo án duyệt cho ngày này"),
    ASSESSMENT_CHILD_NOT_PRESENT(7307, HttpStatus.CONFLICT, "{0} chưa được điểm danh có mặt nên chưa đánh giá được"),
    ASSESSMENT_ACTIVITY_NOT_IN_LESSON(
            7308, HttpStatus.BAD_REQUEST, "Hoạt động không có trong giáo án đã duyệt của ngày"),
    ASSESSMENT_GOAL_NOT_IN_ACTIVITY(7309, HttpStatus.BAD_REQUEST, "Mục tiêu không thuộc hoạt động này của giáo án"),
    ASSESSMENT_GOAL_TWO_RESULTS(7310, HttpStatus.BAD_REQUEST, "Một mục tiêu chỉ chọn một mức Đạt hoặc Chưa đạt"),
    ASSESSMENT_DIAGNOSTIC_TERM(
            7311, HttpStatus.BAD_REQUEST, "Không dùng thuật ngữ chẩn đoán (\"{0}\"). Hãy mô tả hành vi quan sát được"),
    ASSESSMENT_NOTHING_TO_SAVE(7312, HttpStatus.BAD_REQUEST, "Chưa có thay đổi nào để lưu"),
    ASSESSMENT_UNLOCK_YEAR_NOT_ACTIVE(7313, HttpStatus.CONFLICT, "Chỉ mở lại lớp thuộc năm học đang hoạt động"),
    ASSESSMENT_UNLOCK_DATE_OUT_OF_RANGE(7314, HttpStatus.BAD_REQUEST, "Chọn một ngày học từ đầu năm học đến hôm qua"),
    ASSESSMENT_DAY_NOT_LOCKED_YET(7315, HttpStatus.CONFLICT, "Ngày này chưa khóa, giáo viên vẫn đánh giá được"),
    ASSESSMENT_UNLOCK_DEADLINE_INVALID(
            7316, HttpStatus.BAD_REQUEST, "Chọn hạn mở lại sau thời điểm hiện tại và không quá ngày kết thúc năm học"),
    ASSESSMENT_UNLOCK_ALREADY_ACTIVE(7317, HttpStatus.CONFLICT, "Lớp / ngày này đang có lần mở lại còn hiệu lực"),
    ASSESSMENT_UNLOCK_ALREADY_ENDED(7318, HttpStatus.CONFLICT, "Lần mở lại này đã hết hiệu lực"),
    ASSESSMENT_UNLOCK_NOT_FOUND(7319, HttpStatus.NOT_FOUND, "Không tìm thấy lần mở lại ngày đánh giá"),
    ASSESSMENT_UNLOCK_FORBIDDEN(
            7320, HttpStatus.FORBIDDEN, "Chỉ Hiệu trưởng hoặc Phó hiệu trưởng điểm trường của lớp được mở lại"),
    ASSESSMENT_OVERVIEW_FORBIDDEN(
            7321, HttpStatus.FORBIDDEN, "Chỉ Hiệu trưởng và Phó hiệu trưởng xem tổng quan đánh giá"),
    CLASS_COMMENT_TOO_LONG(7322, HttpStatus.BAD_REQUEST, "Nhận xét chung của lớp tối đa 500 ký tự"),
    CLASS_COMMENT_DIAGNOSTIC_TERM(
            7323,
            HttpStatus.BAD_REQUEST,
            "Nhận xét chung của lớp không dùng thuật ngữ chẩn đoán, hãy mô tả điều quan sát được"),
    QUALITY_REPORT_FORBIDDEN(
            7324, HttpStatus.FORBIDDEN, "Chỉ Hiệu trưởng và Phó hiệu trưởng xem báo cáo chất lượng tháng"),
    QUALITY_REPORT_MONTH_OUT_OF_YEAR(
            7325, HttpStatus.BAD_REQUEST, "Chọn tháng trong năm học, từ tháng {0} đến tháng {1}"),
    QUALITY_REPORT_FUTURE_MONTH(7326, HttpStatus.BAD_REQUEST, "Chưa có số liệu của tháng sau tháng hiện tại"),
    TICKET_FORBIDDEN(7327, HttpStatus.FORBIDDEN, "Chỉ giáo viên đang phụ trách lớp được phát phiếu bé ngoan"),
    TICKET_VIEW_FORBIDDEN(7328, HttpStatus.FORBIDDEN, "Bạn không xem được phiếu bé ngoan của lớp này"),
    TICKET_PERIOD_INVALID(
            7329,
            HttpStatus.BAD_REQUEST,
            "Kỳ phát phiếu không hợp lệ: tuần bắt đầu thứ Hai, tháng bắt đầu ngày 1 và nằm trong năm học của lớp"),
    TICKET_PERIOD_NOT_ENDED(7330, HttpStatus.BAD_REQUEST, "Chưa tới ngày phát phiếu, phát được từ ngày {0}"),
    TICKET_NO_CHILDREN(7331, HttpStatus.BAD_REQUEST, "Chọn ít nhất một trẻ để phát phiếu"),
    TICKET_TOO_MANY_CHILDREN(7332, HttpStatus.BAD_REQUEST, "Danh sách trẻ có mã trùng hoặc nhiều hơn sĩ số lớp"),
    TICKET_CHILD_NOT_IN_CLASS(7333, HttpStatus.BAD_REQUEST, "Có trẻ không thuộc lớp trong kỳ này"),
    TICKET_ALREADY_ISSUED(7334, HttpStatus.CONFLICT, "{0} đã được phát phiếu cho kỳ này, hãy tải lại danh sách"),
    TICKET_NOT_ELIGIBLE(7335, HttpStatus.BAD_REQUEST, "{0} chưa đủ điều kiện nhận phiếu {1}"),
    EVALUATION_NOT_FOUND(7336, HttpStatus.NOT_FOUND, "Không tìm thấy đánh giá"),
    EVALUATION_VIEW_FORBIDDEN(7337, HttpStatus.FORBIDDEN, "Bạn không xem được đánh giá của lớp này"),
    EVALUATION_EDIT_FORBIDDEN(
            7338, HttpStatus.FORBIDDEN, "Chỉ giáo viên đang phụ trách lớp được sửa và xác nhận đánh giá"),
    EVALUATION_ALREADY_CONFIRMED(7339, HttpStatus.CONFLICT, "Đánh giá đã được xác nhận, không sửa được nữa"),
    EVALUATION_CONTENT_REQUIRED(7340, HttpStatus.BAD_REQUEST, "Nhập nội dung đánh giá"),
    EVALUATION_CONTENT_TOO_SHORT(7341, HttpStatus.BAD_REQUEST, "Nội dung đánh giá cần ít nhất {0} ký tự"),
    EVALUATION_CONTENT_TOO_LONG(7342, HttpStatus.BAD_REQUEST, "Nội dung đánh giá tối đa {0} ký tự"),
    EVALUATION_DIAGNOSTIC_TERM(
            7343, HttpStatus.BAD_REQUEST, "Không dùng từ mang tính chẩn đoán \"{0}\", hãy mô tả điều cô quan sát được"),
    EVALUATION_PROGRAM_NOT_APPLICABLE(
            7345,
            HttpStatus.BAD_REQUEST,
            "Chỉ đánh dấu hoàn thành chương trình ở đánh giá cuối năm của trẻ lớp 5–6 tuổi"),
    EVALUATION_PROGRAM_REQUIRED(
            7346, HttpStatus.BAD_REQUEST, "Chọn Hoàn thành hoặc Chưa hoàn thành chương trình cho trẻ"),
    PROGRAM_REPORT_FORBIDDEN(
            7347, HttpStatus.FORBIDDEN, "Chỉ Hiệu trưởng và Phó hiệu trưởng xem báo cáo trẻ hoàn thành chương trình"),
    DEVELOPMENT_CHILD_NO_CLASS(7348, HttpStatus.NOT_FOUND, "Trẻ chưa được xếp lớp trong kỳ đã chọn"),
    REWARD_LIST_NOT_FOUND(7349, HttpStatus.NOT_FOUND, "Không tìm thấy danh sách khen thưởng"),
    REWARD_VIEW_FORBIDDEN(7350, HttpStatus.FORBIDDEN, "Bạn không xem được danh sách khen thưởng của lớp này"),
    REWARD_EDIT_FORBIDDEN(
            7351,
            HttpStatus.FORBIDDEN,
            "Chỉ giáo viên đang phụ trách lớp được lập danh sách khen thưởng, khi danh sách là bản nháp hoặc bị trả lại"),
    REWARD_STATUS_CHANGED(7352, HttpStatus.CONFLICT, "Danh sách đã chuyển trạng thái, tải lại trang để xem"),
    REWARD_LIST_EMPTY(7353, HttpStatus.BAD_REQUEST, "Chọn danh hiệu cho ít nhất một trẻ trước khi gửi"),
    REWARD_CHILD_NOT_IN_CLASS(7354, HttpStatus.BAD_REQUEST, "Có trẻ không thuộc lớp, tải lại trang"),
    REWARD_CHILD_DUPLICATE(7355, HttpStatus.BAD_REQUEST, "Một trẻ xuất hiện hai lần trong danh sách"),
    REWARD_TITLE_INVALID(7356, HttpStatus.BAD_REQUEST, "Danh hiệu \"{0}\" không có trong danh sách"),
    REWARD_TITLE_CONFLICT(
            7374,
            HttpStatus.BAD_REQUEST,
            "{0}: mỗi trẻ chọn một danh hiệu bé ngoan và tối đa một danh hiệu hoàn thành chương trình"),
    REWARD_PROGRAM_TITLE_INVALID(
            7357, HttpStatus.BAD_REQUEST, "{0} chưa được xác nhận hoàn thành chương trình ở đánh giá cuối năm"),
    REWARD_YEAR_END_REQUIRED(7358, HttpStatus.BAD_REQUEST, "{0} chưa có đánh giá cuối năm đã xác nhận"),
    REWARD_NOTE_TOO_LONG(7359, HttpStatus.BAD_REQUEST, "Ghi chú của {0} tối đa {1} ký tự"),
    REWARD_NOTE_DIAGNOSTIC(
            7360,
            HttpStatus.BAD_REQUEST,
            "Ghi chú của {0} có từ mang tính chẩn đoán \"{1}\", hãy mô tả điều cô quan sát được"),
    REWARD_DECISION_INVALID(7361, HttpStatus.BAD_REQUEST, "Quyết định không hợp lệ"),
    REWARD_COMMENT_REQUIRED(7362, HttpStatus.BAD_REQUEST, "Nhập lý do trả lại"),
    REWARD_COMMENT_TOO_LONG(7363, HttpStatus.BAD_REQUEST, "Ý kiến tối đa {0} ký tự"),
    CLASS_RATING_FORBIDDEN(7370, HttpStatus.FORBIDDEN, "Bạn không được xếp loại lớp {0}"),
    CLASS_RATING_MIXED_YEARS(7371, HttpStatus.BAD_REQUEST, "Chỉ lưu xếp loại các lớp cùng một năm học"),
    CLASS_RATING_NOT_OPEN(7372, HttpStatus.CONFLICT, "Kỳ xếp loại chưa bắt đầu, xếp loại được từ ngày {0}"),
    CLASS_RATING_OVERALL_REQUIRED(7373, HttpStatus.BAD_REQUEST, "Lớp {0}: chọn xếp loại chung"),
    THEME_EVALUATION_KINDERGARTEN_ONLY(7376, HttpStatus.BAD_REQUEST, "Đánh giá cuối chủ đề chỉ dành cho lớp mẫu giáo"),
    THEME_EVALUATION_THEME_NOT_FOUND(
            7377, HttpStatus.NOT_FOUND, "Không tìm thấy chủ đề trong kế hoạch năm học đã duyệt của lớp"),
    THEME_EVALUATION_NOT_STARTED(7378, HttpStatus.CONFLICT, "Chủ đề chưa bắt đầu, chưa đánh giá được"),
    THEME_EVALUATION_NOT_ENDED(7379, HttpStatus.CONFLICT, "Chủ đề chưa kết thúc, chưa xác nhận được"),
    THEME_EVALUATION_CELL_INVALID(7380, HttpStatus.BAD_REQUEST, "Có ô không thuộc bảng đánh giá, tải lại trang"),
    YEAR_SHEET_ONLY_YEAR_END(7381, HttpStatus.BAD_REQUEST, "Phiếu đánh giá sự phát triển chỉ có ở đánh giá cuối năm"),
    YEAR_SHEET_GOAL_INVALID(7382, HttpStatus.BAD_REQUEST, "Có mục tiêu không thuộc phiếu đánh giá, tải lại trang"),
    YEAR_SHEET_NOTE_TOO_LONG(7383, HttpStatus.BAD_REQUEST, "Mỗi lưu ý tối đa {0} ký tự"),
    EDU_PLAN_NOT_RELEASED(7384, HttpStatus.FORBIDDEN, "Bản này chưa ban hành"),
    // Spec 003: mốc duyệt theo thời gian dạy
    CLASS_DOC_DEADLINE_PASSED(7385, HttpStatus.CONFLICT, "Đã quá hạn gửi, cần Hiệu trưởng mở hạn"),
    SEMESTER_PACKAGE_NOT_RELEASED(7386, HttpStatus.CONFLICT, "Lịch chủ đề nhánh học kỳ chưa duyệt"),
    // Spec 004: cách duyệt cố định, phiên bản và khóa theo thời gian
    SEMESTER_PACKAGE_INCOMPLETE(
            7387, HttpStatus.BAD_REQUEST, "Học kỳ còn thiếu chủ đề nhánh, kế hoạch chủ đề hoặc kế hoạch tuần"),
    CLASS_DOC_TIME_LOCKED(
            7388, HttpStatus.CONFLICT, "Đã tới hạn, tài liệu đã khóa. Bản chưa ban hành cần Hiệu trưởng mở hạn"),
    PLAN_TIME_LOCKED(7389, HttpStatus.CONFLICT, "Năm học đã bắt đầu, kế hoạch đã khóa. Cần Hiệu trưởng mở khóa"),
    // Spec 005 FR-007a: data.details = [{ date, section }] để Web ghi chữ đỏ đúng mục
    DAY_PLAN_SECTION_EMPTY(7390, HttpStatus.BAD_REQUEST, "Kế hoạch giáo dục ngày còn mục chưa có nội dung: {0}"),
    // Đánh giá học kỳ / cuối năm (Cần): dời từ 7384–7387 sang 7391–7394 khi gộp nhánh kế hoạch giáo dục (trùng số)
    SEMESTER_ASSESSMENT_INCOMPLETE(
            7391, HttpStatus.CONFLICT, "Còn mục tiêu chưa được đánh giá, bổ sung trước khi xác nhận"),
    SEMESTER_ASSESSMENT_NOT_ENDED(7392, HttpStatus.CONFLICT, "Học kỳ chưa kết thúc, chưa xác nhận được"),
    YEAR_SHEET_DOMAIN_INVALID(7393, HttpStatus.BAD_REQUEST, "Có lĩnh vực không thuộc phiếu đánh giá, tải lại trang"),
    YEAR_END_NOT_OPEN(7394, HttpStatus.CONFLICT, "Học kỳ II chưa kết thúc, chưa xác nhận được đánh giá cuối năm"),
    REWARD_NOT_OPEN(7395, HttpStatus.CONFLICT, "Học kỳ II chưa kết thúc, chưa lập được danh sách khen thưởng cuối năm"),
    // EDU-80: data.details = [{ goalId, goalNo }], gói học kỳ thiếu MT chủ đề có thêm themeId, themeName, label
    THEME_GOALS_NOT_COVERED(7396, HttpStatus.BAD_REQUEST, "Chủ đề còn mục tiêu chưa được xếp vào ngày nào: {0}"),
    YEAR_GOALS_NOT_COVERED(7397, HttpStatus.BAD_REQUEST, "Năm học còn mục tiêu chưa được xếp: {0}"),
    REWARD_REVIEW_FORBIDDEN(
            7364,
            HttpStatus.FORBIDDEN,
            "Chỉ Phó hiệu trưởng điểm trường xem xét, Hiệu trưởng phê duyệt danh sách khen thưởng"),
    EVALUATION_MONTH_INVALID(7344, HttpStatus.BAD_REQUEST, "Chọn tháng trong năm học, từ tháng {0} đến tháng {1}"),
    // OBS-29 nhận xét tuần theo trẻ
    WEEKLY_COMMENT_WEEK_INVALID(
            7365, HttpStatus.BAD_REQUEST, "Chọn tuần trong năm học của lớp, từ tuần có ngày {0} đến tuần có ngày {1}"),
    WEEKLY_COMMENT_FUTURE_WEEK(7366, HttpStatus.BAD_REQUEST, "Tuần này chưa bắt đầu, chưa viết nhận xét được"),
    WEEKLY_COMMENT_AI_NOT_REVIEWED(
            7367, HttpStatus.BAD_REQUEST, "Còn nháp AI cô chưa xem hoặc sửa: {0}. Mở từng bản để xem lại rồi gửi"),
    WEEKLY_COMMENT_CHILD_NOT_IN_CLASS(7368, HttpStatus.BAD_REQUEST, "Trẻ không thuộc lớp trong tuần này"),
    WEEKLY_COMMENT_PARENT_FORBIDDEN(7369, HttpStatus.FORBIDDEN, "Bạn không xem được nhận xét của trẻ này"),
    WEEKLY_COMMENT_NOTHING_TO_SEND(7399, HttpStatus.BAD_REQUEST, "Chưa có nhận xét nào viết xong để gửi phụ huynh"),
    WEEKLY_COMMENT_LOCKED(
            7400, HttpStatus.CONFLICT, "Nhận xét tuần đã khóa từ {0}. Liên hệ PHT hoặc Hiệu trưởng để mở lại."),
    WEEKLY_COMMENT_NOT_LOCKED_YET(7401, HttpStatus.CONFLICT, "Tuần này chưa khóa, giáo viên vẫn sửa và gửi được"),
    WEEKLY_COMMENT_UNLOCK_ALREADY_ACTIVE(7402, HttpStatus.CONFLICT, "Lớp / tuần này đang có lần mở lại còn hiệu lực"),
    WEEKLY_COMMENT_UNLOCK_NOT_FOUND(7403, HttpStatus.NOT_FOUND, "Không tìm thấy lần mở lại nhận xét tuần"),
    WEEKLY_COMMENT_WEEK_NOT_ENDED(7398, HttpStatus.CONFLICT, "Tuần này chưa kết thúc. Nhận xét tuần mở từ ngày {0}"),
    EVALUATION_LOCKED(7404, HttpStatus.CONFLICT, "{0} đã khóa từ ngày {1}. Liên hệ PHT hoặc Hiệu trưởng để mở lại."),
    EVALUATION_NOT_LOCKED_YET(7405, HttpStatus.CONFLICT, "{0} chưa quá hạn, chưa cần mở lại"),
    EVALUATION_UNLOCK_ALREADY_ACTIVE(7406, HttpStatus.CONFLICT, "{0} của lớp này đang được mở lại"),
    EVALUATION_UNLOCK_NOT_FOUND(7407, HttpStatus.NOT_FOUND, "Không tìm thấy lần mở lại đánh giá"),
    EVALUATION_PERIOD_NOT_FOUND(7408, HttpStatus.BAD_REQUEST, "Chọn chủ đề / học kỳ / cuối năm của lớp"),
    SUBMIT_HOMEROOM_ONLY(7409, HttpStatus.FORBIDDEN, "Chỉ GV phụ trách chính được gửi duyệt"),
    EVALUATION_PROGRAM_REWARD_LOCKED(
            7413,
            HttpStatus.CONFLICT,
            "Đề xuất khen thưởng của trẻ đã gửi hoặc đã duyệt; cần trả lại danh sách trước khi đổi kết quả hoàn thành chương trình"),
    CONFIRM_HOMEROOM_ONLY(7410, HttpStatus.FORBIDDEN, "Chỉ GV phụ trách chính được xác nhận đánh giá"),
    // EDU-95: còn phần AI gợi ý chưa Giữ / Bỏ thì chưa gửi duyệt
    AI_DRAFT_PENDING(7411, HttpStatus.CONFLICT, "Còn {0} ngày có phần AI gợi ý chưa Giữ / Bỏ"),
    // EDU-97: REVIEW quá hạn phải được Hiệu trưởng mở lại trước khi xử lý tiếp.
    EDU_REVIEW_DEADLINE_PASSED(7412, HttpStatus.CONFLICT, "Đã quá hạn duyệt, cần Hiệu trưởng mở lại hạn"),
    EDU_DOMAIN_RENAME_LOCKED(7421, HttpStatus.CONFLICT, "Chỉ đổi tên lĩnh vực được trong thời gian chuẩn bị năm học"),
    THEME_EVALUATION_NO_GOALS(7414, HttpStatus.CONFLICT, "Chủ đề chưa có mục tiêu, chưa xác nhận được"),
    // EDU-118: giáo án ngày mới cần kế hoạch giáo dục chủ đề của học kỳ đã ban hành
    DAY_PLAN_SEMESTER_NOT_RELEASED(
            7415, HttpStatus.CONFLICT, "Kế hoạch giáo dục chủ đề của học kỳ {0} chưa được duyệt"),
    THEME_SEMESTER_UNKNOWN(7416, HttpStatus.CONFLICT, "Chưa xác định được học kỳ của chủ đề"),
    THEME_CELLS_LOCKED_UNTIL_END(7420, HttpStatus.CONFLICT, "Sửa được kết quả từ ngày kết thúc chủ đề"),
    THEME_EVALUATION_NO_RESULTS(7417, HttpStatus.CONFLICT, "Chưa có kết quả mục tiêu nào, chưa xác nhận được"),
    YEAR_END_NO_GOALS(
            7418, HttpStatus.CONFLICT, "Chưa có kế hoạch năm học được duyệt với mục tiêu, chưa xác nhận được"),
    YEAR_END_NO_RESULTS(
            7419, HttpStatus.CONFLICT, "Lớp chưa có kết quả đánh giá chủ đề nào, chưa xác nhận được cuối năm"),

    // ========== 80xx AI & TỆP ==========
    AI_SERVICE_UNAVAILABLE(8001, HttpStatus.SERVICE_UNAVAILABLE, "Trợ lý AI đang không khả dụng, vui lòng thử lại sau"),
    AI_TIMEOUT(8002, HttpStatus.GATEWAY_TIMEOUT, "Trợ lý AI phản hồi quá lâu, vui lòng thử lại"),
    STORAGE_UNAVAILABLE(8003, HttpStatus.SERVICE_UNAVAILABLE, "Không lưu được tệp, vui lòng thử lại sau"),
    // {0}: phần nêu định dạng được nhận (", chỉ nhận: jpg, png") hoặc rỗng
    UNSUPPORTED_MEDIA_TYPE(8004, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Định dạng tệp không được hỗ trợ{0}"),
    // {0}: phần nêu giới hạn (" (tối đa 5 MB)") hoặc rỗng
    FILE_TOO_LARGE(8005, HttpStatus.PAYLOAD_TOO_LARGE, "Tệp vượt quá dung lượng cho phép{0}"),
    UPLOAD_REQUEST_ID_REQUIRED(8006, HttpStatus.BAD_REQUEST, "Thiếu mã lần tải"),
    FILE_UNREADABLE(8007, HttpStatus.BAD_REQUEST, "Không đọc được tệp"),
    FILE_NOT_FOUND(8008, HttpStatus.NOT_FOUND, "Không tìm thấy tệp"),
    FILE_KEY_INVALID(8009, HttpStatus.BAD_REQUEST, "Mã tệp không hợp lệ"),
    STORAGE_NOT_CONFIGURED(8010, HttpStatus.SERVICE_UNAVAILABLE, "Chưa cấu hình kho lưu tệp, liên hệ quản trị"),
    FILE_NAME_INVALID(8011, HttpStatus.BAD_REQUEST, "Tên tệp không hợp lệ"),
    FILE_EMPTY(8012, HttpStatus.BAD_REQUEST, "Tệp rỗng"),
    FILE_CONTENT_MISMATCH(8013, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Nội dung tệp không khớp định dạng"),

    // ========== 90xx CHUNG & HỆ THỐNG ==========
    INVALID_REQUEST_DATA(9001, HttpStatus.BAD_REQUEST, "Dữ liệu chưa hợp lệ, xem các ô báo đỏ"),
    MALFORMED_REQUEST(9002, HttpStatus.BAD_REQUEST, "Dữ liệu gửi lên không đúng định dạng"),
    REQUIRED_FIELD_MISSING(9003, HttpStatus.BAD_REQUEST, "Thiếu thông tin bắt buộc: {0}"),
    INVALID_DATE_FORMAT(9004, HttpStatus.BAD_REQUEST, "{0} phải có dạng yyyy-MM-dd"),
    INVALID_DATE_RANGE(9005, HttpStatus.BAD_REQUEST, "Chọn khoảng ngày hợp lệ, không chọn ngày trong tương lai"),
    DATE_RANGE_TOO_LONG(9006, HttpStatus.BAD_REQUEST, "Khoảng ngày tối đa {0} ngày"),
    INVALID_VALUE(9007, HttpStatus.BAD_REQUEST, "Giá trị {0} không hợp lệ"),
    METHOD_NOT_ALLOWED(9008, HttpStatus.METHOD_NOT_ALLOWED, "Thao tác không được hỗ trợ"),
    RESOURCE_NOT_FOUND(9009, HttpStatus.NOT_FOUND, "Không tìm thấy dữ liệu"),
    INTERNAL_ERROR(9010, HttpStatus.INTERNAL_SERVER_ERROR, "Có lỗi hệ thống, vui lòng thử lại sau"),
    CONFIG_MISSING(9011, HttpStatus.INTERNAL_SERVER_ERROR, "Thiếu dữ liệu cấu hình hệ thống, liên hệ quản trị"),
    CONCURRENT_UPDATE(9012, HttpStatus.CONFLICT, "Dữ liệu vừa được người khác cập nhật, tải lại trang rồi thử lại");

    private static final DateTimeFormatter DISPLAY_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final Integer errorCode;
    private final HttpStatus httpStatus;
    private final String defaultDesc;

    ApiCode(HttpStatus httpStatus, String defaultDesc) {
        this(null, httpStatus, defaultDesc);
    }

    ApiCode(Integer errorCode, HttpStatus httpStatus, String defaultDesc) {
        this.errorCode = errorCode;
        this.httpStatus = httpStatus;
        this.defaultDesc = defaultDesc;
    }

    public int getCode() {
        return httpStatus.value();
    }

    /** Câu lỗi với giá trị thay vào {0}, {1}...; ngày hiện dd/MM/yyyy, số không tách nhóm nghìn. */
    public String format(Object... args) {
        if (args == null || args.length == 0) {
            return defaultDesc;
        }
        Object[] shown = Arrays.stream(args)
                .map(a -> a instanceof LocalDate d ? DISPLAY_DATE.format(d) : a instanceof Number n ? n.toString() : a)
                .toArray();
        return MessageFormat.format(defaultDesc, shown);
    }
}
