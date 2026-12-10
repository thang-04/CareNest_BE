package com.carenest.utils.enums;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Danh mục quyền (ADR-0
 * 017). Chỉ khai quyền BE thực sự kiểm tra bằng {@code @permissionGuard}; module mới tự thêm
 * quyền của nó. Quyền chỉ trả lời "được làm hay không" — phạm vi campus/lớp/trẻ vẫn do policy kiểm (AUTH-13).
 *
 * <p>{@code defaultRoles}: role có quyền mặc định (role cố định lấy thẳng từ đây, role cấu hình được seed vào
 * {@code permission_grants}). {@code configurableRoles}: role mà HT được bật/tắt hoặc tạo ngoại lệ.
 */
public enum Permission {
    CHILD_PROFILE_VIEW(
            "child",
            "Xem hồ sơ trẻ trong phạm vi",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL, CareNestRole.TEACHER, CareNestRole.PARENT),
            // Bếp không xem hồ sơ trẻ (AUTH-05)
            EnumSet.of(CareNestRole.VICE_PRINCIPAL, CareNestRole.TEACHER)),
    // CHD-01: HT cố định toàn trường; PHT mặc định bật, chỉ trẻ campus mình (CHD-02, AUTH-02)
    CHILD_ENROLL(
            "child",
            "Tiếp nhận trẻ, nhập Excel, mở lại hồ sơ trẻ đã nghỉ",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    // AUTH-10 (user chốt 2026-11-15): HT cấp thêm được cho GV, GV chỉ sửa trẻ lớp đang dạy
    CHILD_PROFILE_EDIT(
            "child",
            "Sửa hồ sơ trẻ, khai báo sức khỏe",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL, CareNestRole.TEACHER),
            true),
    CHILD_PLACEMENT(
            "child",
            "Xếp lớp, chuyển lớp, cho trẻ nghỉ học",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    // AUTH-06: HT cấp tài khoản nghiệp vụ; PHT chỉ khi HT bật, và chỉ GV/bếp trong campus mình (StaffAccessPolicy)
    ACCOUNT_MANAGE(
            "account",
            "Cấp tài khoản, cấp lại mật khẩu tạm",
            EnumSet.of(CareNestRole.ADMIN, CareNestRole.PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL)),
    ACCOUNT_STATUS_MANAGE(
            "account",
            "Khóa / mở tài khoản",
            EnumSet.of(CareNestRole.ADMIN, CareNestRole.PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL)),
    // AUTH-16: PHT mặc định phân công GV/bếp trong campus mình
    STAFF_ASSIGNMENT_MANAGE(
            "staff",
            "Phân công nhân sự (campus, lớp)",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    // AUTH-18: PHT mặc định cấp tài khoản phụ huynh cho trẻ đang học trong campus mình
    PARENT_ACCOUNT_MANAGE(
            "child",
            "Cấp, khóa/mở tài khoản phụ huynh và liên kết với trẻ",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    YEAR_PLACEMENT_MANAGE(
            "school",
            "Xếp lớp năm học mới cho trẻ trong điểm trường phụ trách",
            EnumSet.of(CareNestRole.PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    ROOM_MANAGE(
            "school",
            "Thêm, sửa, ngừng sử dụng phòng ban trong điểm trường phụ trách",
            EnumSet.of(CareNestRole.PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    ATTENDANCE_VIEW(
            "attendance",
            "Xem điểm danh, đơn nghỉ, sức khỏe và tổng hợp trong phạm vi",
            EnumSet.of(
                    CareNestRole.PRINCIPAL,
                    CareNestRole.VICE_PRINCIPAL,
                    CareNestRole.TEACHER,
                    CareNestRole.TEAM_LEADER),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL, CareNestRole.TEACHER, CareNestRole.TEAM_LEADER),
            true),
    ATTENDANCE_RECORD(
            "attendance",
            "Ghi và sửa điểm danh, tham gia ăn của lớp phụ trách",
            EnumSet.of(CareNestRole.TEACHER, CareNestRole.TEAM_LEADER),
            EnumSet.of(CareNestRole.TEACHER, CareNestRole.TEAM_LEADER)),
    DAILY_HEALTH_RECORD(
            "attendance",
            "Ghi sức khỏe trong ngày của trẻ lớp phụ trách",
            EnumSet.of(CareNestRole.TEACHER, CareNestRole.TEAM_LEADER),
            EnumSet.of(CareNestRole.TEACHER, CareNestRole.TEAM_LEADER)),
    PICKUP_RECORD(
            "attendance",
            "Xác minh và ghi nhận trả trẻ của lớp phụ trách",
            EnumSet.of(CareNestRole.TEACHER, CareNestRole.TEAM_LEADER),
            EnumSet.of(CareNestRole.TEACHER, CareNestRole.TEAM_LEADER)),
    ATTENDANCE_UNLOCK(
            "attendance",
            "Mở lại hoặc kết thúc sớm lần mở điểm danh tại điểm trường phụ trách",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    // NUT-02 + AUTH-20: việc của mảng dinh dưỡng; PHT mặc định bật ở cơ sở mình, HT thu hồi hoặc nâng lên cả trường
    MEAL_COUNT_CONFIRM(
            "meals",
            "Xác nhận, điều chỉnh số suất",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    // AUTH-20 (Cần chốt 10/11/2026): GV/tổ trưởng luôn xem đánh giá lớp mình, HT không thu hồi; PHT theo HT cấp
    ASSESSMENT_VIEW(
            "assessment",
            "Xem đánh giá trẻ trong phạm vi",
            EnumSet.of(
                    CareNestRole.PRINCIPAL,
                    CareNestRole.VICE_PRINCIPAL,
                    CareNestRole.TEACHER,
                    CareNestRole.TEAM_LEADER),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    ASSESSMENT_RECORD(
            "assessment",
            "Ghi và sửa đánh giá trẻ của lớp phụ trách",
            EnumSet.of(CareNestRole.TEACHER, CareNestRole.TEAM_LEADER),
            EnumSet.of(CareNestRole.TEACHER, CareNestRole.TEAM_LEADER)),
    ASSESSMENT_CONFIRM(
            "assessment",
            "Xác nhận đánh giá học kỳ, chủ đề và cuối năm của lớp phụ trách",
            EnumSet.of(CareNestRole.TEACHER, CareNestRole.TEAM_LEADER),
            EnumSet.of(CareNestRole.TEACHER, CareNestRole.TEAM_LEADER)),
    ASSESSMENT_UNLOCK(
            "assessment",
            "Mở lại hoặc kết thúc sớm lần mở ngày đánh giá tại điểm trường phụ trách",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    ASSESSMENT_CLASS_REVIEW(
            "assessment",
            "Ghi xếp loại nhóm lớp tại điểm trường phụ trách",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    REWARD_REVIEW(
            "assessment",
            "Xem xét và chuyển đề xuất khen thưởng tại điểm trường phụ trách",
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    // AUTH-20: danh mục bán trú dùng chung cả trường (SCH-06); PHT mặc định tắt, HT cấp cho PHT dinh dưỡng
    NUTRITION_MANAGE(
            "meals",
            "Quản lý danh mục bán trú: thực phẩm, món, nhà cung cấp",
            EnumSet.of(CareNestRole.PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL)),
    // NUT-17 (user chốt 2026-11-15): chỉ HT cấu hình bữa, chuẩn, giá suất theo nhóm tuổi; cố định, không giao được
    MEAL_CONFIG_MANAGE(
            "meals",
            "Cấu hình bữa, chuẩn dinh dưỡng, giá suất theo nhóm tuổi",
            EnumSet.of(CareNestRole.PRINCIPAL),
            EnumSet.noneOf(CareNestRole.class)),
    // NUT-08 + AUTH-20: lập và công bố thực đơn tuần cả trường (công bố là duyệt); PHT mặc định tắt
    MENU_MANAGE(
            "meals",
            "Lập và công bố thực đơn tuần",
            EnumSet.of(CareNestRole.PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL)),
    // NUT-11 + AUTH-20: kho khô, dự trù, kiểm nhận theo điểm trường; PHT mặc định bật ở cơ sở mình,
    // HT thu hồi hoặc nâng lên cả trường
    STOCK_MANAGE(
            "meals",
            "Nhập kho khô theo điểm trường",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    // AUTH-21, AUTH-22: tài khoản bếp chung mỗi điểm trường ghi lưu mẫu, hủy mẫu, ảnh bữa; HT tắt được
    KITCHEN_RECORD(
            "meals",
            "Ghi lưu mẫu, hủy mẫu, đăng ảnh bữa ăn",
            EnumSet.of(CareNestRole.KITCHEN_STAFF),
            EnumSet.of(CareNestRole.KITCHEN_STAFF)),
    // NUT-21, INS-01 + AUTH-20: duyệt lưu/hủy mẫu, kiểm thực theo điểm trường; PHT mặc định bật ở cơ sở mình,
    // HT thu hồi hoặc nâng lên cả trường
    FOOD_SAFETY_APPROVE(
            "meals",
            "Duyệt lưu mẫu thức ăn, duyệt hủy mẫu",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL),
            true),
    // EDU-108: mã theo loại hồ sơ × soạn/duyệt; ai soạn, ai duyệt, đến lượt ai vẫn theo policy EDU-54
    EDU_SCHOOL_YEAR_PLAN_EDIT(
            "education-plan",
            "Soạn kế hoạch năm học",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(
                    CareNestRole.PRINCIPAL,
                    CareNestRole.VICE_PRINCIPAL,
                    CareNestRole.TEACHER,
                    CareNestRole.TEAM_LEADER)),
    EDU_SCHOOL_YEAR_PLAN_APPROVE(
            "education-plan",
            "Duyệt kế hoạch năm học",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL, CareNestRole.TEAM_LEADER)),
    EDU_TEAM_PLAN_EDIT(
            "education-plan",
            "Soạn kế hoạch tổ",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL, CareNestRole.TEAM_LEADER),
            EnumSet.of(
                    CareNestRole.PRINCIPAL,
                    CareNestRole.VICE_PRINCIPAL,
                    CareNestRole.TEACHER,
                    CareNestRole.TEAM_LEADER)),
    EDU_TEAM_PLAN_APPROVE(
            "education-plan",
            "Duyệt kế hoạch tổ",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL),
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL, CareNestRole.TEAM_LEADER)),
    EDU_SEMESTER_PACKAGE_EDIT(
            "education-plan",
            "Soạn kế hoạch giáo dục chủ đề (chủ đề nhánh, kế hoạch chủ đề, kế hoạch tuần theo kỳ)",
            EnumSet.of(
                    CareNestRole.PRINCIPAL,
                    CareNestRole.VICE_PRINCIPAL,
                    CareNestRole.TEACHER,
                    CareNestRole.TEAM_LEADER),
            EnumSet.of(
                    CareNestRole.PRINCIPAL,
                    CareNestRole.VICE_PRINCIPAL,
                    CareNestRole.TEACHER,
                    CareNestRole.TEAM_LEADER)),
    EDU_SEMESTER_PACKAGE_APPROVE(
            "education-plan",
            "Duyệt kế hoạch giáo dục chủ đề",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL, CareNestRole.TEAM_LEADER),
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL, CareNestRole.TEAM_LEADER)),
    EDU_THEME_PLAN_EDIT(
            "education-plan",
            "Soạn kế hoạch giáo dục ngày (kế hoạch tuần, kế hoạch ngày)",
            EnumSet.of(
                    CareNestRole.PRINCIPAL,
                    CareNestRole.VICE_PRINCIPAL,
                    CareNestRole.TEACHER,
                    CareNestRole.TEAM_LEADER),
            EnumSet.of(
                    CareNestRole.PRINCIPAL,
                    CareNestRole.VICE_PRINCIPAL,
                    CareNestRole.TEACHER,
                    CareNestRole.TEAM_LEADER)),
    EDU_THEME_PLAN_APPROVE(
            "education-plan",
            "Duyệt kế hoạch giáo dục ngày",
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL, CareNestRole.TEAM_LEADER),
            EnumSet.of(CareNestRole.PRINCIPAL, CareNestRole.VICE_PRINCIPAL, CareNestRole.TEAM_LEADER)),
    // Quyết định 11/11/2026: cấu hình kế hoạch chỉ HT; PHT mặc định tắt, HT bật được
    EDU_PLAN_CONFIG(
            "education-plan",
            "Sửa cấu hình lĩnh vực, dòng hoạt động kế hoạch giáo dục",
            EnumSet.of(CareNestRole.PRINCIPAL),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL)),
    // Tiền 24/11/2026 (EDU-108, EDU-110 (7)): chỉ là ngoại lệ theo PHT, không có ô ở ma trận vai trò. PHT mặc định là
    // chuyên môn; REVOKE (PHT dinh dưỡng) ⇒ mất mã soạn/duyệt, cấu hình KHGD, chỉ xem bản đã ban hành
    EDU_ACADEMIC_DUTY(
            "education-plan",
            "Phụ trách chuyên môn kế hoạch giáo dục",
            EnumSet.noneOf(CareNestRole.class),
            EnumSet.of(CareNestRole.VICE_PRINCIPAL)),
    // Không giao được cho ai: nếu giao, người được giao tự cấp thêm quyền cho mình (AUTH-11)
    PERMISSION_MANAGE(
            "account", "Quản lý phân quyền", EnumSet.of(CareNestRole.PRINCIPAL), EnumSet.noneOf(CareNestRole.class));

    /**
     * Role có hàng trong ma trận; quyền các role khác cố định trong code (AUTH-11). TEAM_LEADER theo AUTH-23.
     * PRINCIPAL chỉ có ô cho 8 mã soạn/duyệt kế hoạch giáo dục (EDU-110), mã khác của HT vẫn cố định.
     */
    public static final Set<CareNestRole> CONFIGURABLE_ROLES = Collections.unmodifiableSet(EnumSet.of(
            CareNestRole.PRINCIPAL,
            CareNestRole.VICE_PRINCIPAL,
            CareNestRole.TEACHER,
            CareNestRole.KITCHEN_STAFF,
            CareNestRole.TEAM_LEADER));

    /** EDU-110: 8 mã soạn/duyệt theo loại hồ sơ — chuỗi duyệt suy từ ma trận nên không có ngoại lệ theo người. */
    public static final Set<Permission> EDU_WORKFLOW = Collections.unmodifiableSet(EnumSet.of(
            EDU_SCHOOL_YEAR_PLAN_EDIT,
            EDU_SCHOOL_YEAR_PLAN_APPROVE,
            EDU_TEAM_PLAN_EDIT,
            EDU_TEAM_PLAN_APPROVE,
            EDU_SEMESTER_PACKAGE_EDIT,
            EDU_SEMESTER_PACKAGE_APPROVE,
            EDU_THEME_PLAN_EDIT,
            EDU_THEME_PLAN_APPROVE));

    private final String module;
    private final String description;
    private final Set<CareNestRole> defaultRoles;
    private final Set<CareNestRole> configurableRoles;
    private final boolean campusScoped;

    Permission(String module, String description, Set<CareNestRole> defaultRoles, Set<CareNestRole> configurableRoles) {
        this(module, description, defaultRoles, configurableRoles, false);
    }

    Permission(
            String module,
            String description,
            Set<CareNestRole> defaultRoles,
            Set<CareNestRole> configurableRoles,
            boolean campusScoped) {
        this.module = module;
        this.description = description;
        this.defaultRoles = Collections.unmodifiableSet(defaultRoles);
        this.configurableRoles = Collections.unmodifiableSet(configurableRoles);
        this.campusScoped = campusScoped;
    }

    public String module() {
        return module;
    }

    public String description() {
        return description;
    }

    public Set<CareNestRole> defaultRoles() {
        return defaultRoles;
    }

    public Set<CareNestRole> configurableRoles() {
        return configurableRoles;
    }

    /** Mã sửa theo mảng: GRANT nhận phạm vi điểm trường hoặc cả trường (AUTH-20); mã khác chỉ có/không. */
    public boolean campusScoped() {
        return campusScoped;
    }

    public boolean isConfigurableFor(CareNestRole role) {
        return configurableRoles.contains(role);
    }

    public boolean overridable() {
        return !EDU_WORKFLOW.contains(this);
    }

    public static boolean isConfigurableRole(CareNestRole role) {
        return CONFIGURABLE_ROLES.contains(role);
    }

    /**
     * Quyền cố định: mặc định của role mà HT không bật/tắt được. Role cố định (ADMIN, PRINCIPAL, PARENT) ⇒ mọi quyền
     * mặc định; role cấu hình được ⇒ chỉ quyền mặc định không nằm trong ma trận (vd. GV xem đánh giá).
     */
    public static Set<Permission> fixedPermissionsOf(CareNestRole role) {
        EnumSet<Permission> result = EnumSet.noneOf(Permission.class);
        for (Permission permission : values()) {
            if (permission.defaultRoles.contains(role) && !permission.isConfigurableFor(role)) {
                result.add(permission);
            }
        }
        return result;
    }

    /** Quyền HT được bật/tắt cho role (gồm cả mã chỉ là ngoại lệ theo người); role cố định ⇒ rỗng. */
    public static Set<Permission> configurablePermissionsOf(CareNestRole role) {
        EnumSet<Permission> result = EnumSet.noneOf(Permission.class);
        for (Permission permission : values()) {
            if (permission.isConfigurableFor(role)) {
                result.add(permission);
            }
        }
        return result;
    }

    /** Mã có ô ở ma trận vai trò; `EDU_ACADEMIC_DUTY` chỉ là ngoại lệ theo PHT. */
    public boolean inRoleMatrix() {
        return this != EDU_ACADEMIC_DUTY;
    }

    public static Set<Permission> roleMatrixPermissionsOf(CareNestRole role) {
        EnumSet<Permission> result = EnumSet.noneOf(Permission.class);
        configurablePermissionsOf(role).stream()
                .filter(Permission::inRoleMatrix)
                .forEach(result::add);
        return result;
    }

    /** Mã bị bỏ khi PHT bị REVOKE `EDU_ACADEMIC_DUTY` (PHT dinh dưỡng): soạn/duyệt và cấu hình KHGD. */
    public static final Set<Permission> EDU_ACADEMIC_ONLY = Collections.unmodifiableSet(EnumSet.of(
            EDU_SCHOOL_YEAR_PLAN_EDIT,
            EDU_SCHOOL_YEAR_PLAN_APPROVE,
            EDU_TEAM_PLAN_EDIT,
            EDU_TEAM_PLAN_APPROVE,
            EDU_SEMESTER_PACKAGE_EDIT,
            EDU_SEMESTER_PACKAGE_APPROVE,
            EDU_THEME_PLAN_EDIT,
            EDU_THEME_PLAN_APPROVE,
            EDU_PLAN_CONFIG));

    public static Optional<Permission> fromCode(String code) {
        return Arrays.stream(values())
                .filter(permission -> permission.name().equals(code))
                .findFirst();
    }
}
