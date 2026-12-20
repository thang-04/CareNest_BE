# Module Map

Tổng quan dependency (L3/L4). Chi tiết từng module: `docs/modules/`.

## Dependency (A → B = service A gọi service B)

```text
 common/utils ◄── (tất cả)

 school-structure ──► (common/utils)
 identity-access  ──► (common/utils)          kiểm tra scope ở security/
 child            ──► school-structure
 attendance       ──► child, school-structure
 nutrition        ──► attendance, child, school-structure, ai-assistance
 health           ──► child, ai-assistance
 education-plan   ──► school-structure, identity-access (tên người dùng), ai-assistance (gợi ý — chưa làm)
 learning-obs     ──► child, attendance, nutrition, health, education-plan, ai-assistance
 reporting        ──► mọi module domain (query only)

 Mọi module domain ──► identity-access (CurrentUser, permission, policy trong security/authorization)
 Domain ──(event after-commit)──► notification, audit
 ai-assistance, notification, audit ──► không module domain nào
```

Thứ tự lớp (chỉ được phụ thuộc xuống dưới):

```text
L5  reporting
L4  learning-observation
L3  nutrition · health
L2  attendance
L1  child · education-plan
L0  school-structure · identity-access · ai-assistance · notification · audit · common/utils
```

## Cycle đã phá

| Cycle tiềm ẩn | Cách phá |
| --- | --- |
| identity-access ↔ school-structure/child (scope cần assignment, guardian link) | Policy ở `security/authorization/` và `AccountService` (tóm tắt phạm vi `/accounts/me`) đọc service organization + child (`StaffAssignmentService`, `ClassroomService`, `EnrollmentService`, `GuardianChildLinkService`); các service đó KHÔNG gọi ngược policy/account |
| attendance ↔ nutrition | Đăng ký ăn ở attendance; meals đọc qua AttendanceService; attendance không gọi meals, chỉ phát event `AttendanceChanged` |
| school-structure ↔ child (đổi giờ của trường ⇒ báo phụ huynh) | organization không gọi child, chỉ phát event `DailyScheduleChangedEvent`; attendance nghe và tìm phụ huynh của trẻ đang học |
| child ↔ health/learning | DevelopmentProfile ở learning (downstream); child không đọc ngược |
| domain ↔ ai-assistance | Domain build input và gọi port; AI không query domain |
| domain ↔ notification | Event mang thông tin người nhận dạng scope; notification resolve qua identity |

## Quy tắc giao tiếp (ADR-0004)

1. Service feature A chỉ gọi service feature B (guide mục 4); không inject repository của B.
2. Entity xuyên feature: ưu tiên tham chiếu ID; quan hệ JPA chỉ khi không tạo vòng (chốt khi vẽ ERD).
3. Phản ứng ngược chiều (vd. attendance → meals): Spring event sau commit (ADR-0004, PROPOSED).
4. Thêm phụ thuộc mới phải giữ thứ tự lớp ở trên; nếu cần phụ thuộc ngược ⇒ dùng event hoặc đề xuất ADR.
5. Kiểm tra: review theo Checklist guide mục 17; tự động: `ArchitectureRulesTest` (ADR-0012).
