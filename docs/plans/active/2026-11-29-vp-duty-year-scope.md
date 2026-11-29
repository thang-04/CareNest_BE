---
title: Giao mảng PHT theo năm học (dinh dưỡng, chuyên môn) và tự hết hạn khi hết năm
status: blocked
owner: Thắng
jira: G94-526 / BE-FEAT-194 · FE: G94-527 / FE-FEAT-195
branch: feature/G94-526-BE-FEAT-194-vp-duty-year-scope (từ dev, chưa tạo) · FE feature/G94-527-FE-FEAT-195-vp-duty-year-scope
modules: [identity-access, education-plan]
rules: [AUTH-02, AUTH-10, AUTH-20, CHD-01, EDU-108, EDU-110]
risk: high
created: 2026-11-29
updated: 2026-11-29
---
# Giao mảng PHT theo năm học và tự hết hạn khi hết năm

Làm trên `dev` (đã có EDU-108/110, G94-445 của Tiến). Plan BE; FE chỉ phần client (phase 3).

## Context
PHT năm nay phụ trách dinh dưỡng, năm sau chuyên môn. Hai vấn đề:
1. Quyền HT giao riêng cho từng người (`permission_grants` dòng `user_id`) không gắn năm học nên sang năm mới còn nguyên: `V122__consolidate_auth_tables.sql`. Kích hoạt/đóng năm không đụng quyền: `SchoolYearServiceImpl.activateSchoolYear/closeSchoolYear`.
2. Chuyên môn đang là **mặc định bật** cho mọi PHT (hồ sơ trẻ, đánh giá trẻ: V7, V114; 8 mã soạn/duyệt KHGD: `V190__edu_plan_permissions.sql`; `EDU_ACADEMIC_DUTY` thêm vào khi không bị REVOKE: `EffectivePermissionResolver.java` phần "Tiền 24/11/2026"). PHT dinh dưỡng phải bị REVOKE mới mất. Nếu để dòng REVOKE hết hạn theo năm thì PHT tự quay lại chuyên môn — tự hết hạn làm **tăng** quyền. Nên phải đảo: chuyên môn là việc phải giao.
- FE giao nhanh: `vpTaskAreas.js` (preset `nutrition` có `offAreas: ['education']`), `vpTasks.js` (`vpOverridesFromDraft`).

## Quyết định đã chốt (user, 29/11/2026)
1. Hết năm học, mọi dòng giao riêng (bật thêm, tắt bớt, nâng cả trường) của mọi vai trò cấu hình được (PHT, GV, tổ trưởng, bếp) hết hạn. Ma trận theo vai trò không đổi.
2. Chuyên môn là mảng giao như dinh dưỡng: mặc định tắt, "Phụ trách chuyên môn" là cấp thêm. **Đảo chốt Tiền 24/11 (EDU-108/110)** — cần báo Tiến, mời review phase 2.
3. Dùng lại cấu hình năm học có sẵn, chỉ đọc `SchoolYearService`; không sửa module năm học (Cần).
4. Màn gán ghi rõ thời hạn (hết năm học thì hết quyền); gỡ (tay hoặc tự hết hạn) đều ghi lịch sử `permission_change_log`.
5. Thắng tự sửa chỗ kiểm quyền KHGD (module Tiến); Tiến review.

6. **(Phase 4, user duyệt 29/11/2026)** Thêm nút "Giữ cho năm mới": trong giai đoạn chuẩn bị, HT chuyển việc giao riêng của một người sang năm sắp tới, không để khoảng trống sau kích hoạt — user chọn phương án B, 29/11/2026. Việc giao riêng của năm sắp tới có hiệu lực từ ngày chuẩn bị (Tiền: PHT có quyền từ ngày chuẩn bị).

## Thiết kế
**Giữ cho năm mới (phase 4, chờ duyệt — đổi contract)**
- Hiệu lực = năm ACTIVE, hoặc năm PLANNED đã tới ngày chuẩn bị (`prep_date`, mặc định ngày bắt đầu trừ 1 tháng, `SchoolYear` dòng ~108). `findEffectiveByUserId` nhận thêm `today`; nơi gọi truyền `LocalDate.now(clock)`.
- Endpoint mới `POST /accounts/{userId}/permission-overrides/carry-over` (PERMISSION_MANAGE, body `{reason}`): chuyển **mọi** dòng giao riêng của người đó sang năm PLANNED đang chuẩn bị (đổi `school_year_id`, một dòng/người/mã nên không nhân đôi); mỗi dòng ghi lịch sử cùng trạng thái, lý do "Giữ cho năm học <tên>". Trả `UserPermissionOverridesResponse` như cũ. Chưa tới giai đoạn chuẩn bị ⇒ tái dùng `ApiCode.SCHOOL_YEAR_NOT_PREPARING`; không có năm sắp tới ⇒ tái dùng mã không tìm thấy năm học; không thêm `ApiCode` mới.
- Lúc năm mới kích hoạt, dòng đã giữ thành năm ACTIVE và tiếp tục hiệu lực; dòng chưa giữ hết hạn như phase 1.
- FE: nút "Giữ cho năm mới" ở màn Việc của PHT và màn ngoại lệ GV/tổ trưởng/bếp, chỉ hiện khi có năm PLANNED đang chuẩn bị (`preparing` từ API năm học); sau khi bấm ghi chú thời hạn đổi sang năm mới.

**Hết hạn theo năm**
- Thêm `school_year_id` (FK `school_years`) vào dòng `permission_grants` có `user_id`; ràng buộc unique `(user_id, permission_code)` giữ nguyên (dọn dòng năm cũ trước khi lưu).
- Lưu giao riêng: gắn năm đang ACTIVE (`SchoolYearService.getSchoolYears(user, ACTIVE)`); không có năm ACTIVE thì gắn năm PLANNED sớm nhất (`findNextPlannedYear()`), chỉ có hiệu lực khi năm đó kích hoạt.
- Tính quyền: `CurrentUserService` lọc override theo năm ACTIVE trước khi vào `EffectivePermissionResolver`. Năm đóng lúc nào, quyền hết lúc đó.
- Dọn: job `@Scheduled` trong identity-access tìm dòng thuộc năm CLOSED (`findSchoolYearDetail`: `closedAt`, `closedBy`, `name`), ghi `permission_change_log` (trước GRANT/REVOKE → sau INHERIT, lý do "Hết hạn cùng năm học <tên>", người = `closedBy`, một batch mỗi năm) rồi xoá dòng.
- **Khác plan (phase 1):** (a) giờ ghi lịch sử là lúc job chạy (`changed_at` do DB đặt), không phải `closedAt`; quyền vẫn hết đúng lúc năm đóng nhờ lọc theo năm ACTIVE. (b) Response `permission-overrides` **không đổi** (không đụng contract); FE lấy tên năm và `endDate` từ API năm học có sẵn để ghi chú thời hạn. (c) Rule ID là **AUTH-30** (AUTH-24 đã dùng cho phân công GV).

**Chuyên môn thành mảng giao**
- Migration: xoá dòng ma trận `VICE_PRINCIPAL` của 7 mã `CHILD_ENROLL, CHILD_PROFILE_EDIT, CHILD_PLACEMENT, PARENT_ACCOUNT_MANAGE, ASSESSMENT_UNLOCK, ASSESSMENT_CLASS_REVIEW, REWARD_REVIEW`. **8 mã `EDU_*_PLAN/PACKAGE_EDIT/APPROVE` (V190) KHÔNG xoá khỏi ma trận**: ô tick theo vai trò quyết định chuỗi duyệt (`workflow_policy`, EDU-110) và các luật BR1.x (mỗi loại hồ sơ đúng một vai trò Soạn, ít nhất một vai trò Duyệt); xoá tick PHT sẽ đổi chuỗi và có thể vi phạm luật. Chỉ chặn theo người qua `EDU_ACADEMIC_DUTY` trong `EffectivePermissionResolver`. `EDU_PLAN_CONFIG` giữ nguyên (đã tắt mặc định).
- `EffectivePermissionResolver`: PHT chỉ có 8 mã soạn/duyệt KHGD và `EDU_ACADEMIC_DUTY` khi có GRANT `EDU_ACADEMIC_DUTY` (đảo `academicDutyRevoked`). Xem KHGD vẫn theo vai trò + phân công còn hiệu lực (AUTH-02: mảng không được giao thì xem cả trường). `EDU_ACADEMIC_ONLY` giữ làm danh sách mã đi theo duty.
- Dữ liệu cũ (cùng migration): PHT đang có phân công hiện hành, **không** có REVOKE `EDU_ACADEMIC_DUTY` ⇒ GRANT `EDU_ACADEMIC_DUTY` + 7 mã trên cho năm ACTIVE (lý do "Chuyển sang giao mảng chuyên môn"), để không ai mất quyền giữa năm. Xoá REVOKE `EDU_ACADEMIC_DUTY` và REVOKE 7 mã trên (mặc định đã tắt). Mọi dòng giao riêng còn lại gắn năm ACTIVE.
- `EduPlanAccessPolicy`: kiểm "là PHT còn phân công" cho quyền xem không dựa vào mã duyệt nữa (tránh PHT dinh dưỡng mất quyền xem).

**FE (phase 3)**
- `vpTaskAreas.js`: thêm nhóm "Đánh giá trẻ" (3 việc, `checkGaps`); preset `academic` = hồ sơ trẻ + đánh giá trẻ + kế hoạch giáo dục là **cấp thêm**; bỏ `offAreas` của preset `nutrition`; `EDU_ACADEMIC_DUTY` hết kiểu "mặc định bật".
- Ghi chú thời hạn (tên năm, `endDate`) ở `VpTaskEditor.jsx`, `UserOverridesPage.jsx`, `OverrideWizardModal.jsx` và hộp xác nhận lưu: "Hiệu lực đến khi kết thúc năm học … (dự kiến dd/mm/yyyy). Hết năm, việc giao riêng tự hết hạn và được ghi vào lịch sử."
- Lịch sử phân quyền hiện dòng hết hạn.

## Làm rõ nghiệp vụ
- **Rule:** cập nhật AUTH-02, AUTH-10, AUTH-20, CHD-01, EDU-108, EDU-110 (đổi mặc định), thêm AUTH-30 "giao riêng theo năm học" — nguồn "user chốt 29/11/2026".
- **Ảnh hưởng:** contract override response thêm `schoolYear`; catalog không thêm mã. FE: màn Việc của PHT, ngoại lệ, lịch sử. APP: grep 7 mã đổi mặc định trong `docs/system/CROSS_REPO_MAP.md` trước phase 2.
- **Chủ module:** Thắng (account, permission); Tiến (`EduPlanAccessPolicy`, chuỗi duyệt KHGD) review; năm học (Cần) chỉ đọc.

### Câu hỏi mở
- [x] User duyệt plan viết lại theo `dev` (29/11/2026).
- [x] Giai đoạn chuẩn bị năm mới (Tiền trả lời 29/11/2026): PHT có quyền từ ngày chuẩn bị nên duyệt được. Khớp thiết kế: việc giao riêng gắn năm đang hoạt động, vẫn hiệu lực suốt giai đoạn chuẩn bị tới lúc năm mới kích hoạt. Khoảng trống còn lại chỉ là từ lúc kích hoạt tới lúc HT giao lại; xử lý ở phase 3 (cảnh báo "chưa có PHT được giao"), "Giữ như năm trước" để sau.
- [ ] Phase 2, hỏi Tiến (EDU-110): khi chưa PHT nào được giao chuyên môn, bước "PHT duyệt" trong chuỗi GV → Tổ trưởng → PHT → HT chờ hay bị bỏ qua? Tổ trưởng chỉ bị ảnh hưởng ở điểm này; phase 1 không đụng chuỗi duyệt.

## Acceptance criteria
- **AC-1** (AUTH-30): PHT A được giao `MENU_MANAGE` năm 2026–2027; khi 2027–2028 kích hoạt thì A không còn `MENU_MANAGE`, lịch sử có dòng "Hết hạn cùng năm học 2026–2027".
- **AC-2** (AUTH-30): A bị tắt một việc mặc định bật ở năm cũ; sang năm mới A về mặc định, không còn dòng tắt.
- **AC-3** (AUTH-30): Không có năm ACTIVE, HT giao `STOCK_MANAGE` ⇒ gắn năm PLANNED sớm nhất, chưa hiệu lực tới khi năm kích hoạt.
- **AC-4** (AUTH-30): Năm đã đóng nhưng job chưa chạy ⇒ dòng đó không được tính quyền.
- **AC-5** (EDU-108 mới): PHT B không có GRANT `EDU_ACADEMIC_DUTY` không soạn/duyệt được KHGD nhưng xem được cả trường; có GRANT thì làm được; hết năm lại về chỉ xem.
- **AC-6** (CHD-01 mới): PHT chưa được giao chuyên môn không tiếp nhận trẻ được; HT vẫn được.
- **AC-7** (FE): bật việc giao riêng hoặc bấm "Phụ trách …" hiện thời hạn đến hết năm đang hoạt động.
- **AC-8** (AUTH-30): giao riêng của GV/bếp cũng hết hạn theo năm và hiện ghi chú thời hạn ở màn ngoại lệ.
- **AC-9** (migration): PHT đang là chuyên môn trước migration vẫn soạn/duyệt được ngay sau migration (cấp bù); PHT đang dinh dưỡng (có REVOKE) không được cấp bù.

- **AC-10** (AUTH-30): HT giữ việc của PHT A cho năm sắp tới trong giai đoạn chuẩn bị ⇒ A vẫn có quyền, lịch sử có dòng "Giữ cho năm học …"; khi năm mới kích hoạt A vẫn có quyền và không có dòng hết hạn của A.
- **AC-11** (AUTH-30): Chưa tới ngày chuẩn bị hoặc không có năm sắp tới ⇒ nút bị từ chối bằng mã lỗi có sẵn, dữ liệu không đổi.
- **AC-12** (AUTH-30): Dòng đã giữ cho năm sắp tới có hiệu lực từ ngày chuẩn bị, trước đó chưa tính.

## Key decisions
| Quyết định | Chọn | Phương án khác | Vì sao |
| --- | --- | --- | --- |
| Hướng chuyên môn | Mặc định tắt, giao mới có | Giữ mặc định bật + REVOKE (dev) | Hết hạn REVOKE sẽ tự tăng quyền; user chốt 29/11 |
| Cái gì hết hạn | Mọi dòng giao riêng, mọi vai trò | Chỉ GRANT, chỉ PHT | User chốt 29/11 |
| Cách hết hạn | Lọc theo năm ACTIVE + job dọn ghi lịch sử theo `closedAt` | Event từ `SchoolYearService`; job theo ngày | Không sửa module Cần; lọc đảm bảo đúng hạn |
| Giao trước cho năm sau | Không (trừ khi chưa có năm ACTIVE) | Chọn năm khi giao | YAGNI; HT làm thay trong lúc chờ |
| Danh sách "Giữ như năm trước" ở màn kích hoạt | Chưa làm | Làm ở màn của Cần | Ngoài yêu cầu |

## Phases
### Phase 1 — BE: giao riêng theo năm, hết hạn, lịch sử (AC-1..4, 8)
- Files: C `V214__permission_grants_school_year.sql` (số kế tiếp trên dev) · C `PermissionYearExpiryJob` · M `CurrentUserService` · M `PermissionServiceImpl` · M entity/repo override · M DTO override
- Exit: `node scripts/verify.mjs` → `VERIFY PASS full`, skip 0. **Dừng chờ review.**
### Phase 2 — BE: chuyên môn thành mảng giao (AC-5, 6, 9)
- Files: C `V215__vp_academic_duty_grant_only.sql` · M `EffectivePermissionResolver` · M `Permission.java` (vùng dùng chung) · M `EduPlanAccessPolicy` (Tiến review) · M BUSINESS_RULES, ADR-0017 hệ quả
- Exit: như trên. **Dừng chờ review.**
### Phase 3 — FE: nhóm việc, giao nhanh, ghi chú thời hạn, lịch sử (AC-7, 8)
- Files (FE): M `vpTaskAreas.js` · `VpTaskEditor.jsx` · `UserOverridesPage.jsx` · `OverrideWizardModal.jsx` · lịch sử phân quyền
- Exit: FE `npm run verify` pass. **Dừng chờ review.**

### Phase 4 — "Giữ cho năm mới" (user duyệt 29/11/2026; AC-10..12)
- BE: M `UserPermissionOverrideRepository.findEffectiveByUserId(userId, today)` (+ nơi gọi: `CurrentUserService`, `PermissionServiceImpl`, `CampusPermissionRecipients`) · C `carryOverPermissionOverrides` ở `PermissionService/Impl` · M `PermissionController` (endpoint mới) · M `docs/api/openapi.yaml` (snapshot, chạy với `-Dopenapi.snapshot.update=true`) · test + `PermissionControllerTest`.
- FE: nút + gọi API ở `VpTaskEditor.jsx`, `UserOverridesPage.jsx`; service `permissionService.js`. Tác động: FE 2 màn; APP không gọi nhóm API này (kiểm bằng `docs/system/FE_API_CALLS.md` trước khi làm).
- Exit: `./mvnw test` đạt, FE `npm run verify` đạt. **Dừng chờ review.**

## Rủi ro & rollback
| Rủi ro | Tác động | Giảm thiểu | Rollback |
| --- | --- | --- | --- |
| Đầu năm chưa ai được giao chuyên môn/dinh dưỡng | Không ai ngoài HT làm việc mảng | HT làm thay; cảnh báo "chưa có PHT được sửa" | Giao lại ở màn Việc của PHT |
| Cấp bù sai khi migrate | PHT mất hoặc thừa quyền | Test AC-9; chạy thử trên bản sao dữ liệu UAT | Revert phase 2 |
| Job lỗi | Thiếu dòng lịch sử hết hạn | Lọc năm ACTIVE vẫn chặn quyền; lần sau ghi bù | Chạy lại job |
| Số migration trùng nhánh khác | Flyway lỗi | Kiểm số kế tiếp trên `dev` ngay trước khi tạo | Đổi số |

## Validation log
- [x] Khẳng định về code có tên file/lớp (dev: `EffectivePermissionResolver`, `V190`, `Permission.java`)
- [x] Đổi contract ⇒ consumer: FE 3 màn; APP chờ grep
- [x] Mỗi AC có test; mỗi phase có Exit
- [x] 3 phase, mỗi phase một PR
- [x] Không dùng rule PENDING/OPEN như đã chốt
- [ ] Số dòng/ký hiệu `file:line` còn phải kiểm lại khi tạo nhánh từ dev

## Progress log
- Plan tổng thể còn chờ Tiến xác nhận câu hỏi EDU-110 của phase 2; phase 4 đã được user duyệt riêng.
### 2026-11-29 — Phase 1 làm xong, chờ review
- Làm: V214 (`school_year_id`, backfill năm ACTIVE/PLANNED), `PermissionYearExpiry` (job `PT1H` + dọn theo người trước khi lưu), lọc quyền theo năm ACTIVE ở `CurrentUserService`/`PermissionServiceImpl`/`CampusPermissionRecipients`, giao mới gắn năm, rule AUTH-30 + DATA_DICTIONARY.
- Test: `PermissionYearExpiryTest` (4), `UserPermissionOverrideYearIntegrationTest` (3, PostgreSQL thật qua Testcontainers, chạy cả migration tới V214), cập nhật `PermissionServiceImplTest`, `CurrentUserServiceTest`, `CampusPermissionRecipientsTest`; `ArchitectureRulesTest`, `OpenApiSnapshotTest`, `EffectivePermissionResolverTest` pass.
- Chưa commit

### 2026-11-29 — Phase 4 phần BE xong, chờ review (FE chưa làm)
- Làm: `findEffectiveByUserId(userId, today)` tính thêm năm PLANNED đã tới ngày chuẩn bị (`prep_date`, mặc định ngày bắt đầu trừ 1 tháng); `POST /accounts/{userId}/permission-overrides/carry-over` (`CarryOverPermissionOverridesRequest`, lý do ≤ 400 ký tự); `CurrentUserService` thêm `Clock`; snapshot `openapi.yaml` +34 dòng, `API_INDEX.md`.
- Test: `PermissionServiceImplTest` +3 (giữ thành công, chưa tới ngày chuẩn bị, không có năm sắp tới), `PermissionControllerTest` +1 và danh sách từ chối vai trò, `UserPermissionOverrideYearIntegrationTest` +2 (PostgreSQL thật: hiệu lực từ ngày chuẩn bị, ngày chuẩn bị bỏ trống). Nhóm test liên quan 64 test pass.
- FE (nút "Giữ cho năm mới", 2 màn) chưa làm: cần nhánh FE `feature/G94-527-FE-FEAT-195-vp-duty-year-scope`, chờ user cho phép tạo.
