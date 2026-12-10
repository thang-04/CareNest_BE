---
title: Tách JSON lịch chủ đề nhánh thành 3 bảng (edu_branches, edu_branch_calendars, edu_branch_week_notes)
status: in-progress   # Tiền chốt 10/12/2026: giữ offset, rule ở service, chuyển JSON cũ, test sai thì viết lại
owner: Tiền
branch: feature/G94-572-BE-FEAT-185-split-class-docs
modules: [education-plan]
rules: [EDU-12, EDU-13, EDU-14, EDU-23, EDU-39, EDU-56, EDU-59, EDU-66, EDU-76, EDU-100, EDU-102, EDU-111, EDU-118]
risk: high (đổi schema, nhiều test tích hợp)
created: 2026-12-10
---
# Đề xuất: lịch chủ đề nhánh của lớp bỏ JSON

Nguồn đọc: `ke_hoach_giao_duc.md` (EDU trên), `EduClassDocServiceImpl`, `EduTeachingCalendar`, `YearPlanPublicationValidator`,
`EduYearPlanServiceImpl.saveTemplates`, `EduTeamUpdateGenerator.copyContent`, `EduPlanCalendarQueryServiceImpl`, V96/V101/V256/V257,
FE `branchCalendar.mjs`. Chưa chạy integration test (Testcontainers).

## 1. Hiện trạng (đã xác nhận trong code)

| Thứ | Hiện lưu | Ghi chú |
|---|---|---|
| Mẫu nhánh của kế hoạch | bảng `edu_plan_branch_templates` (hai cột chủ sở hữu năm/tổ, CHECK đúng một) | `theme_id` khóa ngoại ghép theo kế hoạch; `source_template_id` self-FK `ON DELETE RESTRICT`; ngày được rỗng khi còn nháp |
| Nhánh của lớp | JSON `edu_branch_calendars.content.branches[]` | `{key UUID, themeId, sourceTemplateId, name, startDate, endDate, weekNotes{offset→chữ}}` |
| Ghi chú tuần | `branches[].weekNotes`, khóa là **chỉ số tuần trong nhánh** ("0","1"…), không phải ngày | BE kiểm khóa nằm trong [0, số tuần học của nhánh) |
| Lịch chủ đề lớn của lớp | JSON `content.themeSchedules[]` | **Luôn bằng** `edu_themes` của kế hoạch tổ (`validateBranchIdentity`: "chủ đề lớn chỉ đọc") ⇒ dữ liệu dư |
| `names`, `notes` (theo ngày thứ Hai) | JSON, **suy ra** từ nhánh bằng `projectBranch` | Khi lưu, BE so với kết quả tính ("dữ liệu tuần không khớp nhánh") ⇒ dữ liệu dư |
| Đầu hồ sơ | dòng `edu_branch_calendars` (`doc_key`, `status`, `version`, `history`, …) | Dòng **tồn tại** = "lớp đã lưu lịch riêng" (EDU-14 30/11) |
| Trigger DB | V257 đọc `content -> 'themeSchedules'` | Dự phòng bằng `edu_themes.start_date` |

## 2. Ba bảng đề xuất

### 2.1 `edu_branches` (đổi tên từ `edu_plan_branch_templates`, mở rộng)
Một bảng cho cả **mẫu của kế hoạch** và **nhánh của lớp**. Phân biệt bằng `calendar_id`.

| Cột | Mẫu | Nhánh lớp | Ghi chú |
|---|---|---|---|
| `id` | identity (giữ nguyên) | | |
| `school_year_plan_id`, `team_plan_id` | một trong hai | luôn `team_plan_id` (= kế hoạch tổ của lịch) | giữ CHECK `num_nonnulls(...) = 1` |
| `calendar_id` | NULL | → `edu_branch_calendars(id)` `ON DELETE CASCADE` | |
| `branch_key` UUID | NULL | NOT NULL | unique `(calendar_id, branch_key)` (chỉ dòng lớp) |
| `theme_id` | có | có | khóa ngoại ghép `(plan, theme_id)` → `edu_themes` **đã có sẵn**, tự áp cho nhánh lớp |
| `source_branch_id` (đổi tên từ `source_template_id`) | bản mẫu v(n-1) | mẫu đã lấy | self-FK `RESTRICT` như cũ |
| `lineage_id` | có | NULL | |
| `name` | NOT NULL (được rỗng) | giống | |
| `start_date`, `end_date` | được rỗng khi nháp | giống | CHECK `start <= end` giữ nguyên |
| `sort_order` | có | thứ tự theo ngày | |
| `created_at`, `updated_at` | có | | |

Ràng buộc thêm:
- `CHECK ((calendar_id IS NULL) = (branch_key IS NULL) AND (calendar_id IS NULL OR team_plan_id IS NOT NULL))`.
- Khóa ngoại ghép `(calendar_id, team_plan_id)` → `edu_branch_calendars(id, team_plan_id)` (cần thêm `UNIQUE (id, team_plan_id)` ở bảng lịch) để nhánh luôn cùng kế hoạch với lịch.
- Không đặt unique `(calendar_id, source_branch_id)`: code hiện cho dùng một mẫu nhiều lần.

### 2.2 `edu_branch_calendars` (giữ nguyên, là đầu hồ sơ)
Giữ `doc_key`, `status`, `version`, `history`… Cột `content` để `{}` (chưa bỏ). **Không bỏ được bảng này** vì dòng phải tồn tại cả khi lớp xóa hết nhánh (xem 3.3).

### 2.3 `edu_branch_week_notes`
`(branch_id → edu_branches ON DELETE CASCADE, week_offset SMALLINT >= 0, note TEXT không rỗng)`, khóa chính `(branch_id, week_offset)`.
Giữ **chỉ số tuần trong nhánh** để hành vi y hệt hiện tại (ghi chú đi theo nhánh khi dời ngày).

### Không lưu nữa (suy ra khi đọc)
`themeSchedules` (đọc `edu_themes`), `names`, `notes`, `schemaVersion`, `calendarRevision` (dùng `version` của lịch).

## 3. Các trường hợp (từ nghiệp vụ và code)

### 3.1 Tồn tại của lịch
| # | Trường hợp | Nguồn | Xử lý |
|---|---|---|---|
| 1 | Lớp chưa lưu lịch riêng | EDU-14 (30/11), `branchNames` | Không có dòng lịch; tên nhánh lấy từ mẫu đã ban hành (có tên, đủ ngày, phủ trọn tuần). Cần đọc mẫu với `calendar_id IS NULL` |
| 2 | Lớp đã lưu lịch | `branchNames` | Có dòng lịch; chỉ theo nhánh của lớp |
| 3 | Lớp xóa hết nhánh | EDU-14 "kể cả tuần GV đã bỏ tên" | Dòng lịch vẫn còn, 0 nhánh ⇒ không quay lại mẫu. **Vì vậy phải giữ bảng lịch** |

### 3.2 Nhánh
| # | Trường hợp | Nguồn | Xử lý |
|---|---|---|---|
| 4 | Lấy mẫu | `takeTemplate`, EDU-14 | Dòng lớp với `source_branch_id` = mẫu, cùng chủ đề |
| 5 | Tự tạo nhánh | `BranchPlanPage` | `source_branch_id` NULL |
| 6 | Cùng một mẫu lấy nhiều lần | không bị chặn trong code | Không đặt unique |
| 7 | Sửa tên, ngày | EDU-111 (2) | Cho phép; `theme_id` và `source_branch_id` **bất biến** sau khi lưu (`CURRICULUM_SOURCE_INVALID`): JPA `updatable=false` |
| 8 | Xóa nhánh | EDU-111 (3), `deleteDraftWeekDocs` | Xóa dòng; xóa kế hoạch tuần/giáo án ngày **Nháp** của các tuần nhánh (kể cả khi nhánh khác phủ lại tuần); báo lỗi nếu đã có kết quả hoạt động; bản đã ban hành giữ nguyên (EDU-102) |
| 9 | Dời ngày/đổi số tuần của nhánh | `reorderThemeBlocks` | Ghi chú theo chỉ số tuần; khóa ≥ số tuần mới ⇒ lỗi "ghi chú không thuộc tuần của nhánh" (service kiểm, DB không kiểm được) |
| 10 | Quy tắc ngày: Thứ Hai–Thứ Sáu, 1–2 tuần học, nằm trong chủ đề cha, không trùng tuần với nhánh khác của lớp | EDU-56, EDU-59, `EduTeachingCalendar` | Service giữ như cũ. Tùy chọn siết ở DB (xem 6) |
| 11 | Nhánh trỏ chủ đề | `validateBranchIdentity` | Khóa ngoại ghép có sẵn |
| 12 | Mẫu phải thuộc cùng chủ đề và cùng kế hoạch tổ của lớp | `validateBranchIdentity` | Service giữ (khóa ngoại ghép theo chủ đề không dùng được vì mẫu v1→v2 đổi `theme_id`) |

### 3.3 Khóa và trạng thái
| # | Trường hợp | Nguồn | Xử lý |
|---|---|---|---|
| 13 | Hồ sơ chủ đề đã gửi hoặc đã duyệt ⇒ khóa nhánh của chủ đề đó | EDU-111 (1), `requireBranchesEditable` | So sánh dòng trước và sau (kể cả đổi ghi chú tuần) để biết chủ đề bị chạm |
| 14 | Gói học kỳ đang Chờ duyệt ⇒ khóa mọi nhánh của kỳ | EDU-111 (6) | Giữ nguyên logic; suy ra từ chủ đề bị chạm và từ tuần đổi tên/ghi chú |
| 15 | Gói học kỳ đã duyệt: tên, lịch, ghi chú **bất biến** trong gói | EDU-111 (8), `semesterCalendar`, `applyReleasedBranches` | Bản chụp ban hành vẫn là JSON (`print_snapshot`), dựng từ bảng lúc ban hành; đọc bản đã ban hành vẫn từ bản chụp |
| 16 | Phiên bản điều chỉnh (về Nháp) | EDU-100 (2b) | Sửa như Nháp |
| 17 | Lịch tự thân không đi duyệt riêng | `actOnClassDoc`: "chủ đề nhánh gửi theo học kỳ" | Không đổi |

### 3.4 Phiên bản kế hoạch tổ
| # | Trường hợp | Nguồn | Xử lý |
|---|---|---|---|
| 18 | Kế hoạch tổ có bản mới ⇒ lịch lớp mới | EDU-26, `linkSource`, `requireCopySource` | FE chép sang id mới rồi lưu như hiện nay; BE chỉ kiểm. API giữ nguyên JSON nên không đổi |
| 19 | Mẫu v1 → v2 | `EduTeamUpdateGenerator.copyContent` | `source_branch_id` + `lineage_id` như cũ |
| 20 | Mẫu của kế hoạch nháp được thêm/sửa/xóa | `saveTemplates` | Chỉ thao tác dòng `calendar_id IS NULL` |
| 21 | Mẫu khi ban hành: đủ ngày, Thứ Hai–Thứ Sáu, không trùng trong cùng chủ đề, trong chủ đề cha, 1–2 tuần | EDU-66, `validateBranchDates` | Không đổi |

### 3.5 Người đọc khác
| # | Người đọc | Xử lý |
|---|---|---|
| 22 | `EduPlanCalendarQueryServiceImpl` (module đánh giá) | Vì `themeSchedules` = `edu_themes`, đọc thẳng chủ đề của kế hoạch tổ. Giữ chữ ký service |
| 23 | `teachingWeeks(classId, planId, includeDraft)` | Dùng chủ đề của kế hoạch (bỏ nhánh đọc từ JSON) |
| 24 | Trigger V257 `edu_relink_semester_packages` | Đọc chỉ `edu_themes`; **bỏ** `trg_edu_branch_calendars_link_ins/upd` |
| 25 | Khóa lạc quan | Ghi bảng con phải tăng `version` của dòng lịch trong cùng giao dịch; thay `calendarRevision` |

## 4. Migration (V261+, chưa viết)
1. Thêm `UNIQUE (id, team_plan_id)` vào `edu_branch_calendars`.
2. `RENAME` bảng mẫu thành `edu_branches`, đổi tên `source_template_id` → `source_branch_id`, thêm `calendar_id`, `branch_key`, CHECK, index.
3. Tạo `edu_branch_week_notes`.
4. (Tùy chọn, vì Tiền cho phép mất dữ liệu kế hoạch giáo dục cũ) chuyển dữ liệu: `jsonb_array_elements(content->'branches')` và `jsonb_each_text(weekNotes)` cho lịch có `schemaVersion = 2`.
5. Đổi hàm và trigger V257.
6. Tài liệu: `DATA_DICTIONARY.md`, `ERD.md`, module card, ghi nhật ký `nghiep_vu_chuan`.

## 5. Việc code (BE; FE gần như không đổi vì giữ JSON ở API)
- `EduClassDocServiceImpl`: bộ chuyển đổi đọc/ghi lịch nhánh (dựng lại JSON cũ từ bảng, kể cả `names`/`notes` tính bằng `projectBranch`) và thay mọi chỗ `readObject(doc.getContent())` của loại `branch`: `calendarDraft`, `validateBranchIdentity`, `saveClassDoc` nhánh BRANCH, `requireBranchesEditable`, `branchesByKey`, `branchWeeks`, `semesterCalendar`, `semesterBranchNames`, `branchNames`, `teachingWeeks`, `toNode`.
- Repository mẫu: mọi truy vấn hiện có (8 nơi gọi) phải có `calendar_id IS NULL`.
- Entity mới `EduBranch` (thay `EduPlanBranchTemplate`), repository nhánh lớp, ghi chú tuần.
- Test: 16 file test chạm lịch nhánh (`EduBranchRangeIntegrationTest`, `EduClassDocServiceIntegrationTest`, `ClassDocTables`, `DevSeedIntegrationTest`, …).

## 6. Siết ở DB (tùy chọn, làm sau)
- CHECK riêng dòng lớp: ngày đủ, `start` là Thứ Hai, `end` là Thứ Sáu, `end >= start`.
- `EXCLUDE USING gist (calendar_id WITH =, daterange(start_date, end_date, '[]') WITH &&) WHERE (calendar_id IS NOT NULL) DEFERRABLE INITIALLY DEFERRED` (cần `btree_gist`) để cấm trùng tuần trong cùng lịch.
- Trigger kiểm nhánh lớp: nguồn là mẫu, cùng chủ đề, cùng kế hoạch tổ.
- Ràng buộc ghi chú chỉ gắn nhánh lớp.

## 7. Rủi ro
- Giả định `themeSchedules` luôn bằng `edu_themes` mới đúng với lịch `schemaVersion = 2`. Cần kiểm trên dữ liệu thật trước khi bỏ.
- Phải dựng lại **y hệt** JSON cũ cho bản chụp ban hành và API; nên so sánh trước và sau bằng test.
- Chưa chạy được integration test để kiểm chứng (cần Tiền cho phép).

## 8. Cần Tiền chốt
1. Ghi chú tuần khóa theo chỉ số tuần trong nhánh (giữ hành vi cũ) hay theo ngày thứ Hai?
2. Có siết ở DB ngay (mục 6) hay chỉ giữ ở service như hiện nay?
3. Chuyển dữ liệu JSON cũ hay bỏ?
4. Cột `content` của `edu_branch_calendars`: để `{}` hay bỏ hẳn sau này?
5. Có cho chạy integration test liên quan (`EduBranchRange…`, `EduClassDoc…`) khi làm?
